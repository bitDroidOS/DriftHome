package org.driftvane.launcher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/*
 * Little pictures of each home style (Bloom, bitDroid 2, Feed) for setup and Home settings, so
 * you see what you're picking before you pick it.
 */

private val Wall = Brush.linearGradient(listOf(Color(0xFF6D47D1), Color(0xFF151325), Color(0xFF0F5C63)))
private val IconShape = RoundedCornerShape(34)
private val Tones = listOf(Color(0xFFDFE0FF), Color(0xFFFFD8E4), Color(0xFFC8F1E6), Color(0xFFFFE3C2))

/** A preview card with the style's name under it; a white ring when it's the one in use. */
@Composable
fun HomeStylePreviewCard(id: String, name: String, selected: Boolean, fav: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.clickable(onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(22.dp))
                .border(if (selected) 3.dp else 1.dp, if (selected) Color.White else Color.White.copy(alpha = 0.15f), RoundedCornerShape(22.dp))
        ) { HomeStylePreview(id) }
        Spacer(Modifier.height(8.dp))
        Text(if (fav) "$name ★" else name, color = Color.White, fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.W800 else FontWeight.W600)
    }
}

/** The picture itself: a tiny phone screen in that style. */
@Composable
fun HomeStylePreview(id: String) {
    Column(Modifier.fillMaxSize().background(Wall).padding(7.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        when (id) {
            "bitdroid2" -> {
                Row(Modifier.fillMaxWidth().weight(1.3f), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Box(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(10.dp)).background(Color(0x8C12101E)),
                        contentAlignment = Alignment.Center) {
                        Text("4\n20", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Light, lineHeight = 14.sp)
                    }
                    Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Box(Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(10.dp))
                            .background(Brush.linearGradient(listOf(Color(0xFFFFB36B), Color(0xFFFF5C8A), Color(0xFF6B3CFF)))))
                        Box(Modifier.fillMaxWidth().weight(1f).clip(CircleShape).background(Color(0x8C12101E)))
                    }
                }
                IconRows(2)
                Spacer(Modifier.weight(0.4f))
                Box(Modifier.fillMaxWidth().height(20.dp).clip(RoundedCornerShape(10.dp)).background(Color(0x8C12101E)))
            }
            "pixel" -> {
                Column(Modifier.fillMaxWidth().weight(0.7f).padding(start = 3.dp, top = 2.dp)) {
                    Text("Wed, Dec 3  ☀ 41°", color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.W600, maxLines = 1)
                    Text("Sunny · H 45°", color = Color.White.copy(alpha = 0.8f), fontSize = 7.sp, maxLines = 1)
                }
                Spacer(Modifier.weight(0.8f))
                repeat(2) { r ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        repeat(5) { c -> Box(Modifier.size(11.dp).clip(IconShape).background(Tones[(r + c) % Tones.size])) }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    repeat(5) { c -> Box(Modifier.size(11.dp).clip(IconShape).background(Tones[c % Tones.size])) }
                }
                Box(Modifier.fillMaxWidth().height(13.dp).clip(CircleShape).background(Color(0xF0222127)))
            }
            "feed" -> {
                Box(Modifier.fillMaxWidth().weight(1.2f).clip(RoundedCornerShape(12.dp))
                    .background(Brush.linearGradient(listOf(Color(0xFFFF8A7A), Color(0xFF7B5CFF)))).padding(6.dp)) {
                    Text("Now", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.W800)
                }
                Row(Modifier.fillMaxWidth().weight(0.9f), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    repeat(3) { i ->
                        Column(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(9.dp)).background(Color.White.copy(alpha = 0.12f)).padding(4.dp)) {
                            Box(Modifier.size(12.dp).clip(IconShape).background(Tones[i]))
                        }
                    }
                }
                Spacer(Modifier.weight(0.5f))
                Dock()
            }
            else -> { // bloom
                Box(Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(14.dp)).background(Color(0xFFEADDFF)),
                    contentAlignment = Alignment.Center) {
                    Text("4:20", color = Color(0xFF21005D), fontSize = 20.sp, fontWeight = FontWeight.W800)
                }
                Box(Modifier.fillMaxWidth().height(16.dp).clip(CircleShape).background(Color(0xFFFFD8E4)))
                IconRows(2)
                Spacer(Modifier.weight(0.3f))
                Dock()
            }
        }
    }
}

@Composable
private fun IconRows(rows: Int) {
    repeat(rows) { r ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            repeat(4) { c -> Box(Modifier.size(14.dp).clip(IconShape).background(Tones[(r + c) % Tones.size])) }
        }
    }
}

@Composable
private fun Dock() {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Color.White.copy(alpha = 0.1f)).padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceEvenly) {
        repeat(4) { c -> Box(Modifier.size(13.dp).clip(IconShape).background(Tones[c])) }
    }
}

