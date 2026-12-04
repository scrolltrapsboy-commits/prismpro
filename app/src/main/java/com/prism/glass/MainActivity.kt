package com.prism.glass

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.prism.glass.data.Dest
import com.prism.glass.service.WatchService
import com.prism.glass.ui.Bg
import com.prism.glass.ui.C
import com.prism.glass.ui.DeviceScreen
import com.prism.glass.ui.FacesScreen
import com.prism.glass.ui.GlassCard
import com.prism.glass.ui.HomeScreen
import com.prism.glass.ui.LiveScreen
import com.prism.glass.ui.MapPicker
import com.prism.glass.ui.NavigateScreen
import com.prism.glass.ui.Pill
import com.prism.glass.ui.Body
import com.prism.glass.ui.Small
import org.osmdroid.config.Configuration

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Configuration.getInstance().load(this, getSharedPreferences("osmdroid", MODE_PRIVATE))
        Configuration.getInstance().userAgentValue = packageName
        val engine = PrismApp.engine!!
        setContent { Root(engine) }
    }

    @Composable
    fun Root(e: com.prism.glass.engine.Engine) {
        var tab by remember { mutableStateOf(0) }
        var mapOpen by remember { mutableStateOf(false) }
        var picked by remember { mutableStateOf<Dest?>(null) }
        val perms = remember {
            val l = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
            if (Build.VERSION.SDK_INT >= 31) { l.add(Manifest.permission.BLUETOOTH_SCAN); l.add(Manifest.permission.BLUETOOTH_CONNECT) }
            if (Build.VERSION.SDK_INT >= 33) l.add(Manifest.permission.POST_NOTIFICATIONS)
            l.toTypedArray()
        }
        val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            try { startForegroundService(Intent(this@MainActivity, WatchService::class.java)) } catch (_: Exception) {}
        }
        LaunchedEffect(Unit) { launcher.launch(perms) }

        Box(Modifier.fillMaxSize().background(Bg)) {
            if (mapOpen) {
                val me = e.lastKnown()
                MapPicker(me?.latitude ?: 20.0, me?.longitude ?: 78.0,
                    onPick = { picked = it; mapOpen = false },
                    onCancel = { mapOpen = false })
            } else {
                Column(Modifier.fillMaxSize().statusBarsPadding()) {
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 12.dp)) {
                        when (tab) {
                            0 -> HomeScreen(e)
                            1 -> FacesScreen(e)
                            2 -> LiveScreen(e)
                            3 -> NavigateScreen(e, pickOnMap = { d -> if (d == null) mapOpen = true else picked = d }, picked = picked)
                            else -> {
                                DeviceScreen(e)
                                Pill("Open notification access", false) { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
                            }
                        }
                    }
                    NavBar(tab) { tab = it }
                }
            }
        }
    }

    @Composable
    fun NavBar(sel: Int, pick: (Int) -> Unit) {
        val labels = listOf("Home", "Faces", "Live", "Navi", "Device")
        Row(
            Modifier.fillMaxWidth().padding(16.dp).clip(RoundedCornerShape(50)).background(C.Navy).height(64.dp),
            horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically
        ) {
            labels.forEachIndexed { i, l ->
                Box(
                    Modifier.clip(RoundedCornerShape(50)).background(if (i == sel) C.Lime else C.Navy).clickable { pick(i) }.padding(horizontal = 14.dp, vertical = 10.dp)
                ) { Text(l, color = if (i == sel) C.Navy else androidx.compose.ui.graphics.Color.White, fontSize = 14.sp) }
            }
        }
    }
}
