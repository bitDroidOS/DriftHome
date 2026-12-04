package org.driftvane.launcher.ui

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import android.util.Xml
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.delay
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.driftvane.launcher.LauncherModel
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/*
 * bitDroid News: the feed one swipe to the right of the first home page (like Discover). It
 * reads RSS / Atom feeds straight from the sites you pick: tech, Android and ROM news, gaming,
 * science, bitDroid's own releases, or any site you paste in. Nothing goes through a server.
 */

data class NewsSource(val name: String, val url: String, val on: Boolean = true)
data class NewsItem(val title: String, val link: String, val source: String, val time: Long, val image: String?, val summary: String)

object NewsStore {
    private const val PREFS = "bitdroid_news"
    private const val KEY = "sources"

    val defaults = listOf(
        NewsSource("Android Authority", "https://www.androidauthority.com/feed/"),
        NewsSource("XDA", "https://www.xda-developers.com/feed/"),
        NewsSource("9to5Google", "https://9to5google.com/feed/"),
        NewsSource("The Verge", "https://www.theverge.com/rss/index.xml"),
        NewsSource("bitDroid updates", "https://github.com/bitDroidOS/OTA/releases.atom"),
    )

    /** Topics you can add with one tap. */
    val packs: List<Pair<String, List<NewsSource>>> = listOf(
        "Tech" to listOf(
            NewsSource("The Verge", "https://www.theverge.com/rss/index.xml"),
            NewsSource("Ars Technica", "https://feeds.arstechnica.com/arstechnica/index"),
            NewsSource("Engadget", "https://www.engadget.com/rss.xml"),
        ),
        "Android & ROMs" to listOf(
            NewsSource("XDA", "https://www.xda-developers.com/feed/"),
            NewsSource("Android Authority", "https://www.androidauthority.com/feed/"),
            NewsSource("Android Police", "https://www.androidpolice.com/feed/"),
            NewsSource("LineageOS", "https://lineageos.org/feed.xml"),
        ),
        "Pixel" to listOf(NewsSource("9to5Google", "https://9to5google.com/feed/")),
        "AI" to listOf(NewsSource("The Verge AI", "https://www.theverge.com/rss/ai-artificial-intelligence/index.xml")),
        "Gaming" to listOf(
            NewsSource("Polygon", "https://www.polygon.com/rss/index.xml"),
            NewsSource("Eurogamer", "https://www.eurogamer.net/feed"),
        ),
        "Science" to listOf(
            NewsSource("ScienceDaily", "https://www.sciencedaily.com/rss/top/science.xml"),
            NewsSource("NASA", "https://www.nasa.gov/feed/"),
        ),
        "bitDroid" to listOf(NewsSource("bitDroid updates", "https://github.com/bitDroidOS/OTA/releases.atom")),
    )

    // what was fetched last, so opening the feed again is instant
    var cache: List<NewsItem> = emptyList()
    var cacheTime = 0L

