package com.prism.glass.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object C {
    val Lime = Color(0xFFD6FF3C)
    val Navy = Color(0xFF16202E)
    val Ink = Color(0xFF111A26)
    val Ink2 = Color(0xFF3B4757)
    val White = Color(0xFFFFFFFF)
    val Bad = Color(0xFFB3261E)
    val Good = Color(0xFF2E7D32)
    val BgTop = Color(0xFFB9C9D8)
    val BgMid = Color(0xFF8FA6BC)
    val BgBot = Color(0xFF5F7791)
}

val Bg = Brush.verticalGradient(listOf(C.BgTop, C.BgMid, C.BgBot))

@Composable
fun GlassCard(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, pad: Dp = 18.dp, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(28.dp)
    var m = modifier
        .fillMaxWidth()
        .clip(shape)
        .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.60f), Color.White.copy(alpha = 0.30f))))
        .border(BorderStroke(1.dp, Brush.linearGradient(listOf(Color.White.copy(alpha = 0.9f), Color.White.copy(alpha = 0.15f)))), shape)
    if (onClick != null) m = m.clickable { onClick() }
    Box(m.padding(pad)) { content() }
}

@Composable
fun Title(text: String) = Text(text, color = C.Ink, fontSize = 30.sp, fontWeight = FontWeight.Bold)

@Composable
fun Body(text: String, color: Color = C.Ink) = Text(text, color = color, fontSize = 16.sp)

@Composable
fun Small(text: String) = Text(text, color = C.Ink2, fontSize = 13.sp)

@Composable
fun Pill(text: String, filled: Boolean = true, enabled: Boolean = true, onClick: () -> Unit) {
    val bg = if (!enabled) Color.White.copy(alpha = 0.3f) else if (filled) C.Lime else C.Navy
    val fg = if (!enabled) C.Ink2 else if (filled) C.Navy else Color.White
    Box(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(bg)
            .let { if (enabled) it.clickable { onClick() } else it }
            .height(48.dp)
            .padding(horizontal = 22.dp),
        contentAlignment = Alignment.Center
    ) { Text(text, color = fg, fontSize = 15.sp, fontWeight = FontWeight.SemiBold) }
}

@Composable
fun Row2(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Body(label, C.Ink2); Body(value)
    }
}

@Composable
fun Dot(color: Color) = Box(Modifier.size(10.dp).clip(CircleShape).background(color))

@Composable
fun Column2(content: @Composable () -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(14.dp)) { content() }
