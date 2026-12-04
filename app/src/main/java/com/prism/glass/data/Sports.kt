package com.prism.glass.data

import org.json.JSONArray
import org.json.JSONObject

class Match(val id: String, val league: String, val title: String, val a: String, val sa: String, val b: String, val sb: String, val status: String, val live: Boolean) {
    fun scoreLine(): String = "$a $sa  vs  $b $sb"
}

/**
 * Best-effort scores from ESPN's public, undocumented endpoints (the same ones the earlier app used).
 * The JSON shape was NOT verified in this session, so parsing is defensive and a failure just shows no matches.
 */
object Sports {
    private const val CRICKET = "https://site.api.espn.com/apis/personalized/v2/scoreboard/header?sport=cricket&region=in"
    private const val SOCCER = "https://site.api.espn.com/apis/site/v2/sports/soccer/eng.1/scoreboard"

    suspend fun fetchAll(): List<Match> {
        val out = ArrayList<Match>()
        try { out.addAll(parseHeader(JSONObject(Http.get(CRICKET)), "Cricket")) } catch (_: Exception) {}
        try { out.addAll(parseScoreboard(JSONObject(Http.get(SOCCER)), "Football")) } catch (_: Exception) {}
        return out
    }

    private fun comp(o: JSONObject): Pair<String, String> {
        val team = o.optJSONObject("team")
        val name = o.optString("abbreviation").ifEmpty { team?.optString("abbreviation").orEmpty() }
            .ifEmpty { o.optString("displayName") }.ifEmpty { team?.optString("displayName").orEmpty() }
        return Pair(name.ifEmpty { "?" }, o.optString("score").ifEmpty { "-" })
    }

    private fun toMatch(ev: JSONObject, league: String, competitors: JSONArray?, status: String, live: Boolean): Match? {
        if (competitors == null || competitors.length() < 2) return null
        val a = comp(competitors.getJSONObject(0))
        val b = comp(competitors.getJSONObject(1))
        return Match(ev.optString("id").ifEmpty { ev.optString("name") }, league, ev.optString("name"), a.first, a.second, b.first, b.second, status, live)
    }

    private fun parseHeader(j: JSONObject, league: String): List<Match> {
        val out = ArrayList<Match>()
        val sports = j.optJSONArray("sports") ?: return out
        for (i in 0 until sports.length()) {
            val leagues = sports.getJSONObject(i).optJSONArray("leagues") ?: continue
            for (k in 0 until leagues.length()) {
                val events = leagues.getJSONObject(k).optJSONArray("events") ?: continue
                for (m in 0 until events.length()) {
                    val ev = events.getJSONObject(m)
                    val st = ev.optJSONObject("fullStatus")?.optJSONObject("type")
                    val state = ev.optString("status").ifEmpty { st?.optString("state").orEmpty() }
                    val detail = st?.optString("shortDetail").orEmpty().ifEmpty { ev.optString("summary") }
                    toMatch(ev, league, ev.optJSONArray("competitors"), detail, state == "in")?.let { out.add(it) }
                }
            }
        }
        return out
    }

    private fun parseScoreboard(j: JSONObject, league: String): List<Match> {
        val out = ArrayList<Match>()
        val events = j.optJSONArray("events") ?: return out
        for (i in 0 until events.length()) {
            val ev = events.getJSONObject(i)
            val c0 = ev.optJSONArray("competitions")?.optJSONObject(0) ?: continue
            val st = ev.optJSONObject("status")?.optJSONObject("type")
            toMatch(ev, league, c0.optJSONArray("competitors"), st?.optString("shortDetail").orEmpty(), st?.optString("state") == "in")?.let { out.add(it) }
        }
        return out
    }
}
