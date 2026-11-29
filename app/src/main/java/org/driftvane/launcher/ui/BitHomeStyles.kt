package org.driftvane.launcher.ui

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.driftvane.launcher.AppEntry
import org.driftvane.launcher.LauncherModel
import java.util.Calendar
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * bitDroid home styles 5–18: whole-page layouts for the first home page. The dock, drawer,
 * search and settings stay exactly as they are; only page one changes. Other pages keep the
 * normal grid, so nothing you placed is lost when you switch styles.
 */
object BitHomeStyles {
    val styles = listOf(
        "bitdroid2" to "bitDroid 2", "bento" to "Bento", "minimal" to "Minimal text", "feed" to "Feed", "ambient" to "Ambient",
        "stickers" to "Sticker stack", "paper" to "Paper", "terminal" to "Terminal", "arc" to "Arc dial",
        "mosaic" to "Mosaic", "focus" to "Focus list", "float" to "Float", "routine" to "Routine",
        "vinyl" to "Vinyl", "control" to "Control center",
    )
    val ids = styles.map { it.first }.toSet()

    fun hint(id: String): String = when (id) {
        "bitdroid2" -> "Glass widgets over your wallpaper (the default)"
        "bento" -> "Huge clock and big widget tiles"
        "minimal" -> "Just app names, pure black"
        "feed" -> "What's happening, then live cards"
        "ambient" -> "Greeting and colors that follow the day"
        "stickers" -> "Your apps as tilted cards"
        "paper" -> "Light magazine look"
        "terminal" -> "Neon monospace, type to open"
        "arc" -> "Apps on a thumb-height dial"
        "mosaic" -> "Live tiles in mixed sizes"
        "focus" -> "Today's to-do list"
        "float" -> "Glowing app bubbles drifting"
        "routine" -> "Apps for this time of day"
        "vinyl" -> "A turntable for your music"
        "control" -> "Quick toggles on your home"
        else -> ""
    }
}

/** Favorite apps: the dock first, then the ones you open most. */
private fun favorites(model: LauncherModel, n: Int): List<AppEntry> {
    val dock = model.dock.mapNotNull { model.apps[it] }
    val rest = model.apps.values.filter { a -> dock.none { it.key == a.key } }
        .sortedByDescending { model.launches(it.key) }
    return (dock + rest).distinctBy { it.key }.take(n)
}

private fun launch(handler: ItemHandler, key: String) = handler.tap(key, Rect.Zero)

