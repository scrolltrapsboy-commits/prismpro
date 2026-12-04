package com.prism.glass.engine

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import com.prism.glass.ble.LinkListener
import com.prism.glass.ble.LinkState
import com.prism.glass.ble.Nordic
import com.prism.glass.ble.ScanDev
import com.prism.glass.ble.WatchLink
import com.prism.glass.data.Dest
import com.prism.glass.data.Match
import com.prism.glass.data.Nav
import com.prism.glass.data.Route
import com.prism.glass.data.Sports
import com.prism.glass.data.Weather
import com.prism.glass.data.WeatherNow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class NavState(val dest: Dest, val route: Route, val stepIndex: Int, val remainingM: Double, val remainingS: Double, val me: Pair<Double, Double>?, val done: Boolean)

/** Single owner of the watch link and all automatic behaviour. Lives as long as the process. */
@SuppressLint("MissingPermission")
class Engine(private val app: Context) : LinkListener {
    val prefs = Prefs(app)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    val link = WatchLink(app, this)

    val state = MutableStateFlow(LinkState.IDLE)
    val detail = MutableStateFlow("Not connected")
    val devices = MutableStateFlow<List<ScanDev>>(emptyList())
    val battery = MutableStateFlow<Int?>(null)
    val heartRate = MutableStateFlow<Int?>(null)
    val steps = MutableStateFlow<Int?>(null)
    val weather = MutableStateFlow<WeatherNow?>(null)
    val weatherErr = MutableStateFlow<String?>(null)
    val matches = MutableStateFlow<List<Match>>(emptyList())
    val nav = MutableStateFlow<NavState?>(null)
    val navErr = MutableStateFlow<String?>(null)
    val log = MutableStateFlow<List<String>>(emptyList())
    val activeFace = MutableStateFlow(prefs.slots.takeIf { it.isNotEmpty() }?.let { 0 })

    private var loops: Job? = null
    val widgetSyncStatus = MutableStateFlow("Native watch-widget sync not yet verified")
    private var lastNavPush = 0L
    private var lastNavKey = ""

    // ---------------------------------------------------------------- LinkListener
    override fun onState(state: LinkState, detail: String) {
        this.state.value = state; this.detail.value = detail
        // Weather and sports feeds are independent of the BLE packet family. Start automatic
        // data refresh for SMA/KaHa connections too, not only Nordic onReady() callbacks.
        if (state == LinkState.CONNECTED && loops?.isActive != true) startLoops()
        if (state == LinkState.IDLE || state == LinkState.FAILED) { loops?.cancel(); loops = null }
    }

    override fun onScan(devices: List<ScanDev>) { this.devices.value = devices }
    override fun onLog(line: String) { log.value = (listOf(line) + log.value).take(60) }
    override fun onBattery(pct: Int) { battery.value = pct }

    override fun onFrame(frame: Nordic.Frame) {
        Nordic.liveHeartRateValue(frame)?.let { if (it in 30..220) heartRate.value = it }
        Nordic.liveStepsValue(frame)?.let { steps.value = it.steps }
        if (frame.group == 0 && frame.command == 0x08 && frame.payload.isNotEmpty()) {
            val p = frame.payload[0].toInt() and 255
            if (p in 0..100) battery.value = p
        }
    }

    /** Runs the verified bring-up sequence automatically on every connect. */
    override fun onReady() {
        scope.launch {
            link.send(Nordic.setTimeNow(), "time sync"); delay(250)
            link.send(Nordic.clock24h(true), "24h clock"); delay(250)
            link.send(Nordic.setPhoneType(), "phone type"); delay(250)
            link.send(Nordic.enableAppAlerts(), "enable alerts"); delay(250)
            link.send(Nordic.battery(), "battery"); delay(250)
            link.send(Nordic.liveHeartRate(true), "live HR"); delay(250)
            link.send(Nordic.liveSteps(true), "live steps")
            startLoops()
        }
    }

    // ---------------------------------------------------------------- user actions
    fun scan() = link.startScan()
    fun connect(d: ScanDev) { prefs.lastMac = d.address; link.connect(d.address) }
    fun reconnectLast() { prefs.lastMac?.let { link.connect(it) } }
    fun disconnect() { loops?.cancel(); link.disconnect() }
    fun syncTime() { link.send(Nordic.setTimeNow(), "time sync") }
    fun vibrate() { link.send(Nordic.vibrate(), "vibrate") }
    fun testNotification() { push("PRISM Glass", "Test notification from your phone") }
    fun selectFace(id: Int) { if (link.send(Nordic.selectFace(id), "select face $id")) activeFace.value = id }

    fun push(title: String, msg: String, type: Int = 18): Boolean = link.send(Nordic.notification(type, title, msg), "notify")

    fun mirrorPhone(type: Int, title: String, msg: String) { if (prefs.mirrorPhone) push(title, msg, type) }

    // ---------------------------------------------------------------- automatic loops
    private fun startLoops() {
        loops?.cancel()
        loops = scope.launch {
            launch { weatherLoop() }
            launch { sportsLoop() }
        }
    }

    private suspend fun weatherLoop() {
        while (true) {
            refreshWeather()
            delay(15 * 60_000L)
        }
    }

