package com.prism.glass.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.prism.glass.ble.LinkState
import com.prism.glass.data.Dest
import com.prism.glass.data.Nav
import com.prism.glass.data.Weather
import com.prism.glass.engine.Engine
import com.prism.glass.notify.AppRoutes
import kotlinx.coroutines.launch
import org.json.JSONArray

private fun stateColor(s: LinkState) = when (s) {
    LinkState.CONNECTED -> C.Good
    LinkState.FAILED -> C.Bad
    else -> C.Ink2
}

@Composable
fun Field(value: String, hint: String, onChange: (String) -> Unit) {
    Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(C.White.copy(alpha = 0.55f)).padding(horizontal = 20.dp, vertical = 14.dp)
    ) {
        if (value.isEmpty()) Text(hint, color = C.Ink2, fontSize = 16.sp)
        BasicTextField(value, onChange, singleLine = true, textStyle = TextStyle(color = C.Ink, fontSize = 16.sp), modifier = Modifier.fillMaxWidth())
    }
}

// ------------------------------------------------------------------ HOME
@Composable
fun HomeScreen(e: Engine) {
    val st by e.state.collectAsState(); val det by e.detail.collectAsState()
    val bat by e.battery.collectAsState(); val hr by e.heartRate.collectAsState(); val steps by e.steps.collectAsState()
    val w by e.weather.collectAsState()
    Column2 {
        Title("PRISM Glass")
        GlassCard {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Dot(stateColor(st)); Body(det)
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (st == LinkState.CONNECTED) Pill("Disconnect", false) { e.disconnect() }
                    else Pill("Connect watch") { e.scan() }
                }
            }
        }
        GlassCard {
            Column {
                Row2("Battery", bat?.let { "$it %" } ?: "--")
                Row2("Heart rate", hr?.let { "$it bpm" } ?: "--")
                Row2("Steps", steps?.toString() ?: "--")
                Row2("SpO2", "not available")
                Row2("Sleep", "not available")
                Small("Heart rate and steps depend on the watch replying; firmware 0.00.24 is reported not to. Shown as -- until real data arrives.")
            }
        }
        GlassCard {
            Column {
                Body(w?.let { "${it.place}  ${it.tempC}°C  ${it.cond}" } ?: "Weather loading")
                w?.let { Small("High ${it.hi}°  Low ${it.lo}°  Feels ${it.feelsC}°  Humidity ${it.humidity}%") }
            }
        }
    }
}

// ------------------------------------------------------------------ FACES
private class FaceItem(val id: Int, val name: String, val kind: String, val file: String)

