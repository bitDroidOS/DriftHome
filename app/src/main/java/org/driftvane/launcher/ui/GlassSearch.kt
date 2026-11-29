package org.driftvane.launcher.ui

import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.provider.AlarmClock
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.driftvane.launcher.LauncherModel

/** A Settings page you can jump to from search. */
private data class SettingHit(val title: String, val sub: String, val words: List<String>, val action: String)

private val SETTINGS = listOf(
    SettingHit("Wi-Fi", "Networks, Wi-Fi on/off", listOf("wifi", "wi-fi", "wireless", "internet", "network"), Settings.Panel.ACTION_INTERNET_CONNECTIVITY),
    SettingHit("Bluetooth", "Pair and connect devices", listOf("bluetooth", "headphones", "buds", "pair", "speaker"), Settings.ACTION_BLUETOOTH_SETTINGS),
    SettingHit("Mobile network", "SIM, data, roaming", listOf("mobile", "data", "sim", "carrier", "5g", "lte", "roaming"), Settings.ACTION_NETWORK_OPERATOR_SETTINGS),
    SettingHit("Hotspot & tethering", "Share your connection", listOf("hotspot", "tether", "share internet"), "android.settings.TETHER_SETTINGS"),
    SettingHit("Airplane mode", "Turn off all radios", listOf("airplane", "flight"), Settings.ACTION_AIRPLANE_MODE_SETTINGS),
    SettingHit("Display", "Brightness, dark theme, refresh rate", listOf("display", "screen", "brightness", "dark", "refresh", "hz", "font size"), Settings.ACTION_DISPLAY_SETTINGS),
    SettingHit("Wallpaper & style", "Wallpaper, colors, clock", listOf("wallpaper", "style", "color", "theme", "clock", "icon"), "android.intent.action.SET_WALLPAPER"),
    SettingHit("Sound & vibration", "Volume, ringtone, vibration", listOf("sound", "volume", "ringtone", "vibrat", "haptic", "silent"), Settings.ACTION_SOUND_SETTINGS),
    SettingHit("Notifications", "App notifications, history", listOf("notification", "alerts", "badges"), "android.settings.NOTIFICATION_SETTINGS"),
    SettingHit("Do Not Disturb & modes", "Bedtime, DND", listOf("dnd", "disturb", "bedtime", "mode", "focus", "quiet"), "android.settings.ZEN_MODE_SETTINGS"),
    SettingHit("Battery", "Usage, saver", listOf("battery", "power", "saver", "charging"), Intent.ACTION_POWER_USAGE_SUMMARY),
    SettingHit("Storage", "Free up space", listOf("storage", "space", "memory", "files"), Settings.ACTION_INTERNAL_STORAGE_SETTINGS),
    SettingHit("Apps", "All apps, defaults, permissions", listOf("apps", "application", "default", "uninstall", "permission"), Settings.ACTION_APPLICATION_SETTINGS),
    SettingHit("Location", "Location on/off, app access", listOf("location", "gps"), Settings.ACTION_LOCATION_SOURCE_SETTINGS),
    SettingHit("Security & privacy", "Screen lock, fingerprint", listOf("security", "privacy", "lock", "fingerprint", "pin", "password", "face"), Settings.ACTION_SECURITY_SETTINGS),
    SettingHit("Accounts", "Google, backup", listOf("account", "google", "backup", "sync"), Settings.ACTION_SYNC_SETTINGS),
    SettingHit("Accessibility", "Display, interaction, audio", listOf("accessibility", "talkback", "magnif", "caption"), Settings.ACTION_ACCESSIBILITY_SETTINGS),
    SettingHit("Date & time", "Time zone, 24-hour", listOf("date", "time", "timezone", "24"), Settings.ACTION_DATE_SETTINGS),
    SettingHit("Languages & keyboard", "Language, keyboard, input", listOf("language", "keyboard", "input", "typing"), Settings.ACTION_LOCALE_SETTINGS),
    SettingHit("System update", "bitDroid updates", listOf("update", "ota", "bitdroid", "version"), "android.settings.SYSTEM_UPDATE_SETTINGS"),
    SettingHit("About phone", "Model, build number", listOf("about", "build", "model", "android version", "imei"), Settings.ACTION_DEVICE_INFO_SETTINGS),
    SettingHit("Developer options", "USB debugging, animations", listOf("developer", "usb debugging", "adb", "animation"), Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS),
    SettingHit("NFC & payments", "Tap to pay", listOf("nfc", "pay", "contactless"), Settings.ACTION_NFC_SETTINGS),
    SettingHit("Night Light", "Warmer screen at night", listOf("night light", "blue light", "warm"), Settings.ACTION_NIGHT_DISPLAY_SETTINGS),
)