    fun load(ctx: Context): List<NewsSource> {
        val raw = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null) ?: return defaults
        return runCatching {
            val a = JSONArray(raw)
            (0 until a.length()).map { i ->
                val o = a.getJSONObject(i)
                NewsSource(o.getString("name"), o.getString("url"), o.optBoolean("on", true))
            }
        }.getOrDefault(defaults)
    }

    fun save(ctx: Context, list: List<NewsSource>) {
        val a = JSONArray()
        list.forEach { a.put(JSONObject().put("name", it.name).put("url", it.url).put("on", it.on)) }
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, a.toString()).apply()
        cacheTime = 0L
    }

    suspend fun fetchAll(list: List<NewsSource>): List<NewsItem> = withContext(Dispatchers.IO) {
        coroutineScope {
            list.filter { it.on }.map { s -> async { runCatching { fetch(s.url, s.name) }.getOrDefault(emptyList()) } }
                .awaitAll().flatten()
                .distinctBy { it.link }
                .sortedByDescending { it.time }
                .take(120)
        }
    }

    /** A site you typed: the address itself if it's a feed, else the usual feed addresses on it. */
    suspend fun discover(input: String): Pair<String, String>? = withContext(Dispatchers.IO) {
        var u = input.trim()
        if (u.isEmpty()) return@withContext null
        if (!u.startsWith("http")) u = "https://$u"
        val base = u.trimEnd('/')
        for (c in listOf(u, "$base/feed", "$base/rss", "$base/feed.xml", "$base/rss.xml", "$base/atom.xml", "$base/index.xml")) {
            val items = runCatching { fetch(c, "") }.getOrDefault(emptyList())
            if (items.isNotEmpty()) {
                val host = runCatching { Uri.parse(c).host ?: c }.getOrDefault(c).removePrefix("www.")
                return@withContext c to host
            }
        }
        null
    }

    private fun fetch(url: String, source: String): List<NewsItem> {
        val con = java.net.URL(url).openConnection() as java.net.HttpURLConnection
        con.connectTimeout = 9000; con.readTimeout = 12000
        con.instanceFollowRedirects = true
        con.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 17) bitDroid News")
        con.setRequestProperty("Accept", "application/rss+xml, application/atom+xml, application/xml, text/xml, */*")
        return try {
            con.inputStream.use { parse(it, source) }
        } finally { con.disconnect() }
    }

    private val imgRx = Regex("<img[^>]+src=[\"']([^\"']+)[\"']", RegexOption.IGNORE_CASE)

    private fun parse(input: java.io.InputStream, source: String): List<NewsItem> {
        val p = Xml.newPullParser()
        p.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        p.setInput(input, null)
        val out = ArrayList<NewsItem>()
        var feedTitle = ""
        var inItem = false
        var title = ""; var link = ""; var time = 0L; var image: String? = null; var body = ""
        var ev = p.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            if (ev == XmlPullParser.START_TAG) {
                val n = p.name.lowercase()
                when {
                    n == "item" || n == "entry" -> {
                        inItem = true; title = ""; link = ""; time = 0L; image = null; body = ""
                    }
                    !inItem && n == "title" && feedTitle.isEmpty() -> feedTitle = readText(p)
                    !inItem -> {}
                    n == "title" -> title = readText(p)
                    n == "link" -> {
                        val href = p.getAttributeValue(null, "href")
                        val rel = p.getAttributeValue(null, "rel")
                        if (href != null) { if (rel == null || rel == "alternate" || link.isEmpty()) link = href; readText(p) }
                        else { val t = readText(p).trim(); if (t.isNotEmpty()) link = t }
                    }
                    n == "guid" && link.isEmpty() -> { val t = readText(p).trim(); if (t.startsWith("http")) link = t }
                    n == "pubdate" || n == "published" || n == "updated" || n == "dc:date" -> {
                        val t = parseDate(readText(p)); if (t > 0 && (time == 0L || n != "updated")) time = t
                    }
                    n == "media:content" || n == "media:thumbnail" || n == "enclosure" -> {
                        val u = p.getAttributeValue(null, "url")
                        val type = p.getAttributeValue(null, "type") ?: ""
                        val medium = p.getAttributeValue(null, "medium") ?: ""
                        if (u != null && image == null && (type.startsWith("image") || medium == "image" || n == "media:thumbnail" ||
                                Regex("\\.(jpe?g|png|webp|gif)(\\?|$)", RegexOption.IGNORE_CASE).containsMatchIn(u))) image = u
                    }
                    n == "itunes:image" -> if (image == null) image = p.getAttributeValue(null, "href")
                    n == "description" || n == "summary" || n == "content" || n == "content:encoded" -> {
                        val t = readText(p)
                        if (t.length > body.length) body = t
                    }
                }
            } else if (ev == XmlPullParser.END_TAG) {
                val n = p.name.lowercase()
                if ((n == "item" || n == "entry") && inItem) {
                    inItem = false
                    if (title.isNotBlank() && link.isNotBlank()) {
                        val img = image ?: imgRx.find(body)?.groupValues?.get(1)
                        val text = android.text.Html.fromHtml(body, android.text.Html.FROM_HTML_MODE_LEGACY).toString()
                            .replace('￼', ' ').replace(Regex("\\s+"), " ").trim()
                        out.add(NewsItem(
                            android.text.Html.fromHtml(title, android.text.Html.FROM_HTML_MODE_LEGACY).toString().trim(),
                            link.trim(), source.ifEmpty { feedTitle }, time, img?.replace("&amp;", "&"),
                            if (text.length > 180) text.take(178).trimEnd() + "…" else text,
                        ))
                    }
                }
            }
            ev = p.next()
        }
        return out
    }

    /** The text inside the current tag, nested tags included (Atom xhtml content), ending on its END_TAG. */
    private fun readText(p: XmlPullParser): String {
        val sb = StringBuilder()
        var depth = 1
        while (depth > 0) {
            when (p.next()) {
                XmlPullParser.TEXT, XmlPullParser.CDSECT -> sb.append(p.text)
                XmlPullParser.START_TAG -> depth++
                XmlPullParser.END_TAG -> depth--
                XmlPullParser.END_DOCUMENT -> return sb.toString()
            }
        }
        return sb.toString()
    }

    private fun parseDate(s: String): Long {
        val t = s.trim()
        if (t.isEmpty()) return 0L
        runCatching { return java.time.OffsetDateTime.parse(t).toInstant().toEpochMilli() }
        runCatching { return java.time.Instant.parse(t).toEpochMilli() }
        runCatching { return java.time.ZonedDateTime.parse(t, java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli() }
        for (f in listOf("EEE, dd MMM yyyy HH:mm:ss zzz", "EEE, dd MMM yyyy HH:mm:ss Z", "EEE, d MMM yyyy HH:mm:ss Z",
                "dd MMM yyyy HH:mm:ss Z", "EEE, dd MMM yyyy HH:mm zzz", "yyyy-MM-dd'T'HH:mm:ssXXX", "yyyy-MM-dd")) {
            val d = runCatching { SimpleDateFormat(f, Locale.US).parse(t) }.getOrNull()
            if (d != null) return d.time
        }
        return 0L
    }
}

