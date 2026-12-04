package com.prism.glass.ui

import android.view.ViewGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.prism.glass.data.Dest
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker

@Composable
fun MapPicker(startLat: Double, startLon: Double, onPick: (Dest) -> Unit, onCancel: () -> Unit) {
    var pin by remember { mutableStateOf<GeoPoint?>(null) }
    Box(Modifier.fillMaxSize()) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                MapView(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                    setTileSource(TileSourceFactory.MAPNIK)
                    setMultiTouchControls(true)
                    controller.setZoom(15.0)
                    controller.setCenter(GeoPoint(startLat, startLon))
                    val marker = Marker(this)
                    overlays.add(MapEventsOverlay(object : MapEventsReceiver {
                        override fun singleTapConfirmedHelper(p: GeoPoint): Boolean {
                            pin = p
                            marker.position = p
                            if (!overlays.contains(marker)) overlays.add(marker)
                            invalidate()
                            return true
                        }

                        override fun longPressHelper(p: GeoPoint): Boolean = false
                    }))
                }
            },
            onRelease = { it.onDetach() }
        )
        Column(Modifier.align(Alignment.BottomCenter).padding(20.dp)) {
            GlassCard {
                Column {
                    Body(pin?.let { String.format("%.5f, %.5f", it.latitude, it.longitude) } ?: "Tap the map to drop a pin")
                    androidx.compose.foundation.layout.Spacer(Modifier.padding(4.dp))
                    androidx.compose.foundation.layout.Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp)) {
                        Pill("Use this place", true, pin != null) {
                            pin?.let { onPick(Dest(String.format("Pinned place (%.4f, %.4f)", it.latitude, it.longitude), it.latitude, it.longitude)) }
                        }
                        Pill("Cancel", false) { onCancel() }
                    }
                }
            }
        }
    }
}
