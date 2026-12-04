package com.prism.glass.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

class Match(
    val id: String,
    val league: String,
    val title: String,
    val a: String,
    val sa: String,
    val b: String,
    val sb: String,
    val status: String,
    val live: Boolean
) {
    fun scoreLine(): String = "$a $sa  vs  $b $sb"
}

/**
 * Live scores from ESPN's public scoreboard feeds.
 * The feeds are public but undocumented; every parser is defensive and a failed feed is isolated
 * so one unavailable competition cannot hide the others.
 */
object Sports {
    private data class Feed(val url: String, val label: String, val header: Boolean = false)

    private val feeds = listOf(
        Feed("https://site.api.espn.com/apis/personalized/v2/scoreboard/header?sport=cricket&region=in", "Cricket", true),
        Feed("https://site.api.espn.com/apis/site/v2/sports/soccer/eng.1/scoreboard", "Premier League"),
        Feed("https://site.api.espn.com/apis/site/v2/sports/soccer/esp.1/scoreboard", "La Liga"),
        Feed("https://site.api.espn.com/apis/site/v2/sports/soccer/uefa.champions/scoreboard", "Champions League"),
        Feed("https://site.api.espn.com/apis/site/v2/sports/basketball/nba/scoreboard", "NBA")
    )

    suspend fun fetchAll(): List<Match> = withContext(Dispatchers.IO) {
        val all = LinkedHashMap<String, Match>()
        feeds.forEach { feed ->
            try {
                val json = JSONObject(Http.get(feed.url))
                val parsed = if (feed.header) parseHeader(json, feed.label) else parseScoreboard(json, feed.label)
                parsed.forEach { match ->
                    if (match.id.isNotBlank()) all[match.id] = match
                }
            } catch (_: Exception) {
                // Continue loading the other sports if an individual endpoint is unavailable.
            }
        }
        all.values.sortedWith(compareByDescending<Match> { it.live }.thenBy { it.league }.thenBy { it.title })
    }

    private fun teamName(o: JSONObject): String {
        val team = o.optJSONObject("team")
        return o.optString("displayName").takeIf { it.isNotBlank() }
            ?: o.optString("name").takeIf { it.isNotBlank() }
            ?: o.optString("abbreviation").takeIf { it.isNotBlank() }
            ?: team?.optString("displayName")?.takeIf { it.isNotBlank() }
            ?: team?.optString("name")?.takeIf { it.isNotBlank() }
            ?: team?.optString("abbreviation")?.takeIf { it.isNotBlank() }
            ?: "Team"
    }

    private fun score(o: JSONObject): String =
        o.optString("score").takeIf { it.isNotBlank() } ?: "-"

    private fun toMatch(
        ev: JSONObject,
        league: String,
        competitors: JSONArray?,
        status: String,
        state: String
    ): Match? {
        if (competitors == null || competitors.length() < 2) return null
        val first = competitors.optJSONObject(0) ?: return null
        val second = competitors.optJSONObject(1) ?: return null
        val id = ev.optString("id").ifBlank { ev.optString("uid") }.ifBlank { ev.optString("name") }
        if (id.isBlank()) return null
        val detail = status.ifBlank { state.ifBlank { "Scheduled / status unavailable" } }
        return Match(
            id = "$league:$id",
            league = league,
            title = ev.optString("name"),
            a = teamName(first),
            sa = score(first),
            b = teamName(second),
            sb = score(second),
            status = detail,
            live = state.equals("in", true) || state.equals("live", true)
        )
    }

    private fun parseHeader(j: JSONObject, league: String): List<Match> {
        val out = ArrayList<Match>()
        val sports = j.optJSONArray("sports") ?: JSONArray()
        for (i in 0 until sports.length()) {
            val sport = sports.optJSONObject(i) ?: continue
            val leagues = sport.optJSONArray("leagues") ?: continue
            for (k in 0 until leagues.length()) {
                val leagueObj = leagues.optJSONObject(k) ?: continue
                val events = leagueObj.optJSONArray("events") ?: continue
                val competitionName = leagueObj.optString("name").ifBlank { league }
                for (m in 0 until events.length()) {
                    val ev = events.optJSONObject(m) ?: continue
                    val fullType = ev.optJSONObject("fullStatus")?.optJSONObject("type")
                    val type = ev.optJSONObject("status")?.optJSONObject("type")
                    val state = fullType?.optString("state").orEmpty()
                        .ifBlank { type?.optString("state").orEmpty() }
                    val detail = fullType?.optString("shortDetail").orEmpty()
                        .ifBlank { type?.optString("shortDetail").orEmpty() }
                        .ifBlank { ev.optString("summary") }
                    val competitors = ev.optJSONArray("competitors")
                        ?: ev.optJSONObject("competitions")?.optJSONArray("competitors")
                    toMatch(ev, competitionName, competitors, detail, state)?.let(out::add)
                }
            }
        }
        return out
    }

    private fun parseScoreboard(j: JSONObject, league: String): List<Match> {
        val out = ArrayList<Match>()
        val events = j.optJSONArray("events") ?: JSONArray()
        for (i in 0 until events.length()) {
            val ev = events.optJSONObject(i) ?: continue
            val competition = ev.optJSONArray("competitions")?.optJSONObject(0)
            val statusType = ev.optJSONObject("status")?.optJSONObject("type")
            val competitors = competition?.optJSONArray("competitors")
                ?: ev.optJSONArray("competitors")
            val state = statusType?.optString("state").orEmpty()
            val detail = statusType?.optString("shortDetail").orEmpty()
                .ifBlank { statusType?.optString("detail").orEmpty() }
            toMatch(ev, league, competitors, detail, state)?.let(out::add)
        }
        return out
    }
}
