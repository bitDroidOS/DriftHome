package org.driftvane.launcher.ui

import android.content.Intent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.driftvane.launcher.LauncherModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/*
 * bitDroid "Pixel" home style: the Pixel Launcher look. At a glance (date and weather) on top of
 * page one, app names under the icons, the dock with a search bar under it, its own A–Z app
 * drawer when you swipe up, and the News feed one swipe to the right of the first page.
 */

private val GlanceShadow = Shadow(Color(0x99000000), Offset(0f, 2f), 8f)

/** "At a glance": tap the date for the News feed, tap the weather for bitPrecip. */
@Composable
fun PixelTop(model: LauncherModel, onNews: () -> Unit = {}) {
    val ctx = LocalContext.current
    val tick = LocalResumeTick.current
    var weather by remember { mutableStateOf<BWeather?>(null) }
    var event by remember { mutableStateOf<BEvent?>(null) }
    LaunchedEffect(tick / 6) { loadWeather(ctx)?.let { weather = it } }
    LaunchedEffect(tick) { event = loadNextEvent(ctx) }
    val date = remember(tick) { SimpleDateFormat("EEE, MMM d", Locale.getDefault()).format(Date()) }
    val big = TextStyle(color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.W500, shadow = GlanceShadow)
    val small = TextStyle(color = Color(0xE6FFFFFF), fontSize = 14.sp, fontWeight = FontWeight.W500, shadow = GlanceShadow)
    Column(Modifier.fillMaxSize().padding(start = 24.dp, top = 6.dp, end = 24.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(date, style = big,
                modifier = Modifier.clickable(remember { MutableInteractionSource() }, indication = null) { onNews() })
            val w = weather
            if (w != null) {
                Spacer(Modifier.width(14.dp))
                Row(
                    Modifier.clickable(remember { MutableInteractionSource() }, indication = null) {
                        val i = ctx.packageManager.getLaunchIntentForPackage("com.bitdroid.precip")
                        if (i != null) runCatching { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(weatherEmoji(w.code).first, fontSize = 20.sp)
                    Spacer(Modifier.width(6.dp))
                    Text("${w.temp}°", style = big)
                }
            }
        }
        Spacer(Modifier.height(2.dp))
        val ev = event
        val w = weather
        if (ev != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(6.dp).background(Color(0xFFFFB36B), androidx.compose.foundation.shape.CircleShape))
                Spacer(Modifier.width(8.dp))
                Text("${ev.title} · ${ev.time}", style = small, maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
        } else {
            Text(
                if (w != null) "${weatherEmoji(w.code).second} · H ${w.hi}°  L ${w.lo}°" else "Swipe right for News",
                style = small,
            )
        }
    }
}

/** Pixel's search bar under the dock: a bitDroid mark, "Search", and a mic. */
@Composable
fun PixelSearchBar(model: LauncherModel, modifier: Modifier = Modifier, inDock: Boolean = false, onSearch: () -> Unit) {
    val ctx = LocalContext.current
    Row(
        modifier.fillMaxWidth().padding(horizontal = if (inDock) 12.dp else 20.dp).height(if (inDock) 50.dp else 54.dp)
            .clip(RoundedCornerShape(50)).background(if (inDock) Color.White.copy(alpha = 0.08f) else Color(0xF0222127))
            .clickable(remember { MutableInteractionSource() }, indication = null) { onSearch() }
            .padding(start = 14.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // bitDroid mark: a little four-color switch knob
        Box(
            Modifier.size(28.dp).clip(CircleShape)
                .background(Brush.sweepGradient(listOf(Color(0xFF8B6CFF), Color(0xFFFF6FAE), Color(0xFFFFC15E), Color(0xFF2FD3C0), Color(0xFF8B6CFF)))),
            contentAlignment = Alignment.Center,
        ) { Box(Modifier.size(12.dp).clip(CircleShape).background(Color(0xFF222127))) }
        Spacer(Modifier.width(14.dp))
        Text("Search", color = Color(0xFFC9C5D0), fontSize = 17.sp, modifier = Modifier.weight(1f))
        Box(
            Modifier.size(40.dp).clip(CircleShape)
                .clickable {
                    val voice = Intent(android.speech.RecognizerIntent.ACTION_WEB_SEARCH)
                        .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                            android.speech.RecognizerIntent.LANGUAGE_MODEL_WEB_SEARCH)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    if (runCatching { ctx.startActivity(voice) }.isFailure) onSearch()
                },
            contentAlignment = Alignment.Center,
        ) { MicGlyph(model.accent) }
    }
}

@Composable
private fun MicGlyph(tint: Color) {
    Canvas(Modifier.size(22.dp)) {
        val w = size.width; val h = size.height; val s = w * 0.11f
        // capsule
        drawRoundRect(tint, topLeft = Offset(w * 0.34f, h * 0.06f),
            size = androidx.compose.ui.geometry.Size(w * 0.32f, h * 0.52f),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(w * 0.16f))
        // cup
        drawArc(tint, 0f, 180f, false, topLeft = Offset(w * 0.2f, h * 0.22f),
            size = androidx.compose.ui.geometry.Size(w * 0.6f, h * 0.52f), style = Stroke(s, cap = StrokeCap.Round))
        drawLine(tint, Offset(w * 0.5f, h * 0.74f), Offset(w * 0.5f, h * 0.92f), s, StrokeCap.Round)
    }
}

/**
 * Pixel's swipe-up drawer: a search bar on top, a row of your most-used apps, then every app
 * A–Z with names. Pull down at the top (or tap the handle) to close.
 */
@Composable
fun PixelDrawer(model: LauncherModel, handler: ItemHandler, onClose: () -> Unit, onSearch: () -> Unit) {
    val cols = model.columns.coerceIn(4, 6)
    val all = remember(model.apps.size, model.hiddenApps.size, model.iconTheme) {
        model.visibleApps().sortedBy { it.label.lowercase() }
    }
    val suggested = remember(model.apps.size, model.hiddenApps.size) {
        model.visibleApps().filter { model.launches(it.key) > 0 }
            .sortedByDescending { model.launches(it.key) }.take(cols)
    }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 10.dp)) {
        item(key = "pixel-head") {
            Column {
                Box(Modifier.fillMaxWidth().clickable { onClose() }.padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                    Box(Modifier.width(36.dp).height(4.dp).background(Color(0x66FFFFFF), RoundedCornerShape(50)))
                }
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 8.dp).height(52.dp)
                        .clip(RoundedCornerShape(50)).background(Color(0xFF2A2930))
                        .clickable { onSearch() }.padding(horizontal = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Canvas(Modifier.size(18.dp)) {
                        val r = size.minDimension * 0.33f
                        val c = Offset(size.width * 0.42f, size.height * 0.42f)
                        drawCircle(Color(0xFFC9C5D0), r, c, style = Stroke(size.minDimension * 0.13f))
                        drawLine(Color(0xFFC9C5D0), c + Offset(r * 0.72f, r * 0.72f),
                            Offset(size.width * 0.92f, size.height * 0.92f), size.minDimension * 0.14f, StrokeCap.Round)
                    }
                    Spacer(Modifier.width(14.dp))
                    Text("Search apps", color = Color(0xFFC9C5D0), fontSize = 16.sp)
                }
                if (suggested.isNotEmpty()) {
                    Spacer(Modifier.height(14.dp))
                    Row(Modifier.fillMaxWidth()) {
                        suggested.forEach { app -> Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { LibIcon(app, 54f, true, handler, model) } }
                        repeat(cols - suggested.size) { Spacer(Modifier.weight(1f)) }
                    }
                    Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp).height(1.dp).background(Color(0x22FFFFFF)))
                } else Spacer(Modifier.height(12.dp))
            }
        }
        items(all.chunked(cols), key = { "px" + it.first().key }) { row ->
            Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), horizontalArrangement = Arrangement.Start) {
                row.forEach { app -> Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { LibIcon(app, 54f, true, handler, model) } }
                repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        item(key = "pixel-end") { Spacer(Modifier.height(90.dp)) }
    }
}