    suspend fun refreshWeather() {
        try {
            var lat: Double; var lon: Double; var place: String
            val loc = lastKnown()
            if (loc != null) { lat = loc.latitude; lon = loc.longitude; place = prefs.city.ifEmpty { "Here" } }
            else if (prefs.city.isNotEmpty() && (prefs.cityLat != 0.0 || prefs.cityLon != 0.0)) { lat = prefs.cityLat; lon = prefs.cityLon; place = prefs.city }
            else { weatherErr.value = "Allow location or set a city"; return }
            val w = Weather.fetch(lat, lon, place)
            weather.value = w; weatherErr.value = null
            // Weather is intentionally NOT sent as a phone notification.
            // It must be encoded using the watch's native weather-widget protocol.
            widgetSyncStatus.value = "Weather fetched; waiting for native watch-widget transfer"
        } catch (e: Exception) {
            weatherErr.value = "Weather unavailable (${e.message})"
        }
    }

    fun setCity(name: String, lat: Double, lon: Double) {
        prefs.city = name; prefs.cityLat = lat; prefs.cityLon = lon
        scope.launch { refreshWeather() }
    }

    fun pushWeatherNow() {
        weather.value?.let { w -> push("Weather", "${w.place} ${w.tempC}C ${w.cond}. H ${w.hi} L ${w.lo}") }
    }

    private suspend fun sportsLoop() {
        while (true) {
            try {
                val all = Sports.fetchAll()
                matches.value = all
                // Scores belong in the watch's native Sports screen, never in notification cards.
                widgetSyncStatus.value = "Sports scores fetched; waiting for native Sports-screen transfer"
            } catch (_: Exception) {
            }
            delay(60_000L)
        }
    }

    fun follow(m: Match?) { prefs.followMatch = m?.id ?: "" }

    // ---------------------------------------------------------------- navigation
    private var navJob: Job? = null
    private var locListener: LocationListener? = null

    fun lastKnown(): Location? {
        return try {
            val lm = app.getSystemService(Context.LOCATION_SERVICE) as LocationManager
            lm.getProviders(true).mapNotNull { lm.getLastKnownLocation(it) }.maxByOrNull { it.time }
        } catch (_: SecurityException) { null }
    }

    fun startNav(dest: Dest) {
        stopNav(false)
        navErr.value = null
        navJob = scope.launch {
            val me = lastKnown()
            if (me == null) { navErr.value = "No GPS fix yet. Turn on location and try again."; return@launch }
            val r = try { Nav.route(me.latitude, me.longitude, dest.lat, dest.lon) } catch (e: Exception) { navErr.value = "Route failed (${e.message})"; return@launch }
            nav.value = NavState(dest, r, 0, r.meters, r.seconds, Pair(me.latitude, me.longitude), false)
            lastNavKey = ""; lastNavPush = 0
            push("Navigation", "Going to ${dest.name.take(40)}. ${Nav.fmtDist(r.meters)}, ${Nav.fmtEta(r.seconds)}")
            val lm = app.getSystemService(Context.LOCATION_SERVICE) as LocationManager
            val l = object : LocationListener {
                override fun onLocationChanged(loc: Location) { onFix(loc) }
                @Deprecated("Deprecated in Java") override fun onStatusChanged(p: String?, s: Int, e: Bundle?) {}
                override fun onProviderEnabled(p: String) {}
                override fun onProviderDisabled(p: String) {}
            }
            locListener = l
            try {
                lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 2000L, 5f, l)
                lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 3000L, 10f, l)
            } catch (_: Exception) { navErr.value = "Location unavailable" }
        }
    }

    private fun onFix(loc: Location) {
        val s = nav.value ?: return
        val steps = s.route.steps
        var idx = s.stepIndex
        // advance when within 25 m of the next maneuver point
        while (idx < steps.size - 1 && Nav.dist(loc.latitude, loc.longitude, steps[idx + 1].lat, steps[idx + 1].lon) < 25) idx++
        val next = steps.getOrNull(minOf(idx + 1, steps.size - 1)) ?: return
        val toNext = Nav.dist(loc.latitude, loc.longitude, next.lat, next.lon)
        val toEnd = Nav.dist(loc.latitude, loc.longitude, s.dest.lat, s.dest.lon)
        val remS = if (s.route.meters > 0) s.route.seconds * (toEnd / s.route.meters) else 0.0
        val done = toEnd < 30
        nav.value = NavState(s.dest, s.route, idx, toEnd, remS, Pair(loc.latitude, loc.longitude), done)
        val now = System.currentTimeMillis()
        if (done) { push("Navigation", "You have arrived"); stopNav(true); return }
        // announce at 500/200/100/50 m; throttle to >= 8 s between messages
        val bucket = Nav.THRESHOLDS.firstOrNull { toNext <= it } ?: Int.MAX_VALUE
        val key = "$idx:$bucket"
        if (bucket != Int.MAX_VALUE && key != lastNavKey && now - lastNavPush >= 8000) {
            lastNavKey = key; lastNavPush = now
            val st = if (idx + 1 < steps.size) steps[idx + 1] else next
            push("${st.text} in ${Nav.fmtDist(toNext)}", "${st.street.ifEmpty { "ahead" }}. ${Nav.fmtDist(toEnd)} left, ${Nav.fmtEta(remS)}")
        }
    }

    fun stopNav(keepState: Boolean = false) {
        navJob?.cancel()
        val lm = app.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        try { locListener?.let { lm.removeUpdates(it) } } catch (_: Exception) {}
        locListener = null
        if (!keepState) nav.value = null
    }
}
