package com.prism.glass.data

import org.json.JSONObject
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

class Dest(val name: String, val lat: Double, val lon: Double)
class Step(val text: String, val street: String, val lat: Double, val lon: Double, val meters: Double)
class Route(val points: List<Pair<Double, Double>>, val steps: List<Step>, val meters: Double, val seconds: Double)

object Nav {
    fun dist(aLat: Double, aLon: Double, bLat: Double, bLon: Double): Double {
        val r = 6371000.0
        val p1 = Math.toRadians(aLat); val p2 = Math.toRadians(bLat)
        val dp = p2 - p1; val dl = Math.toRadians(bLon - aLon)
        val h = sin(dp / 2) * sin(dp / 2) + cos(p1) * cos(p2) * sin(dl / 2) * sin(dl / 2)
        return 2 * r * atan2(sqrt(h), sqrt(1 - h))
    }

    suspend fun search(q: String): List<Dest> {
        val arr = org.json.JSONArray(Http.get("https://nominatim.openstreetmap.org/search?format=json&limit=6&q=" + Http.enc(q)))
        val out = ArrayList<Dest>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            out.add(Dest(o.getString("display_name"), o.getString("lat").toDouble(), o.getString("lon").toDouble()))
        }
        return out
    }

    suspend fun route(fLat: Double, fLon: Double, tLat: Double, tLon: Double): Route {
        val url = "https://router.project-osrm.org/route/v1/driving/$fLon,$fLat;$tLon,$tLat?overview=full&geometries=geojson&steps=true"
        val j = JSONObject(Http.get(url))
        if (j.optString("code") != "Ok") throw java.io.IOException("No route")
        val r = j.getJSONArray("routes").getJSONObject(0)
        val coords = r.getJSONObject("geometry").getJSONArray("coordinates")
        val pts = ArrayList<Pair<Double, Double>>()
        for (i in 0 until coords.length()) {
            val c = coords.getJSONArray(i)
            pts.add(Pair(c.getDouble(1), c.getDouble(0)))
        }
        val steps = ArrayList<Step>()
        val legs = r.getJSONArray("legs")
        for (l in 0 until legs.length()) {
            val st = legs.getJSONObject(l).getJSONArray("steps")
            for (s in 0 until st.length()) {
                val o = st.getJSONObject(s)
                val m = o.getJSONObject("maneuver")
                val loc = m.getJSONArray("location")
                steps.add(Step(phrase(m.optString("type"), m.optString("modifier")), o.optString("name"), loc.getDouble(1), loc.getDouble(0), o.optDouble("distance", 0.0)))
            }
        }
        return Route(pts, steps, r.getDouble("distance"), r.getDouble("duration"))
    }

    fun phrase(type: String, mod: String): String = when {
        type == "arrive" -> "Arrive"
        type == "depart" -> "Head out"
        type == "roundabout" || type == "rotary" -> "Roundabout"
        mod == "left" -> "Turn left"
        mod == "right" -> "Turn right"
        mod == "slight left" -> "Bear left"
        mod == "slight right" -> "Bear right"
        mod == "sharp left" -> "Sharp left"
        mod == "sharp right" -> "Sharp right"
        mod == "uturn" -> "U-turn"
        else -> "Continue"
    }

    fun fmtDist(m: Double): String = if (m >= 1000) String.format("%.1f km", m / 1000) else "${(Math.round(m / 10.0) * 10).toInt()} m"
    fun fmtEta(s: Double): String { val min = Math.round(s / 60).toInt(); return if (min >= 60) "${min / 60} h ${min % 60} min" else "$min min" }

    /** Distances at which an upcoming maneuver is announced (largest first). */
    val THRESHOLDS = intArrayOf(500, 200, 100, 50)
}