// ------------------------------------------------------------------------------------- images

private val newsImages = LruCache<String, ImageBitmap>(80)

@Composable
private fun NetImage(url: String?, modifier: Modifier) {
    val bmp by produceState<ImageBitmap?>(url?.let { newsImages.get(it) }, url) {
        if (url == null || value != null) return@produceState
        value = withContext(Dispatchers.IO) {
            runCatching {
                val con = java.net.URL(url).openConnection() as java.net.HttpURLConnection
                con.connectTimeout = 8000; con.readTimeout = 10000; con.instanceFollowRedirects = true
                con.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 17) bitDroid News")
                val bytes = con.inputStream.use { it.readBytes() }
                con.disconnect()
                val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
                var s = 1
                while (o.outWidth / (s * 2) >= 720) s *= 2
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = s })
                    ?.asImageBitmap()?.also { newsImages.put(url, it) }
            }.getOrNull()
        }
    }
    val b = bmp
    if (b != null) Image(b, null, modifier, contentScale = ContentScale.Crop)
    else Box(modifier.background(Brush.linearGradient(listOf(Color(0xFF2B2640), Color(0xFF17151F)))))
}

private fun ago(t: Long): String {
    if (t <= 0L) return ""
    val m = (System.currentTimeMillis() - t) / 60000
    return when {
        m < 1 -> "now"
        m < 60 -> "${m}m"
        m < 24 * 60 -> "${m / 60}h"
        m < 7 * 24 * 60 -> "${m / (24 * 60)}d"
        else -> SimpleDateFormat("MMM d", Locale.getDefault()).format(Date(t))
    }
}

// ----------------------------------------------------------------------------------------- UI

/*
 * The News page in bitDroid Bloom: everything in your wallpaper's Material You tones, stories as
 * big solid tonal tiles that pop in one after another and squish when pressed, a slowly turning
 * cookie with today's date. Swipe left (it follows your finger) or tap Home to go back.
 */