private fun openSetting(ctx: Context, action: String) {
    runCatching { ctx.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        .onFailure { runCatching { ctx.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
}

/** Flashlight on/off right from search (no permission needed for the torch). */
private object Torch {
    var on = false
    fun toggle(ctx: Context): Boolean {
        val cm = ctx.getSystemService(CameraManager::class.java) ?: return on
        val id = runCatching {
            cm.cameraIdList.firstOrNull { cm.getCameraCharacteristics(it).get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
        }.getOrNull() ?: return on
        runCatching { cm.setTorchMode(id, !on); on = !on }
        return on
    }
}

/**
 * bitDroid 2 universal search (swipe down on home): one glass list with your apps, Settings
 * pages (Wi-Fi opens its quick panel), quick actions (flashlight, timer, calculator), and the web
 * and Play Store. Enter opens the first result.
 */
@Composable
fun GlassSearch(model: LauncherModel, onLaunch: (String, Rect) -> Unit, onClose: () -> Unit) {
    val ctx = LocalContext.current
    var q by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val ql = q.trim().lowercase()
    val apps = remember(ql, model.apps.size, model.hiddenApps.size, model.iconTheme) {
        if (ql.isEmpty()) model.suggestions(8).ifEmpty { model.visibleApps().sortedBy { it.label.lowercase() }.take(8) }
        else model.visibleApps().filter { it.label.lowercase().contains(ql) }
            .sortedBy { if (it.label.lowercase().startsWith(ql)) 0 else 1 }.take(8)
    }
    val settings = remember(ql) {
        if (ql.length < 2) emptyList()
        else SETTINGS.filter { s -> s.title.lowercase().contains(ql) || s.words.any { it.contains(ql) || ql.contains(it) } }.take(4)
    }
    var torch by remember { mutableStateOf(Torch.on) }
    val actions = remember(ql) {
        buildList {
            if (ql.isEmpty() || "flashlight torch light".contains(ql) || ql.contains("flash")) add("torch")
            val mins = Regex("(\\d+)\\s*(m|min|minute)").find(ql)?.groupValues?.get(1)?.toIntOrNull()
            if (mins != null || ql.startsWith("timer") || ql.startsWith("set timer")) add("timer:" + (mins ?: 5))
            if (ql.startsWith("alarm")) add("alarm")
            if (ql.isNotEmpty() && Regex("^[0-9+\\-*/(). ]+$").matches(ql) && ql.any { it in "+-*/" }) add("calc")
        }
    }
    fun web() {
        if (q.isBlank()) return
        runCatching { ctx.startActivity(Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, q).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        onClose()
    }

    Box(
        Modifier.fillMaxSize().background(Color(0xE60B0A12))
            .clickable(remember { MutableInteractionSource() }, indication = null) { onClose() },
    ) {
        Column(Modifier.fillMaxSize().statusBarsPadding().imePadding().padding(horizontal = 16.dp)) {
            Spacer(Modifier.height(12.dp))
            Row(
                Modifier.fillMaxWidth().height(56.dp).glass2(RoundedCornerShape(50))
                    .clickable(remember { MutableInteractionSource() }, indication = null) {}
                    .padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("⌕", color = Color.White, fontSize = 20.sp)
                Spacer(Modifier.width(12.dp))
                Box(Modifier.weight(1f)) {
                    if (q.isEmpty()) Text("Search apps, settings, the web", color = Color.White.copy(alpha = 0.5f), fontSize = 16.sp)
                    BasicTextField(
                        q, { q = it }, singleLine = true,
                        textStyle = TextStyle(color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.W600),
                        cursorBrush = SolidColor(Color.White),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = {
                            val a = apps.firstOrNull()
                            when {
                                q.isNotBlank() && a != null -> { onLaunch(a.key, Rect.Zero); onClose() }
                                settings.isNotEmpty() -> { openSetting(ctx, settings.first().action); onClose() }
                                else -> web()
                            }
                        }),
                        modifier = Modifier.fillMaxWidth().focusRequester(focus),
                    )
                }
                if (q.isNotEmpty()) Text("✕", color = Color.White, fontSize = 16.sp, modifier = Modifier.clickable { q = "" }.padding(6.dp))
            }
            LazyColumn(
                Modifier.fillMaxWidth().padding(top = 14.dp),
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (apps.isNotEmpty()) item(key = "apps") {
                    Section(if (q.isBlank()) "SUGGESTED" else "APPS") {
                        apps.chunked(4).forEach { row ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                                row.forEach { app ->
                                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                                        TapIcon(app, 54f, true) { r -> onLaunch(app.key, r); onClose() }
                                    }
                                }
                                repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                }
                if (settings.isNotEmpty()) item(key = "settings") {
                    Section("SETTINGS") {
                        settings.forEach { s ->
                            Row(
                                Modifier.fillMaxWidth().clip18().clickable { openSetting(ctx, s.action); onClose() }.padding(vertical = 10.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(s.title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.W700)
                                    Text(s.sub, color = Color.White.copy(alpha = 0.6f), fontSize = 13.sp)
                                }
                                Text("›", color = Color.White.copy(alpha = 0.6f), fontSize = 20.sp)
                            }
                        }
                    }
                }
                if (actions.isNotEmpty()) item(key = "actions") {
                    Section("ACTIONS") {
                        actions.forEach { a ->
                            val (label, run) = when {
                                a == "torch" -> (if (torch) "🔦  Turn flashlight off" else "🔦  Turn flashlight on") to { torch = Torch.toggle(ctx) }
                                a.startsWith("timer:") -> {
                                    val m = a.removePrefix("timer:").toInt()
                                    "⏱  Set a $m-minute timer" to {
                                        runCatching {
                                            ctx.startActivity(Intent(AlarmClock.ACTION_SET_TIMER).putExtra(AlarmClock.EXTRA_LENGTH, m * 60)
                                                .putExtra(AlarmClock.EXTRA_SKIP_UI, false).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                        }; onClose()
                                    }
                                }
                                a == "alarm" -> "⏰  New alarm" to {
                                    runCatching { ctx.startActivity(Intent(AlarmClock.ACTION_SET_ALARM).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }; onClose()
                                }
                                else -> ("=  " + (calc(ql)?.let { fmt(it) } ?: "?")) to {}
                            }
                            Text(label, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.W700,
                                modifier = Modifier.fillMaxWidth().clip18().clickable { run() }.padding(vertical = 10.dp, horizontal = 4.dp))
                        }
                    }
                }
                if (q.isNotBlank()) item(key = "web") {
                    Section("WEB") {
                        Text("🔎  Search the web for “$q”", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.W700,
                            modifier = Modifier.fillMaxWidth().clip18().clickable { web() }.padding(vertical = 10.dp, horizontal = 4.dp))
                        Text("▶  Find “$q” in the Play Store", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.W700,
                            modifier = Modifier.fillMaxWidth().clip18().clickable {
                                runCatching {
                                    ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://search?q=" + Uri.encode(q)))
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                }; onClose()
                            }.padding(vertical = 10.dp, horizontal = 4.dp))
                    }
                }
            }
        }
    }
}

private fun Modifier.clip18() = this.clip(RoundedCornerShape(18.dp))

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().glass2(RoundedCornerShape(28.dp))
            .clickable(remember { MutableInteractionSource() }, indication = null) {}
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Text(title, color = Color.White.copy(alpha = 0.55f), fontSize = 12.sp, fontWeight = FontWeight.Bold,
            letterSpacing = 1.sp, modifier = Modifier.padding(start = 4.dp, bottom = 6.dp))
        content()
    }
}

/** A tiny calculator for "12*4+3" typed into search. */
private fun calc(s: String): Double? = runCatching {
    var i = 0
    val t = s.replace(" ", "")
    fun peek() = if (i < t.length) t[i] else '\u0000'
    lateinit var expr: () -> Double
    fun num(): Double {
        if (peek() == '(') { i++; val v = expr(); if (peek() == ')') i++; return v }
        if (peek() == '-') { i++; return -num() }
        val st = i
        while (i < t.length && (t[i].isDigit() || t[i] == '.')) i++
        return t.substring(st, i).toDouble()
    }
    fun term(): Double {
        var v = num()
        while (peek() == '*' || peek() == '/') { val o = t[i++]; val r = num(); v = if (o == '*') v * r else v / r }
        return v
    }
    expr = {
        var v = term()
        while (peek() == '+' || peek() == '-') { val o = t[i++]; val r = term(); v = if (o == '+') v + r else v - r }
        v
    }
    val v = expr()
    if (i != t.length) null else v
}.getOrNull()

private fun fmt(d: Double): String = if (d == Math.floor(d) && kotlin.math.abs(d) < 1e15) d.toLong().toString() else "%.6g".format(d)
