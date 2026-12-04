package com.prism.glass.data

import org.json.JSONObject

class DayForecast(val label: String, val hi: Int, val lo: Int, val cond: String)

class WeatherNow(
    val place: String, val tempC: Int, val feelsC: Int, val cond: String, val hi: Int, val lo: Int,
    val humidity: Int, val windKph: Int, val pressureHpa: Int, val days: List<DayForecast>, val fetchedAt: Long
)

object Weather {
    fun describe(code: Int): String = when (code) {
        0 -> "Clear"
        1, 2 -> "Partly cloudy"
        3 -> "Overcast"
        45, 48 -> "Fog"
        51, 53, 55, 56, 57 -> "Drizzle"
        61, 63, 65, 66, 67 -> "Rain"
        71, 73, 75, 77 -> "Snow"
        80, 81, 82 -> "Showers"
        85, 86 -> "Snow showers"
        95, 96, 99 -> "Thunderstorm"
        else -> "Unknown"
    }

    suspend fun fetch(lat: Double, lon: Double, place: String): WeatherNow {
        val url = "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
            "&current=temperature_2m,apparent_temperature,relative_humidity_2m,wind_speed_10m,weather_code" +
            "&daily=weather_code,temperature_2m_max,temperature_2m_min&timezone=auto&forecast_days=4"
        val j = JSONObject(Http.get(url))
        val cur = j.getJSONObject("current")
        val daily = j.getJSONObject("daily")
        val times = daily.getJSONArray("time")
        val hi = daily.getJSONArray("temperature_2m_max")
        val lo = daily.getJSONArray("temperature_2m_min")
        val codes = daily.getJSONArray("weather_code")
        val days = ArrayList<DayForecast>()
        for (i in 0 until times.length()) {
            days.add(DayForecast(times.getString(i).takeLast(5), Math.round(hi.getDouble(i)).toInt(), Math.round(lo.getDouble(i)).toInt(), describe(codes.getInt(i))))
        }
        return WeatherNow(
            place, Math.round(cur.getDouble("temperature_2m")).toInt(), Math.round(cur.getDouble("apparent_temperature")).toInt(),
            describe(cur.getInt("weather_code")), days.firstOrNull()?.hi ?: 0, days.firstOrNull()?.lo ?: 0,
            cur.getInt("relative_humidity_2m"), Math.round(cur.getDouble("wind_speed_10m")).toInt(), Math.round(cur.getDouble("surface_pressure")).toInt(), days, System.currentTimeMillis()
        )
    }

    class Place(val name: String, val lat: Double, val lon: Double)

    suspend fun geocode(name: String): List<Place> {
        val j = JSONObject(Http.get("https://geocoding-api.open-meteo.com/v1/search?count=5&language=en&format=json&name=" + Http.enc(name)))
        val arr = j.optJSONArray("results") ?: return emptyList()
        val out = ArrayList<Place>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val label = o.optString("name") + (o.optString("admin1").let { if (it.isNotEmpty()) ", $it" else "" })
            out.add(Place(label, o.getDouble("latitude"), o.getDouble("longitude")))
        }
        return out
    }
}