@Composable
fun NewsFeed(model: LauncherModel, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val tones = bloomTones()
    val base = remember { Color(runCatching { ctx.getColor(android.R.color.system_neutral1_900) }.getOrDefault(0xFF141218.toInt())) }
    val sources = remember { mutableStateListOf<NewsSource>().apply { addAll(NewsStore.load(ctx)) } }
    var items by remember { mutableStateOf(NewsStore.cache) }
    var loading by remember { mutableStateOf(false) }
    var filter by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf(false) }

    fun refresh(force: Boolean) {
        if (loading) return
        if (!force && items.isNotEmpty() && System.currentTimeMillis() - NewsStore.cacheTime < 15 * 60_000L) return
        loading = true
        scope.launch {
            val got = NewsStore.fetchAll(sources.toList())
            if (got.isNotEmpty() || force) { items = got; NewsStore.cache = got; NewsStore.cacheTime = System.currentTimeMillis() }
            loading = false
        }
    }
    LaunchedEffect(Unit) { refresh(false) }

    val open: (String) -> Unit = { link ->
        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
    val shown = remember(items, filter) { if (filter == null) items else items.filter { it.source == filter } }

    // swipe back home: the page follows your finger; a short drag (56dp) or a quick flick closes it
    val swipe = remember { Animatable(0f) }
    val closeAt = with(density) { 56.dp.toPx() }
    val flickAt = with(density) { 700.dp.toPx() }
    val drag = rememberDraggableState { d ->
        val next = swipe.value + if (d > 0f && swipe.value >= 0f) d * 0.12f else d
        scope.launch { swipe.snapTo(next.coerceAtMost(with(density) { 24.dp.toPx() })) }
    }
    val spin by rememberInfiniteTransition(label = "newsCookie")
        .animateFloat(0f, 360f, infiniteRepeatable(tween(24000, easing = LinearEasing)), label = "spin")

    Box(
        Modifier.fillMaxSize()
            .graphicsLayer { translationX = swipe.value }
            .background(Brush.verticalGradient(0f to tones.p.copy(alpha = 0.55f).compositeOver(base), 0.45f to base))
            .draggable(
                drag, Orientation.Horizontal,
                onDragStopped = { v ->
                    if (swipe.value < -closeAt || v < -flickAt) onClose()
                    else swipe.animateTo(0f, spring(dampingRatio = 0.75f, stiffness = 500f))
                },
            )
    ) {
        LazyColumn(
            Modifier.fillMaxSize().statusBarsPadding(),
            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 120.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "top") {
                Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    BloomPill("‹  Home", tones.s, tones.onS) { onClose() }
                    Spacer(Modifier.weight(1f))
                    BloomPill(if (loading) "Loading…" else "Refresh", tones.s, tones.onS) { refresh(true) }
                    Spacer(Modifier.width(8.dp))
                    BloomPill("Sources", tones.accent, tones.p) { editing = true }
                }
            }
            item(key = "head") {
                Box(Modifier.fillMaxWidth().height(150.dp)) {
                    Column(Modifier.align(Alignment.CenterStart)) {
                        Text("News", color = tones.onP, fontSize = 56.sp, fontWeight = FontWeight.W800, lineHeight = 58.sp)
                        Text(SimpleDateFormat("EEEE, MMMM d", Locale.getDefault()).format(Date()),
                            color = tones.onP.copy(alpha = 0.75f), fontSize = 16.sp, fontWeight = FontWeight.W600)
                    }
                    Box(Modifier.align(Alignment.CenterEnd).size(112.dp), contentAlignment = Alignment.Center) {
                        Box(Modifier.fillMaxSize().graphicsLayer { rotationZ = spin }.clip(CookieShape()).background(tones.accent))
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(SimpleDateFormat("d", Locale.getDefault()).format(Date()), color = tones.p,
                                fontSize = 38.sp, fontWeight = FontWeight.W800, lineHeight = 38.sp)
                            Text(SimpleDateFormat("MMM", Locale.getDefault()).format(Date()).uppercase(), color = tones.p,
                                fontSize = 12.sp, fontWeight = FontWeight.W700, letterSpacing = 2.sp)
                        }
                    }
                }
            }
            item(key = "chips") {
                val names = sources.filter { it.on }.map { it.name }.distinct()
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item { Chip("For you", filter == null, tones) { filter = null } }
                    items(names) { n -> Chip(n, filter == n, tones) { filter = if (filter == n) null else n } }
                }
            }
            if (shown.isEmpty()) {
                item(key = "empty") {
                    Column(
                        Modifier.fillMaxWidth().padding(top = 30.dp).clip(RoundedCornerShape(30.dp)).background(tones.s).padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(if (loading) "Getting your news…" else "Nothing here yet",
                            color = tones.onS, fontSize = 20.sp, fontWeight = FontWeight.W800)
                        Spacer(Modifier.height(6.dp))
                        Text(if (loading) "" else "Check your connection, or add sources you like.",
                            color = tones.onS.copy(alpha = 0.75f), fontSize = 14.sp)
                        if (!loading) { Spacer(Modifier.height(16.dp)); BloomPill("Add sources", tones.accent, tones.p) { editing = true } }
                    }
                }
            }
            itemsIndexed(shown, key = { _, it -> it.link }) { i, it ->
                PopIn(i) {
                    if (i == 0 && it.image != null) HeroCard(it, tones) { open(it.link) }
                    else RowCard(it, i, tones) { open(it.link) }
                }
            }
        }
        AnimatedVisibility(
            editing, enter = fadeIn() + slideInVertically { it / 3 }, exit = fadeOut() + slideOutVertically { it / 3 },
        ) {
            SourcesSheet(sources, tones, base, onDone = {
                NewsStore.save(ctx, sources.toList())
                editing = false
                filter = null
                refresh(true)
            })
        }
    }
}

