package com.prism.glass.engine

import android.content.Context

class Prefs(ctx: Context) {
    private val p = ctx.getSharedPreferences("prism", Context.MODE_PRIVATE)
    var lastMac: String?
        get() = p.getString("mac", null)
        set(v) = p.edit().putString("mac", v).apply()
    var city: String
        get() = p.getString("city", "") ?: ""
        set(v) = p.edit().putString("city", v).apply()
    var cityLat: Double
        get() = java.lang.Double.longBitsToDouble(p.getLong("clat", 0))
        set(v) = p.edit().putLong("clat", java.lang.Double.doubleToRawLongBits(v)).apply()
    var cityLon: Double
        get() = java.lang.Double.longBitsToDouble(p.getLong("clon", 0))
        set(v) = p.edit().putLong("clon", java.lang.Double.doubleToRawLongBits(v)).apply()
    var mirrorWeather: Boolean
        get() = p.getBoolean("mw", true)
        set(v) = p.edit().putBoolean("mw", v).apply()
    var mirrorSports: Boolean
        get() = p.getBoolean("ms", true)
        set(v) = p.edit().putBoolean("ms", v).apply()
    var followMatch: String
        get() = p.getString("fm", "") ?: ""
        set(v) = p.edit().putString("fm", v).apply()
    var mirrorPhone: Boolean
        get() = p.getBoolean("mp", true)
        set(v) = p.edit().putBoolean("mp", v).apply()
    fun appOn(pkg: String): Boolean = p.getBoolean("app_$pkg", true)
    fun setAppOn(pkg: String, on: Boolean) = p.edit().putBoolean("app_$pkg", on).apply()
    var slots: String
        get() = p.getString("slots", "") ?: ""
        set(v) = p.edit().putString("slots", v).apply()
}
