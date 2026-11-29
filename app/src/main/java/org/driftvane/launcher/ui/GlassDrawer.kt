package org.driftvane.launcher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import org.driftvane.launcher.LauncherModel

/** bitDroid 2 frosted surface: dark glass with a hairline edge. */
internal fun Modifier.glass2(shape: Shape): Modifier = this
    .clip(shape)
    .background(Color(0xFF12101E).copy(alpha = 0.62f))
    .border(1.dp, Color.White.copy(alpha = 0.08f), shape)

/**
 * bitDroid 2 app drawer: a big glass search pill, category chips (All + your categories), a
 * Suggested row of the apps you open most, then everything A–Z with a letter scrubber on the
 * right edge (drag it to jump). Tap the handle (or pull down at the top) to close.
 */
@Composable
fun GlassDrawer(model: LauncherModel, handler: ItemHandler, onClose: () -> Unit, onSearch: () -> Unit) {
    val cats = remember(model.apps.size, model.apps.keys.hashCode(), model.hiddenApps.size, model.iconTheme) {
        model.categories().sortedByDescending { (_, a) -> a.sumOf { model.launches(it.key) } * 1000 + a.size }
    }
    var chip by rememberSaveable { mutableStateOf("All") }
    val all = remember(model.apps.size, model.hiddenApps.size, model.iconTheme, chip, cats) {
        (if (chip == "All") model.visibleApps() else cats.firstOrNull { it.first == chip }?.second ?: emptyList())
            .sortedBy { it.label.lowercase() }
    }
    val suggested = remember(model.apps.size, model.hiddenApps.size, model.iconTheme) {
        model.visibleApps().sortedByDescending { model.launches(it.key) }.take(4)
    }
    val rows = remember(all) { all.chunked(4) }
    val state = rememberLazyListState()
    val scope = rememberCoroutineScope()
    // header items before the A–Z rows: handle, search, chips, (suggested title + row), A–Z title
    val headerCount = if (chip == "All" && suggested.isNotEmpty()) 5 else 3
    val letters = remember(rows) {
        rows.mapIndexedNotNull { i, r ->
            val c = r.first().label.firstOrNull()?.uppercaseChar() ?: '#'
            (if (c.isLetter()) c else '#') to i
        }.distinctBy { it.first }
    }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            state = state,
            modifier = Modifier.fillMaxSize().padding(start = 16.dp, end = 26.dp),
            contentPadding = PaddingValues(bottom = 120.dp),
        ) {
            item(key = "grab") {
                Box(Modifier.fillMaxWidth().clickable { onClose() }.padding(vertical = 14.dp), contentAlignment = Alignment.Center) {
                    Box(Modifier.width(44.dp).height(5.dp).background(Color(0x66FFFFFF), RoundedCornerShape(50)))
                }
            }
            item(key = "search") {
                Box(
                    Modifier.fillMaxWidth().height(54.dp).glass2(RoundedCornerShape(50)).clickable { onSearch() }
                        .padding(horizontal = 20.dp),
                    contentAlignment = Alignment.CenterStart,
                ) { Text("⌕  Search apps, contacts, settings", color = Color.White.copy(alpha = 0.65f), fontSize = 16.sp) }
            }
            item(key = "chips") {
                LazyRow(
                    Modifier.fillMaxWidth().padding(vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(listOf("All") + cats.map { it.first }, key = { it }) { c ->
                        val on = c == chip
                        Box(
                            Modifier.clip(RoundedCornerShape(50))
                                .then(if (on) Modifier.background(Color.White) else Modifier.glass2(RoundedCornerShape(50)))
                                .clickable { chip = c; scope.launch { state.scrollToItem(0) } }
                                .padding(horizontal = 16.dp, vertical = 9.dp),
                        ) {
                            Text(c, color = if (on) Color.Black else Color.White, fontSize = 14.sp,
                                fontWeight = if (on) FontWeight.Bold else FontWeight.Medium)
                        }
                    }
                }
            }
            if (chip == "All" && suggested.isNotEmpty()) {
                item(key = "sugT") { SectionLabel("SUGGESTED") }
                item(key = "sug") {
                    Row(
                        Modifier.fillMaxWidth().glass2(RoundedCornerShape(30.dp)).padding(vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                    ) { suggested.forEach { LibIcon(it, 56f, false, handler, model) } }
                }
            }
            item(key = "azT") { SectionLabel(if (chip == "All") "ALL APPS" else chip.uppercase()) }
            items(rows, key = { "r" + it.first().key }) { row ->
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                    row.forEach { app -> Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { LibIcon(app, 58f, true, handler, model) } }
                    repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        // A–Z scrubber: tap or drag along it to jump to a letter
        if (letters.size > 3) {
            var colH by remember { mutableStateOf(1) }
            fun jump(y: Float) {
                val i = ((y / colH) * letters.size).toInt().coerceIn(0, letters.size - 1)
                scope.launch { state.scrollToItem(headerCount + letters[i].second) }
            }
            Column(
                Modifier.align(Alignment.CenterEnd).padding(end = 4.dp).width(20.dp).fillMaxHeight(0.6f)
                    .glass2(RoundedCornerShape(50))
                    .onSizeChanged { colH = it.height.coerceAtLeast(1) }
                    .pointerInput(letters) { detectTapGestures { jump(it.y) } }
                    .pointerInput(letters) { detectVerticalDragGestures { ch, _ -> ch.consume(); jump(ch.position.y) } },
                verticalArrangement = Arrangement.SpaceEvenly,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                letters.forEach { (c, _) -> Text(c.toString(), color = Color.White.copy(alpha = 0.7f), fontSize = 10.sp, fontWeight = FontWeight.Bold) }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(text, color = Color.White.copy(alpha = 0.55f), fontSize = 12.sp, fontWeight = FontWeight.Bold,
        letterSpacing = 1.sp, modifier = Modifier.padding(start = 4.dp, top = 8.dp, bottom = 10.dp))
}