/** Bloom tiles pop in one after another, like the home screen's. */
@Composable
private fun PopIn(index: Int, content: @Composable () -> Unit) {
    val e = remember { Animatable(0f) }
    LaunchedEffect(Unit) { delay(45L * index.coerceAtMost(8)); e.animateTo(1f, spring(0.6f, 380f)) }
    Box(Modifier.graphicsLayer {
        val v = e.value
        scaleX = 0.9f + 0.1f * v; scaleY = 0.9f + 0.1f * v; alpha = v.coerceIn(0f, 1f)
    }) { content() }
}

/** Squish when pressed, like Bloom tiles. */
@Composable
private fun Modifier.squish(onClick: () -> Unit): Modifier {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val sq by animateFloatAsState(if (pressed) 0.96f else 1f, spring(0.45f, 600f), label = "sq")
    return this.graphicsLayer { scaleX = sq; scaleY = sq }.clickable(src, indication = null, onClick = onClick)
}

@Composable
private fun HeroCard(it: NewsItem, tones: BloomTones, onClick: () -> Unit) {
    Box(Modifier.fillMaxWidth().aspectRatio(1.1f).squish(onClick).clip(RoundedCornerShape(34.dp)).background(tones.p)) {
        NetImage(it.image, Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.3f to Color.Transparent, 1f to tones.p.copy(alpha = 0.96f))))
        Column(Modifier.align(Alignment.BottomStart).padding(20.dp)) {
            Text(it.source, color = tones.p, fontSize = 12.5.sp, fontWeight = FontWeight.W800, maxLines = 1,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(tones.accent).padding(horizontal = 12.dp, vertical = 5.dp))
            Spacer(Modifier.height(10.dp))
            Text(it.title, color = tones.onP, fontSize = 23.sp, fontWeight = FontWeight.W800, lineHeight = 28.sp,
                maxLines = 3, overflow = TextOverflow.Ellipsis)
            Text(ago(it.time), color = tones.onP.copy(alpha = 0.7f), fontSize = 13.sp, fontWeight = FontWeight.W600,
                modifier = Modifier.padding(top = 6.dp))
        }
    }
}

/** A solid tonal tile; the colors take turns (primary, secondary, tertiary) like Bloom's home. */
@Composable
private fun RowCard(it: NewsItem, index: Int, tones: BloomTones, onClick: () -> Unit) {
    val (bg, fg) = when (index % 3) { 0 -> tones.s to tones.onS; 1 -> tones.t to tones.onT; else -> tones.p to tones.onP }
    Row(
        Modifier.fillMaxWidth().squish(onClick).clip(RoundedCornerShape(28.dp)).background(bg).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("${it.source}  ·  ${ago(it.time)}", color = fg.copy(alpha = 0.75f), fontSize = 12.sp,
                fontWeight = FontWeight.W700, maxLines = 1)
            Spacer(Modifier.height(5.dp))
            Text(it.title, color = fg, fontSize = 17.sp, fontWeight = FontWeight.W800, lineHeight = 21.sp,
                maxLines = 3, overflow = TextOverflow.Ellipsis)
            if (it.summary.isNotEmpty() && it.image == null) {
                Spacer(Modifier.height(4.dp))
                Text(it.summary, color = fg.copy(alpha = 0.75f), fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        if (it.image != null) {
            Spacer(Modifier.width(12.dp))
            NetImage(it.image, Modifier.size(92.dp).clip(RoundedCornerShape(24.dp)))
        }
    }
}

@Composable
private fun BloomPill(text: String, bg: Color, fg: Color, onClick: () -> Unit) {
    Box(Modifier.squish(onClick).clip(RoundedCornerShape(50)).background(bg).padding(horizontal = 16.dp, vertical = 10.dp)) {
        Text(text, color = fg, fontSize = 14.sp, fontWeight = FontWeight.W800)
    }
}

@Composable
private fun Chip(text: String, on: Boolean, tones: BloomTones, onClick: () -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(50))
            .background(if (on) tones.accent else tones.s)
            .clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 9.dp)
    ) { Text(text, color = if (on) tones.p else tones.onS, fontSize = 13.5.sp, fontWeight = FontWeight.W700, maxLines = 1) }
}