@Composable
fun FacesScreen(e: Engine) {
    val ctx = LocalContext.current
    val faces = remember {
        val arr = JSONArray(ctx.assets.open("faces.json").bufferedReader().use { it.readText() })
        (0 until arr.length()).map { val o = arr.getJSONObject(it); FaceItem(o.getInt("id"), o.getString("name"), o.getString("kind"), o.getString("file")) }
    }
    var slots by remember { mutableStateOf(e.prefs.slots.split(",").filter { it.isNotEmpty() }.mapNotNull { it.toIntOrNull() }) }
    var stockId by remember { mutableStateOf("996") }
    Column2 {
        Title("Watch faces")
        GlassCard {
            Column {
                Body("3 saved slots (on this phone)")
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    for (i in 0 until 3) {
                        val id = slots.getOrNull(i)
                        Box(Modifier.size(90.dp).clip(RoundedCornerShape(20.dp)).background(C.White.copy(alpha = 0.4f)), contentAlignment = Alignment.Center) {
                            if (id == null) Small("empty") else faces.firstOrNull { it.id == id }?.let { f ->
                                val bmp = remember(f.file) { BitmapFactory.decodeStream(ctx.assets.open(f.file)).asImageBitmap() }
                                Image(bmp, f.name, Modifier.fillMaxSize())
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Small("Installing these designs on the watch needs the KaHa CA3 face upload, which is not implemented yet. Slots are stored on the phone only.")
            }
        }
        GlassCard {
            Column {
                Body("Switch to a face already on the watch")
                Spacer(Modifier.height(8.dp))
                Field(stockId, "Face id (default 996)") { stockId = it.filter(Char::isDigit).take(5) }
                Spacer(Modifier.height(8.dp))
                Pill("Send face id", enabled = stockId.isNotEmpty() && st(e)) { stockId.toIntOrNull()?.let { e.selectFace(it) } }
                Small("Uses the select-face command from your earlier app. Unverified on this firmware.")
            }
        }
        Body("40 liquid glass designs")
        faces.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { f ->
                    Box(Modifier.weight(1f)) {
                        GlassCard(pad = 10.dp, onClick = {
                            val n = if (slots.contains(f.id)) slots else (slots + f.id).takeLast(3)
                            slots = n; e.prefs.slots = n.joinToString(",")
                        }) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                val bmp = remember(f.file) { BitmapFactory.decodeStream(ctx.assets.open(f.file)).asImageBitmap() }
                                Image(bmp, f.name, Modifier.fillMaxWidth().height(200.dp))
                                Text(f.name, color = C.Ink, fontSize = 14.sp)
                                Small(f.kind)
                            }
                        }
                    }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

private fun st(e: Engine) = e.state.value == LinkState.CONNECTED

// ------------------------------------------------------------------ LIVE
@Composable
fun LiveScreen(e: Engine) {
    val w by e.weather.collectAsState(); val werr by e.weatherErr.collectAsState()
    val matches by e.matches.collectAsState()
    val widgetStatus by e.widgetSyncStatus.collectAsState()
    val scope = rememberCoroutineScope()
    var city by remember { mutableStateOf(e.prefs.city) }
    var found by remember { mutableStateOf(listOf<Weather.Place>()) }
    var follow by remember { mutableStateOf(e.prefs.followMatch) }
    Column2 {
        Title("Live")
        GlassCard {
            Column {
                Body("Weather (automatic)")
                Spacer(Modifier.height(6.dp))
                w?.let { x ->
                    Row2("Now", "${x.tempC}°C ${x.cond}")
                    Row2("Feels like", "${x.feelsC}°C")
                    Row2("Humidity", "${x.humidity}%")
                    Row2("Wind speed", "${x.windKph} km/h")
                    Row2("Pressure", "${x.pressureHpa} hPa")
                    x.days.forEach { d -> Row2(d.label, "${d.hi}° / ${d.lo}°  ${d.cond}") }
                }
                werr?.let { Small(it) }
                Spacer(Modifier.height(8.dp))
                Field(city, "Set city (used when GPS is off)") { city = it }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Pill("Find") { scope.launch { found = try { Weather.geocode(city) } catch (_: Exception) { emptyList() } } }
                    Pill("Refresh weather") { e.pushWeatherNow() }
                }
                found.forEach { p -> Body(p.name).let { Box(Modifier.clickable { e.setCity(p.name, p.lat, p.lon); found = emptyList(); city = p.name }.padding(vertical = 8.dp)) { Body("→ " + p.name) } } }
                Small("Automatic forecast refresh is enabled. Watch widget transfer uses the native Weather-screen protocol and is being mapped separately: $widgetStatus")
            }
        }
        GlassCard {
            Column {
                Body("Sports scores")
                Small("Select a match to follow. Scores belong in the watch's native Sports screen, not notifications.")
                Spacer(Modifier.height(6.dp))
                if (matches.isEmpty()) Small("No matches loaded (the score feed may be unreachable).")
                matches.take(20).forEach { m ->
                    Box(Modifier.fillMaxWidth().clickable { follow = if (follow == m.id) "" else m.id; e.follow(if (follow == m.id) m else null) }.padding(vertical = 8.dp)) {
                        Column {
                            Body((if (follow == m.id) "★ " else "") + m.scoreLine())
                            Small(m.league + "  " + m.status + if (m.live) "  LIVE" else "")
                        }
                    }
                }
                Small("Watch widget sync: $widgetStatus")
            }
        }
    }
}

// ------------------------------------------------------------------ NAVIGATE
@Composable
fun NavigateScreen(e: Engine, pickOnMap: (Dest?) -> Unit, picked: Dest?) {
    val scope = rememberCoroutineScope()
    val nav by e.nav.collectAsState(); val err by e.navErr.collectAsState()
    var q by remember { mutableStateOf("") }
    var results by remember { mutableStateOf(listOf<Dest>()) }
    var busy by remember { mutableStateOf(false) }
    Column2 {
        Title("Navigate")
        GlassCard {
            Column {
                Field(q, "Search a place") { q = it }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Pill(if (busy) "Searching" else "Search") {
                        busy = true
                        scope.launch { results = try { Nav.search(q) } catch (_: Exception) { emptyList() }; busy = false }
                    }
                    Pill("Pick on map", false) { pickOnMap(null) }
                }
                results.forEach { d -> Box(Modifier.fillMaxWidth().clickable { pickOnMap(d) }.padding(vertical = 8.dp)) { Body(d.name.take(70)) } }
            }
        }
        picked?.let { d ->
            GlassCard {
                Column {
                    Body("Destination")
                    Small(d.name.take(120))
                    Spacer(Modifier.height(8.dp))
                    Pill("Start navigation", true, st(e)) { e.startNav(d) }
                    if (!st(e)) Small("Connect the watch first.")
                }
            }
        }
        err?.let { GlassCard { Body(it, C.Bad) } }
        nav?.let { n ->
            GlassCard {
                Column {
                    val step = n.route.steps.getOrNull(n.stepIndex + 1)
                    Title(step?.text ?: "Arrive")
                    Body(step?.street?.ifEmpty { "ahead" } ?: "")
                    Row2("Remaining", Nav.fmtDist(n.remainingM))
                    Row2("ETA", Nav.fmtEta(n.remainingS))
                    Spacer(Modifier.height(8.dp))
                    Pill("Stop", false) { e.stopNav() }
                    Small("Turn prompts reach the watch as notifications at 500, 200, 100 and 50 m, at most one every 8 s.")
                }
            }
        }
    }
}

// ------------------------------------------------------------------ DEVICE
@Composable
fun DeviceScreen(e: Engine) {
    val st by e.state.collectAsState(); val det by e.detail.collectAsState()
    val devs by e.devices.collectAsState(); val log by e.log.collectAsState()
    var mp by remember { mutableStateOf(e.prefs.mirrorPhone) }
    Column2 {
        Title("Device")
        GlassCard {
            Column {
                Body(det)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Pill("Scan") { e.scan() }
                    if (e.prefs.lastMac != null) Pill("Reconnect", false) { e.reconnectLast() }
                }
                devs.forEach { d -> Box(Modifier.fillMaxWidth().clickable { e.connect(d) }.padding(vertical = 10.dp)) { Body("${d.name}  ${d.address}  ${d.rssi} dBm") } }
            }
        }
        GlassCard {
            Column {
                val on = st == LinkState.CONNECTED
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Pill("Sync time", true, on) { e.syncTime() }
                    Pill("Vibrate", false, on) { e.vibrate() }
                }
                Spacer(Modifier.height(10.dp))
                Pill("Test notification", true, on) { e.testNotification() }
            }
        }
        GlassCard {
            Column {
                Body("Automatic delivery")
                ToggleRow("Phone notifications", mp) { mp = it; e.prefs.mirrorPhone = it }
                Small("Needs Notification access: Settings > Notification access > PRISM Glass.")
                Spacer(Modifier.height(8.dp))
                AppRoutes.APPS.distinctBy { it.label }.forEach { a ->
                    var on by remember { mutableStateOf(e.prefs.appOn(a.pkg)) }
                    ToggleRow(a.label, on) { on = it; e.prefs.setAppOn(a.pkg, it) }
                }
            }
        }
        GlassCard {
            Column {
                Body("Capabilities")
                Row2("Time sync, 24h clock", "supported*")
                Row2("Notifications", "supported*")
                Row2("Vibrate", "supported*")
                Row2("Live heart rate, steps", "unverified")
                Row2("Brightness", "no known command")
                Row2("SpO2, sleep", "no known command")
                Row2("Custom face install", "not implemented")
                Small("* from your earlier app's protocol, not yet tested on the watch.")
            }
        }
        GlassCard { Column { Body("Log"); log.take(20).forEach { Small(it) } } }
    }
}


@Composable
fun ToggleRow(label: String, on: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Body(label); Switch(on, change)
    }
}