@Composable
private fun AppDot(e: AppEntry, size: Dp, shape: androidx.compose.ui.graphics.Shape, handler: ItemHandler, modifier: Modifier = Modifier) {
    Box(
        modifier.size(size).clip(shape).clickable { launch(handler, e.key) },
        contentAlignment = Alignment.Center,
    ) { Image(e.icon, e.label, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
}

@Composable
fun BitHomeStyle(model: LauncherModel, style: String, handler: ItemHandler) {
    val live = rememberLive()
    val ctx = LocalContext.current
    when (style) {
        "bitdroid2" -> BitDroid2Home(model, live, handler)
        "bento" -> Column(Modifier.fillMaxSize().padding(horizontal = 18.dp)) {
            val parts = live.time.split(":")
            Text(parts.getOrElse(0) { "" }, color = Color.White, fontSize = 110.sp, fontWeight = FontWeight.Black, lineHeight = 100.sp)
            Text(parts.getOrElse(1) { "" }, color = model.accent, fontSize = 110.sp, fontWeight = FontWeight.Black, lineHeight = 100.sp)
            Text(live.day, color = Color.White.copy(alpha = 0.75f), fontSize = 18.sp)
            Spacer(Modifier.height(18.dp))
            Row(Modifier.fillMaxWidth().height(150.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                NowCard(model, live, Modifier.weight(1f).fillMaxHeight(), RoundedCornerShape(36.dp))
                Box(Modifier.weight(1f).fillMaxHeight().clip(CircleShape).background(model.accent.copy(alpha = 0.35f)),
                    contentAlignment = Alignment.Center) {
                    Text("${live.battery}%", color = Color.White, fontSize = 36.sp, fontWeight = FontWeight.Black)
                }
            }
        }
        "minimal" -> LazyColumn(Modifier.fillMaxSize().background(Color.Black).padding(horizontal = 28.dp)) {
            item { Spacer(Modifier.height(24.dp)) }
            items(favorites(model, 9), key = { it.key }) { e ->
                Text(e.label, color = Color.White, fontSize = 38.sp, fontWeight = FontWeight.Light,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth().clickable { launch(handler, e.key) }.padding(vertical = 10.dp))
            }
            item { Text("${live.time} · ${live.battery}% · swipe up for all apps", color = Color.White.copy(alpha = 0.4f),
                fontSize = 15.sp, modifier = Modifier.padding(top = 20.dp)) }
        }
        "feed" -> Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            NowCard(model, live, Modifier.fillMaxWidth().height(260.dp), RoundedCornerShape(40.dp), big = true)
            Spacer(Modifier.height(14.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(favorites(model, 8), key = { it.key }) { e ->
                    Column(
                        Modifier.width(150.dp).height(190.dp).clip(RoundedCornerShape(30.dp))
                            .background(Color.White.copy(alpha = 0.1f)).clickable { launch(handler, e.key) }.padding(16.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Image(e.icon, null, Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)))
                        Text(e.label, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 2)
                    }
                }
            }
        }
        "ambient" -> {
            val hr = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            val (greet, tint) = when (hr) {
                in 5..11 -> "Good morning" to Color(0xFFFFD98A)
                in 12..16 -> "Good afternoon" to Color(0xFF9AD0FF)
                in 17..20 -> "Good evening" to Color(0xFFFFB27A)
                else -> "Good night" to Color(0xFFB9B3FF)
            }
            Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, tint.copy(alpha = 0.25f))))
                .padding(horizontal = 26.dp)) {
                Text(greet, color = tint, fontSize = 30.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 30.dp))
                Text("${live.day} · ${live.battery}%" + (live.playing?.let { " · ${it.title}" } ?: ""),
                    color = tint.copy(alpha = 0.8f), fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(40.dp))
                val apps = favorites(model, 6)
                val petals = listOf(
                    RoundedCornerShape(50, 50, 20, 50), RoundedCornerShape(20, 50, 50, 50), CircleShape,
                    CircleShape, RoundedCornerShape(50, 20, 50, 50), RoundedCornerShape(50, 50, 50, 20))
                for (row in 0 until 2) Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                    for (col in 0 until 3) apps.getOrNull(row * 3 + col)?.let { AppDot(it, 76.dp, petals[row * 3 + col], handler) }
                }
            }
        }
        "stickers" -> LazyColumn(Modifier.fillMaxSize().padding(horizontal = 18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val colors = listOf(Color(0xFF7C8CFF), Color(0xFFFF8A5C), Color(0xFF6DD58C), Color(0xFFFFD98A), Color(0xFFFF5C8A), Color(0xFF5CC8FF))
            val apps = favorites(model, 8)
            items(apps.size) { i ->
                val e = apps[i]
                Row(
                    Modifier.fillMaxWidth().height(110.dp).rotate(if (i % 2 == 0) -2.5f else 2f)
                        .clip(RoundedCornerShape(32.dp)).background(colors[i % colors.size])
                        .clickable { launch(handler, e.key) }.padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Image(e.icon, null, Modifier.size(56.dp).clip(RoundedCornerShape(16.dp)))
                    Text(e.label, color = Color(0xFF15131C), fontSize = 24.sp, fontWeight = FontWeight.Black,
                        modifier = Modifier.padding(start = 16.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        "paper" -> Column(Modifier.fillMaxSize().background(Color(0xFFF3EFE6)).padding(horizontal = 26.dp)) {
            val dow = java.text.SimpleDateFormat("EEEE", java.util.Locale.getDefault()).format(java.util.Date())
            val date = java.text.SimpleDateFormat("MMMM d", java.util.Locale.getDefault()).format(java.util.Date())
            Text(dow, color = Color(0xFF1D1A14), fontSize = 52.sp, fontFamily = FontFamily.Serif, modifier = Modifier.padding(top = 30.dp))
            Text("$date · ${live.time}", color = Color(0xFF7A6F5C), fontSize = 20.sp, fontFamily = FontFamily.Serif)
            Box(Modifier.fillMaxWidth().padding(vertical = 18.dp).height(2.dp).background(Color(0xFF1D1A14)))
            val apps = favorites(model, 8)
            for (row in 0 until 2) Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                for (col in 0 until 4) apps.getOrNull(row * 4 + col)?.let { e ->
                    Box(Modifier.size(68.dp).clip(CircleShape).background(if ((row * 4 + col) % 5 == 1) Color(0xFFC0392B) else Color(0xFF1D1A14))
                        .clickable { launch(handler, e.key) }, contentAlignment = Alignment.Center) {
                        Text(e.label.take(1), color = Color(0xFFF3EFE6), fontSize = 26.sp, fontFamily = FontFamily.Serif)
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            live.playing?.let { Text("“${it.title}” by ${it.artist} is playing.", color = Color(0xFF7A6F5C),
                fontSize = 18.sp, fontStyle = FontStyle.Italic, fontFamily = FontFamily.Serif, modifier = Modifier.padding(bottom = 20.dp)) }
        }
        "terminal" -> {
            val neon = Color(0xFF5CC8FF)
            var cmd by remember { mutableStateOf("") }
            Column(Modifier.fillMaxSize().padding(horizontal = 22.dp)) {
                Text(live.time, color = neon, fontSize = 76.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.padding(top = 20.dp))
                val bars = (live.battery / 10).coerceIn(0, 10)
                Text("> battery ${live.battery}% " + "▓".repeat(bars) + "░".repeat(10 - bars), color = neon.copy(alpha = 0.7f),
                    fontFamily = FontFamily.Monospace, fontSize = 15.sp)
                live.playing?.let { Text("> playing: ${it.title}", color = neon.copy(alpha = 0.7f), fontFamily = FontFamily.Monospace, fontSize = 15.sp) }
                Spacer(Modifier.height(16.dp))
                val match = if (cmd.isBlank()) emptyList() else model.apps.values.filter { it.label.contains(cmd, true) }.take(5)
                match.forEach { e ->
                    Text("  ${e.label}", color = neon, fontFamily = FontFamily.Monospace, fontSize = 18.sp,
                        modifier = Modifier.clickable { cmd = ""; launch(handler, e.key) }.padding(vertical = 4.dp))
                }
                Spacer(Modifier.weight(1f))
                Row(Modifier.fillMaxWidth().padding(bottom = 16.dp).border(2.dp, neon, RoundedCornerShape(12.dp)).padding(14.dp)) {
                    Text("$ open ", color = neon, fontFamily = FontFamily.Monospace, fontSize = 18.sp)
                    BasicTextField(cmd, { cmd = it }, singleLine = true,
                        textStyle = TextStyle(color = neon, fontFamily = FontFamily.Monospace, fontSize = 18.sp),
                        cursorBrush = SolidColor(neon), modifier = Modifier.weight(1f))
                }
            }
        }
        "arc" -> {
            val apps = favorites(model, 12)
            var center by remember { mutableIntStateOf(0) }
            var drag by remember { mutableStateOf(0f) }
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(live.time, color = Color.White, fontSize = 64.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 30.dp))
                Spacer(Modifier.weight(1f))
                BoxWithConstraints(Modifier.fillMaxWidth().height(220.dp).pointerInput(apps.size) {
                    detectHorizontalDragGestures(onDragEnd = { drag = 0f }) { ch, dx ->
                        ch.consume(); drag += dx
                        if (abs(drag) > 90f && apps.isNotEmpty()) { center = (center + if (drag < 0) 1 else -1).mod(apps.size); drag = 0f }
                    }
                }) {
                    val w = maxWidth
                    for (i in -3..3) {
                        if (apps.isEmpty()) break
                        val e = apps[(center + i).mod(apps.size)]
                        val angle = i * 0.33f
                        val x = w / 2 + (w * 0.62f) * sin(angle) - 36.dp
                        val y = 40.dp + 120.dp * (1f - cos(angle))
                        val s = if (i == 0) 84.dp else 64.dp
                        AppDot(e, s, CircleShape, handler, Modifier.offset(x - (s - 72.dp) / 2, y))
                    }
                }
                apps.getOrNull(center)?.let { Text(it.label, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold) }
                Spacer(Modifier.height(60.dp))
            }
        }
        "mosaic" -> {
            val apps = favorites(model, 9)
            val spans = listOf(2, 1, 1, 1, 1, 1, 2, 1, 1)
            val colors = listOf(model.accent, Color(0xFF6DD58C), Color(0xFF5CC8FF), Color(0xFFFFB547), Color(0xFFFF5C8A),
                Color(0xFFC792EA), Color(0xFF24305A), Color(0xFF1A3A2A), Color(0xFF3A1A2A))
            LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                var i = 0
                val rows = mutableListOf<List<Int>>()
                while (i < apps.size) {
                    val r = mutableListOf<Int>(); var w = 0
                    while (i < apps.size && w + spans[i % spans.size] <= 3) { r += i; w += spans[i % spans.size]; i++ }
                    rows += r
                }
                items(rows.size) { ri ->
                    Row(Modifier.fillMaxWidth().height(if (ri == 0) 160.dp else 110.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        rows[ri].forEach { idx ->
                            val e = apps[idx]
                            Box(Modifier.weight(spans[idx % spans.size].toFloat()).fillMaxHeight().clip(RoundedCornerShape(24.dp))
                                .background(colors[idx % colors.size]).clickable { launch(handler, e.key) }.padding(12.dp)) {
                                Image(e.icon, null, Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)))
                                Text(e.label, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                                    modifier = Modifier.align(Alignment.BottomStart))
                            }
                        }
                    }
                }
            }
        }
        "focus" -> {
            val prefs = remember { ctx.getSharedPreferences("bit_focus_list", Context.MODE_PRIVATE) }
            val todos = remember { mutableStateListOf<String>().apply { addAll(prefs.getString("items", "")!!.split('\n').filter { it.isNotBlank() }) } }
            fun save() { prefs.edit().putString("items", todos.joinToString("\n")).apply() }
            var add by remember { mutableStateOf("") }
            Column(Modifier.fillMaxSize().padding(horizontal = 18.dp)) {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(40.dp))
                    .background(Brush.linearGradient(listOf(model.accent.copy(alpha = 0.45f), Color(0xFF0A0A0F)))).padding(24.dp)) {
                    Text("Today", color = Color.White.copy(alpha = 0.7f), fontSize = 18.sp)
                    val open = todos.count { !it.startsWith("✓") }
                    Text(if (open == 0) "All done" else "$open thing" + (if (open == 1) "" else "s"), color = Color.White, fontSize = 48.sp, fontWeight = FontWeight.Black)
                    Spacer(Modifier.height(12.dp))
                    todos.toList().forEachIndexed { i, t ->
                        val done = t.startsWith("✓")
                        Text((if (done) "☑ " else "☐ ") + t.removePrefix("✓"), color = if (done) Color(0xFF6DD58C) else Color.White,
                            fontSize = 20.sp, modifier = Modifier.fillMaxWidth().clickable {
                                todos[i] = if (done) t.removePrefix("✓") else "✓$t"; save()
                            }.padding(vertical = 6.dp))
                    }
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(20.dp)).background(Color.White.copy(alpha = 0.1f)).padding(12.dp)) {
                        BasicTextField(add, { add = it }, singleLine = true, textStyle = TextStyle(color = Color.White, fontSize = 17.sp),
                            cursorBrush = SolidColor(Color.White), modifier = Modifier.weight(1f))
                        Text("Add", color = model.accent, fontWeight = FontWeight.Bold, modifier = Modifier.clickable {
                            if (add.isNotBlank()) { todos.add(add.trim()); add = ""; save() }
                        })
                    }
                    if (todos.any { it.startsWith("✓") }) Text("Clear done", color = Color.White.copy(alpha = 0.5f), fontSize = 14.sp,
                        modifier = Modifier.padding(top = 8.dp).clickable { todos.removeAll { it.startsWith("✓") }; save() })
                }
            }
        }
        "float" -> {
            val apps = favorites(model, 7)
            val tr = rememberInfiniteTransition(label = "float")
            val t by tr.animateFloat(0f, (2 * Math.PI).toFloat(), infiniteRepeatable(tween(30_000, easing = LinearEasing)), label = "t")
            val glow = listOf(Color(0xFFFF5C8A), Color(0xFF5CC8FF), Color(0xFF6DD58C), Color(0xFFFFB547), Color(0xFFC792EA), Color(0xFF7C8CFF), Color(0xFFFF8A5C))
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val w = maxWidth; val h = maxHeight
                apps.forEachIndexed { i, e ->
                    val bx = w * (0.15f + 0.7f * ((i * 0.37f) % 1f)) + 24.dp * sin(t + i * 1.7f)
                    val by = h * (0.12f + 0.7f * ((i * 0.61f) % 1f)) + 18.dp * cos(t * 1.3f + i)
                    Box(Modifier.offset(bx - 36.dp, by - 36.dp).size(72.dp).clip(CircleShape)
                        .background(glow[i % glow.size].copy(alpha = 0.35f)).padding(8.dp)) {
                        AppDot(e, 56.dp, CircleShape, handler)
                    }
                }
            }
        }
        "routine" -> {
            val hr = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            val all = favorites(model, 12)
            val groups = listOf("Morning" to all.take(4), "Work" to all.drop(4).take(4), "Evening" to all.drop(8).take(4))
            val nowIdx = when (hr) { in 5..11 -> 0; in 12..17 -> 1; else -> 2 }
            val ordered = listOf(groups[nowIdx]) + groups.filterIndexed { i, _ -> i != nowIdx }
            Column(Modifier.fillMaxSize().padding(horizontal = 22.dp)) {
                ordered.forEachIndexed { gi, (name, apps) ->
                    Text(if (gi == 0) "$name · now" else name, color = if (gi == 0) model.accent else Color.White.copy(alpha = 0.6f),
                        fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 22.dp, bottom = 10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        apps.forEach { AppDot(it, if (gi == 0) 72.dp else 56.dp, RoundedCornerShape(22.dp), handler) }
                    }
                }
            }
        }
        "vinyl" -> {
            val np = live.playing
            val art = remember(np?.art) { np?.art?.let { it.asImageBitmap() } }
            val tr = rememberInfiniteTransition(label = "spin")
            val spin by tr.animateFloat(0f, 360f, infiniteRepeatable(tween(6000, easing = LinearEasing)), label = "s")
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                Spacer(Modifier.height(40.dp))
                Box(Modifier.size(300.dp).clip(CircleShape).background(Color(0xFF1F1A14))
                    .clickable { np?.let { openPlayer(ctx, it) } }, contentAlignment = Alignment.Center) {
                    Box(Modifier.size(260.dp).graphicsLayer { rotationZ = if (np != null) spin else 0f }.clip(CircleShape)
                        .background(Brush.radialGradient(listOf(Color(0xFF1A1A1A), Color(0xFF0E0E0E), Color(0xFF1A1A1A)))),
                        contentAlignment = Alignment.Center) {
                        Box(Modifier.size(100.dp).clip(CircleShape).background(model.accent)) {
                            if (art != null) Image(art, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        }
                    }
                }
                Text(np?.title ?: "Nothing playing", color = Color(0xFFF3D9B0), fontSize = 26.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 20.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                np?.let { Text(it.artist, color = Color(0xFFB89A70), fontSize = 16.sp) }
            }
        }
        "control" -> {
            val tiles = listOf(
                Triple("Wi-Fi", Settings.Panel.ACTION_WIFI, Color(0xFFB9C3FF)),
                Triple("Internet", Settings.Panel.ACTION_INTERNET_CONNECTIVITY, Color(0xFFC8F0D8)),
                Triple("Volume", Settings.Panel.ACTION_VOLUME, Color(0xFFFFD6E8)),
                Triple("NFC", Settings.Panel.ACTION_NFC, Color(0xFFFFE6B3)),
                Triple("Bluetooth", Settings.ACTION_BLUETOOTH_SETTINGS, Color(0xFF2A2F4A)),
                Triple("Display", Settings.ACTION_DISPLAY_SETTINGS, Color(0xFF2A2F4A)),
            )
            Column(Modifier.fillMaxSize().padding(horizontal = 18.dp)) {
                Text(live.time, color = Color.White, fontSize = 48.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 16.dp))
                Text("${live.day} · ${live.battery}%" + if (live.charging) " charging" else "", color = Color.White.copy(alpha = 0.7f), fontSize = 16.sp)
                Spacer(Modifier.height(16.dp))
                for (row in 0 until 3) Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    for (col in 0 until 2) {
                        val (name, action, c) = tiles[row * 2 + col]
                        val dark = c.red + c.green + c.blue < 1.2f
                        Box(Modifier.weight(1f).height(84.dp).clip(RoundedCornerShape(28.dp)).background(c)
                            .clickable { runCatching { ctx.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
                            .padding(18.dp), contentAlignment = Alignment.CenterStart) {
                            Text(name, color = if (dark) Color.White else Color(0xFF15131C), fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                NowCard(model, live, Modifier.fillMaxWidth().height(110.dp), RoundedCornerShape(30.dp))
            }
        }
    }
}

/** What's playing (tap to open it), or the date if nothing is. */
@Composable
private fun NowCard(model: LauncherModel, live: Live, modifier: Modifier, shape: androidx.compose.ui.graphics.Shape, big: Boolean = false) {
    val ctx = LocalContext.current
    val np = live.playing
    val art = remember(np?.art) { np?.art?.let { it.asImageBitmap() } }
    Box(
        modifier.clip(shape)
            .background(Brush.linearGradient(listOf(model.accent, model.accent.copy(alpha = 0.4f))))
            .clickable { np?.let { openPlayer(ctx, it) } },
    ) {
        if (art != null) {
            Image(art, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop, alpha = 0.55f)
            Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = 0.25f)))
        }
        Column(Modifier.matchParentSize().padding(18.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Text(if (np != null) "Now playing" else "Today", color = Color.White.copy(alpha = 0.8f), fontSize = 14.sp)
            Column {
                Text(np?.title ?: live.day, color = Color.White, fontSize = if (big) 32.sp else 20.sp, fontWeight = FontWeight.Black,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                np?.artist?.takeIf { it.isNotBlank() }?.let { Text(it, color = Color.White.copy(alpha = 0.85f), fontSize = 15.sp, maxLines = 1) }
            }
        }
    }
}


/** Frosted glass over the wallpaper, the bitDroid 2 look. */
private fun Modifier.glass2(shape: androidx.compose.ui.graphics.Shape): Modifier = this
    .clip(shape)
    .background(Color(0xFF12101E).copy(alpha = 0.55f))
    .border(1.dp, Color.White.copy(alpha = 0.08f), shape)

/**
 * bitDroid 2 home: a bento of glass widgets on top (tall clock + weather-free day card, now
 * playing, battery circle), then two rows of your favorite apps. Dock and search pill are the
 * launcher's own (glass dock, search pill on).
 */
@Composable
private fun BitDroid2Home(model: LauncherModel, live: Live, handler: ItemHandler) {
    val ctx = LocalContext.current
    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 18.dp)) {
        val tilesH = (maxHeight * 0.5f).coerceIn(250.dp, 360.dp)
        Column(Modifier.fillMaxSize()) {
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth().height(tilesH), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                // tall clock tile: tap for the clock app
                val parts = live.time.split(":")
                Column(
                    Modifier.weight(1f).fillMaxHeight().glass2(RoundedCornerShape(36.dp))
                        .clickable {
                            runCatching {
                                ctx.startActivity(Intent(android.provider.AlarmClock.ACTION_SHOW_ALARMS)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            }
                        }
                        .padding(18.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(live.day.substringBefore(","), color = Color.White.copy(alpha = 0.7f), fontSize = 15.sp)
                    Column {
                        Text(parts.getOrElse(0) { "" }, color = Color.White, fontSize = 84.sp,
                            fontWeight = FontWeight.ExtraLight, lineHeight = 78.sp)
                        Text(parts.getOrElse(1) { "" }, color = Color.White, fontSize = 84.sp,
                            fontWeight = FontWeight.ExtraLight, lineHeight = 78.sp)
                    }
                    Text(live.day.substringAfter(", ", ""), color = Color.White.copy(alpha = 0.7f), fontSize = 15.sp)
                }
                Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    NowCard(model, live, Modifier.fillMaxWidth().weight(1f), RoundedCornerShape(36.dp))
                    Box(
                        Modifier.fillMaxWidth().weight(1f).glass2(RoundedCornerShape(50))
                            .clickable {
                                runCatching {
                                    ctx.startActivity(Intent(Intent.ACTION_POWER_USAGE_SUMMARY)
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("${live.battery}%", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold)
                            Text(if (live.charging) "Charging" else "Battery", color = Color.White.copy(alpha = 0.65f), fontSize = 13.sp)
                        }
                    }
                }
            }
            Spacer(Modifier.height(26.dp))
            // two rows of favorites (not the ones already in the dock)
            val dockKeys = model.dock.toSet()
            val favs = favorites(model, 16).filter { it.key !in dockKeys }.take(8)
            val icon = (maxWidth / 4 - 22.dp).coerceIn(48.dp, 68.dp)
            favs.chunked(4).forEach { row ->
                Row(Modifier.fillMaxWidth().padding(bottom = 20.dp), horizontalArrangement = Arrangement.SpaceAround) {
                    row.forEach { e -> AppDot(e, icon, RoundedCornerShape(icon * 0.34f), handler) }
                    repeat(4 - row.size) { Spacer(Modifier.size(icon)) }
                }
            }
        }
    }
}