/** Pick what the feed shows: switch sources on and off, add topics, or paste any site. */
@Composable
private fun SourcesSheet(sources: MutableList<NewsSource>, tones: BloomTones, base: Color, onDone: () -> Unit) {
    val scope = rememberCoroutineScope()
    var input by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    Box(
        Modifier.fillMaxSize().background(Color(0x99000000))
            .clickable(remember { MutableInteractionSource() }, indication = null) { }
    ) {
        LazyColumn(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()
                .padding(top = 40.dp).clip(RoundedCornerShape(topStart = 34.dp, topEnd = 34.dp)).background(base),
            contentPadding = PaddingValues(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Your sources", color = tones.onP, fontSize = 28.sp, fontWeight = FontWeight.W800, modifier = Modifier.weight(1f))
                    BloomPill("Done", tones.accent, tones.p) { onDone() }
                }
            }
            items(sources.toList(), key = { "s" + it.url }) { s ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(tones.s).padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(s.name, color = tones.onS, fontSize = 15.sp, fontWeight = FontWeight.W800, maxLines = 1)
                        Text(s.url.removePrefix("https://").removePrefix("www."), color = tones.onS.copy(alpha = 0.7f),
                            fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    // on / off switch
                    Box(
                        Modifier.width(52.dp).height(30.dp).clip(RoundedCornerShape(50))
                            .background(if (s.on) tones.accent else tones.onS.copy(alpha = 0.25f))
                            .clickable { val i = sources.indexOf(s); if (i >= 0) sources[i] = s.copy(on = !s.on) }
                            .padding(4.dp),
                        contentAlignment = if (s.on) Alignment.CenterEnd else Alignment.CenterStart,
                    ) { Box(Modifier.size(22.dp).clip(CircleShape).background(if (s.on) tones.p else tones.onS)) }
                    Spacer(Modifier.width(10.dp))
                    Text("✕", color = tones.onS.copy(alpha = 0.7f), fontSize = 18.sp,
                        modifier = Modifier.clip(CircleShape).clickable { sources.remove(s) }.padding(6.dp))
                }
            }
            item {
                Spacer(Modifier.height(8.dp))
                Text("Add topics", color = tones.onP, fontSize = 18.sp, fontWeight = FontWeight.W800)
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(NewsStore.packs) { (name, list) ->
                        val have = list.all { p -> sources.any { it.url == p.url } }
                        Chip(if (have) "✓ $name" else "+ $name", have, tones) {
                            if (!have) list.forEach { p -> if (sources.none { it.url == p.url }) sources.add(p) }
                        }
                    }
                }
            }
            item {
                Spacer(Modifier.height(8.dp))
                Text("Add any site", color = tones.onP, fontSize = 18.sp, fontWeight = FontWeight.W800)
                Text("Paste a website or its RSS feed address", color = tones.onP.copy(alpha = 0.7f), fontSize = 13.sp)
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.weight(1f).clip(RoundedCornerShape(50)).background(tones.s).padding(horizontal = 18.dp, vertical = 14.dp)
                    ) {
                        if (input.isEmpty()) Text("e.g. androidcentral.com", color = tones.onS.copy(alpha = 0.6f), fontSize = 15.sp)
                        BasicTextField(input, { input = it }, singleLine = true,
                            textStyle = TextStyle(color = tones.onS, fontSize = 15.sp),
                            cursorBrush = SolidColor(tones.accent), modifier = Modifier.fillMaxWidth())
                    }
                    Spacer(Modifier.width(8.dp))
                    BloomPill(if (busy) "…" else "Add", tones.accent, tones.p) {
                        if (busy || input.isBlank()) return@BloomPill
                        busy = true; status = "Looking for a feed…"
                        scope.launch {
                            val found = NewsStore.discover(input)
                            busy = false
                            if (found == null) status = "Couldn't find news on that site. Try its RSS feed address."
                            else if (sources.any { it.url == found.first }) status = "Already in your sources."
                            else { sources.add(NewsSource(found.second, found.first)); status = "Added ${found.second}."; input = "" }
                        }
                    }
                }
                if (status.isNotEmpty()) { Spacer(Modifier.height(6.dp)); Text(status, color = tones.onP.copy(alpha = 0.75f), fontSize = 13.sp) }
                Spacer(Modifier.height(40.dp))
            }
        }
    }
}
