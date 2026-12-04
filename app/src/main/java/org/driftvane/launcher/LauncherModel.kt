package org.driftvane.launcher

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Shader
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Process
import android.os.UserHandle
import android.provider.MediaStore
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class AppEntry(
    val key: String,
    val label: String,
    val component: ComponentName,
    val user: UserHandle,
    val icon: ImageBitmap,
    val category: Int,
    val installedAt: Long,
)

data class Folder(val name: String, val apps: List<String>)
data class AppShortcut(val id: String, val label: String, val pkg: String, val user: UserHandle)

object IconTheme {
    const val ORIGINAL = "original"
    const val THEMED = "themed"
    const val LIGHT = "light"
    const val GLASS = "glass"
    const val MONO = "mono"
    const val OUTLINE = "outline"
    const val MATERIAL_YOU = "materialyou"
    val all = listOf(MATERIAL_YOU to "Material You", OUTLINE to "Drift outline", ORIGINAL to "Original", THEMED to "Themed", LIGHT to "Light", MONO to "Mono")
}

/** A widget placed on the home grid: top-left cell ([col], [row]) and size in cells. */
data class WidgetItem(val id: Int, val col: Int = 0, val row: Int = 0, val spanX: Int = 4, val spanY: Int = 2)
data class Page(val widgets: List<WidgetItem> = emptyList(), val items: List<String> = emptyList())

/** Where a dragged item came from. */
sealed class Source {
    data class OnPage(val page: Int) : Source()
    data object Dock : Source()
    data class InFolder(val folder: String) : Source()
    data object Library : Source()
}

/** AlexLMP accent colors. */
val Accents = listOf(
    Color(0xFF4D8DFF), Color(0xFFFF4D5E), Color(0xFF8CD0F0), Color(0xFFF09CE2), Color(0xFFFFB59C), Color(0xFFFF8A3D),
)

object PageAnim {
    const val SLIDE = "slide"
    const val FADE = "fade"
    const val ZOOM = "zoom"
    const val CUBE = "cube"
    val all = listOf(SLIDE to "Slide", FADE to "Fade", ZOOM to "Zoom", CUBE to "Cube")
}

object LibraryStyle {
    /** Category folders with All / Categories tabs and search at the bottom (the default). */
    const val FOLDERS = "folders"
    const val SMART = "smart"
    const val CARDS = "cards"
    const val LIST = "list"
    const val DRAWER = "drawer"
    /** Bloom-colored bento category tiles in a swipe-up drawer (the default). */
    const val BENTO = "bento"
    /** bitDroid 2: glass search, category chips, suggested apps, A–Z with a scrubber. */
    const val GLASS = "glass"
}

object SwipeDown {
    const val SEARCH = "search"
    const val NOTIFICATIONS = "notifications"
    const val NOTHING = "nothing"
}

fun isFolder(key: String) = key.startsWith("folder:")

/** DriftHome's built-in tiles (see ui/Morph.kt DriftTiles); same ids. */
const val DT_MUSIC = -1
const val DT_CLOCK = -2
const val DT_DATE = -3
const val DT_BATTERY = -4
/** Apps on the Orbit ring (page one). */
const val ORBIT_RING = 10

/** An empty cell on a home page (apps can sit anywhere on the grid, with gaps). */
const val EMPTY = ""

private fun List<String>.trimEmpty(): List<String> = dropLastWhile { it == EMPTY }

/** Take [key] off a page but keep everyone else where they are. */
private fun List<String>.gapOut(key: String): List<String> = map { if (it == key) EMPTY else it }.trimEmpty()

class LauncherModel(private val context: Context, private val scope: CoroutineScope) {
    private val launcherApps = context.getSystemService(LauncherApps::class.java)
    private val prefs = context.getSharedPreferences("drifthome", Context.MODE_PRIVATE)

    // the current default look, applied once on update (users can change it after)
    init {
        if (prefs.getInt("look", 0) < 9) {
            // "Bold clock" look in DriftVane blue (the DriftVaneOS default)
            prefs.edit().putInt("look", 9).putInt("accent", 0).putBoolean("search_pill", false).putInt("columns", 5).putFloat("icon_scale", 1.04f)
                .putString("icon_theme", IconTheme.OUTLINE).putString("icon_shape", "rounded")
                .putString("dock_style", "line").putBoolean("labels", false).putBoolean("glance", true)
                .putString("top_style", "bold").putBoolean("grid_panel", false)
                .putString("library", LibraryStyle.CARDS)
                .putBoolean("pending_reflow", true).apply()
        }
        if (prefs.getInt("look", 0) in 10 until 12) {
            // 0.11.1: for Morph / Orbit: Category cards App Library, swipe down for notifications,
            // XL icons (the battery tile moves under the top tiles once the layout loads)
            val st = prefs.getString("top_style", "")
            prefs.edit().putInt("look", 12)
                .apply {
                    if (st == "morph" || st == "orbit") {
                        putString("library", LibraryStyle.CARDS)
                        putString("swipe_down", SwipeDown.NOTIFICATIONS)
                        putFloat("icon_scale", 1.26f)
                        putBoolean("move_battery_tile", true)
                    }
                }
                .apply()
        }
        if (prefs.getInt("look", 0) < 10) {
            // 0.11: Morph is the new default. Run the (new) setup once so everyone picks Morph or Orbit.
            prefs.edit().putInt("look", 12).putBoolean("setup_done", false).apply()
        }
        if (prefs.getInt("look", 0) < 13) {
            // 0.14: the Bento App Library in a swipe-up drawer is the new default
            prefs.edit().putInt("look", 13).putString("library", LibraryStyle.BENTO).apply()
        }
        if (prefs.getInt("look", 0) < 15) {
            // 0.15.1: every app keeps its own icon by default; Material You icons are an option
            prefs.edit().putInt("look", 15).putString("icon_theme", IconTheme.ORIGINAL).apply()
        }
        if (prefs.getInt("look", 0) < 19) {
            // 0.26: Bloom is the default home again, the Bento library, every app's own icon in
            // the bitDroid shape. The style is applied once the home screen has loaded.
            prefs.edit().putInt("look", 19).putString("pending_style", "bloom")
                .putString("library", LibraryStyle.BENTO).putString("icon_theme", IconTheme.ORIGINAL)
                .putString("icon_shape", "bitdroid").apply()
        }
    }

    val apps = mutableStateMapOf<String, AppEntry>()
    val dock = mutableStateListOf<String>()
    val pages = mutableStateListOf<Page>()
    val folders = mutableStateMapOf<String, Folder>()
    var loaded by mutableStateOf(false)
        private set

    // ---- settings ----
    var accentIndex by mutableStateOf(prefs.getInt("accent", 0))
        private set
    var showLabels by mutableStateOf(prefs.getBoolean("labels", false))
    /** Stack style: give each card its own color instead of all-blue. */
    var stackColorful by mutableStateOf(prefs.getBoolean("stack_colorful", false))
        private set
    var iconScale by mutableStateOf(prefs.getFloat("icon_scale", 1.04f))
        private set
    var columns by mutableStateOf(prefs.getInt("columns", 5))
        private set
    var showGlance by mutableStateOf(prefs.getBoolean("glance", true))
        private set
    /** What sits at the top of the first page: "dashboard" (tonal cards) or "bold" (big clock). */
    var topStyle by mutableStateOf(prefs.getString("top_style", "bloom")!!)
        private set
    /** Solid tonal panel behind the app grid. */
    var gridPanel by mutableStateOf(prefs.getBoolean("grid_panel", false))
        private set
    /** Glass "Search" pill above the dock (off: just small page dots, so apps can sit lower). */
    var searchPill by mutableStateOf(prefs.getBoolean("search_pill", false))
        private set
    fun changeSearchPill(v: Boolean) { searchPill = v; prefs.edit().putBoolean("search_pill", v).apply() }
    var showDots by mutableStateOf(prefs.getBoolean("dots", true))
        private set
    var showDock by mutableStateOf(prefs.getBoolean("dock", true))
        private set
    var libraryStyle by mutableStateOf(prefs.getString("library", LibraryStyle.BENTO)!!.let {
        if (it == LibraryStyle.BENTO || it == LibraryStyle.DRAWER) it else LibraryStyle.BENTO })
        private set
    var swipeDown by mutableStateOf(prefs.getString("swipe_down", SwipeDown.NOTIFICATIONS)!!)
        private set
    var glassStrength by mutableStateOf(prefs.getFloat("glass", 0.72f))
        private set
    var iconShape by mutableStateOf(prefs.getString("icon_shape", "bitdroid")!!)
        private set
    // bitDroid: glass icons are gone; anyone who had them gets the original icons
    var iconTheme by mutableStateOf(prefs.getString("icon_theme", IconTheme.OUTLINE)!!.let {
        if (it == IconTheme.GLASS) { prefs.edit().putString("icon_theme", IconTheme.ORIGINAL).apply(); IconTheme.ORIGINAL } else it
    })
        private set
    var dockStyle by mutableStateOf(prefs.getString("dock_style", "line")!!)
        private set
    /** Third-party icon pack package (empty = none, use each app's own icon). */
    var iconPack by mutableStateOf(prefs.getString("icon_pack", "")!!)
        private set
    fun changeIconPack(pkg: String) {
        if (pkg == iconPack) return
        iconPack = pkg; prefs.edit().putString("icon_pack", pkg).apply()
        if (loaded) reload()
    }
    var haptics by mutableStateOf(prefs.getBoolean("haptics", true))
        private set
    var lockLayout by mutableStateOf(prefs.getBoolean("lock_layout", false))
        private set
    var labelSize by mutableStateOf(prefs.getFloat("label_size", 12f))
        private set
    var hiddenApps by mutableStateOf(prefs.getStringSet("hidden_apps", emptySet())!!.toSet())
        private set

    val accent: Color get() = Accents[accentIndex.coerceIn(0, Accents.lastIndex)]
    /** Grid rows per page; HomeScreen fits as many as the screen has room for, down to the dock. */
    var rows by mutableStateOf(prefs.getInt("rows", 6).coerceIn(5, 8))
        private set
    fun changeRows(r: Int) {
        val n = r.coerceIn(5, 8)
        if (n == rows) return
        rows = n; prefs.edit().putInt("rows", n).apply()
        if (loaded) reflowAll()
    }

    /** Height of one grid row; HomeScreen sets it so the 6 rows fill the screen evenly. */
    var cellH by mutableStateOf(112.dp)
    /** Rows the top area takes on the first page, per home style. */
    private val glanceRows: Int
        get() = when (topStyle) {
            "split", "stack" -> 2
            "stock", "pixel" -> 1
            "columns", "morph", "orbit", "bloom" -> 0
            else -> 3
        }

    /** Rows the top area takes on page one (for the UI). */
    fun topRows(): Int = glanceRows

    /** Where the Frame style's wallpaper window is on screen (root coordinates). */
    var frameHole by mutableStateOf(androidx.compose.ui.geometry.Rect.Zero)

    // ---- first-boot setup ----
    /** False until the "pick your Settings and Home style" setup has been finished once. */
    var setupDone by mutableStateOf(prefs.getBoolean("setup_done", false))
        private set

    /** Home styles offered in setup (id to name). */
    val homeStyles = listOf("bloom" to "Bloom", "pixel" to "Pixel", "bitdroid2" to "bitDroid 2", "feed" to "Feed")

    /** News feed one swipe to the right of the first page (any home style). */
    var newsFeed by mutableStateOf(prefs.getBoolean("news_feed", true))
        private set
    fun changeNewsFeed(v: Boolean) { newsFeed = v; prefs.edit().putBoolean("news_feed", v).apply() }
    /** Bumped to open the News feed from inside a page (Pixel's At a glance date). */
    var newsRequest by mutableStateOf(0)

    /** The style Alex recommends (shown first in setup with a "Dev's Fav" tag). */
    val devFavStyle = "bloom"

    /** Page swipe animation on the home screen ("slide" is the original). */
    var pageAnim by mutableStateOf(prefs.getString("page_anim", PageAnim.SLIDE)!!)
        private set
    fun changePageAnim(v: String) { pageAnim = v; prefs.edit().putString("page_anim", v).apply() }

    /**
     * bitDroid: every home style keeps its own home screen. Leaving a style saves its layout
     * (apps, folders, dock, tiles); coming back restores it exactly, instead of re-flowing the
     * grid (which used to push Bloom's apps off the first page when you switched back).
     */
    private var fromSnap = false

    /** Apply a home style and the look that goes with it (users can still tweak it after). */
    fun applyHomeStyle(style: String, shape: String? = null) {
        val from = topStyle
        var snap: String? = null
        if (from != style) {
            if (loaded && (pages.isNotEmpty() || dock.isNotEmpty())) {
                save()
                prefs.edit().putString("layout_style_$from", prefs.getString("layout", null)).apply()
            }
            snap = prefs.getString("layout_style_$style", null)
        }
        fromSnap = snap != null
        if (snap != null) {
            dock.clear(); pages.clear(); folders.clear()
            restoreFrom(snap)
            if (pages.isEmpty()) pages.add(Page())
            save()
        }
        try { applyStyleLook(style) } finally { fromSnap = false }
    }

    private fun applyStyleLook(style: String) {
        if (style == "bitdroid2") { applyBitDroid2(); return }
        if (style == "pixel") { applyPixel(); return }
        if (org.driftvane.launcher.ui.isMorphLike(style)) { applyMorphLike(style, "bitdroid"); return }
        prefs.edit().putString("top_style", style).putBoolean("glance", true)
            .putString("icon_shape", "bitdroid").putString("icon_theme", IconTheme.ORIGINAL)
            .putString("dock_style", "clear").putBoolean("labels", style == "stock").putBoolean("grid_panel", false)
            .putBoolean("search_pill", true).putInt("columns", 4).putFloat("icon_scale", if (style == "stock") 1.12f else 1.26f)
            .putString("library", LibraryStyle.BENTO).apply()
        topStyle = style
        showGlance = true
        iconShape = "bitdroid"
        dockStyle = "clear"
        showLabels = style == "stock"
        gridPanel = false
        searchPill = true
        iconScale = if (style == "stock") 1.12f else 1.26f
        libraryStyle = LibraryStyle.BENTO
        columns = 4
        iconTheme = IconTheme.ORIGINAL
        reload()
        if (!fromSnap) reflowAll()
    }

    /** Pixel: the Pixel Launcher look. App names, 5 columns, search bar under the dock, Pixel drawer. */
    private fun applyPixel() {
        prefs.edit().putString("top_style", "pixel").putBoolean("glance", true)
            .putString("icon_shape", "bitdroid").putString("icon_theme", IconTheme.ORIGINAL)
            .putString("dock_style", "float").putBoolean("labels", true).putBoolean("grid_panel", false)
            .putBoolean("search_pill", false).putInt("columns", 5).putFloat("icon_scale", 1.0f)
            .putString("library", LibraryStyle.DRAWER).apply()
        topStyle = "pixel"
        showGlance = true
        iconShape = "bitdroid"
        dockStyle = "float"
        showLabels = true
        gridPanel = false
        searchPill = false
        iconScale = 1.0f
        libraryStyle = LibraryStyle.DRAWER
        columns = 5
        iconTheme = IconTheme.ORIGINAL
        if (!fromSnap) for (i in pages.indices) pages[i] = pages[i].copy(widgets = pages[i].widgets.filter { it.id >= 0 })
        reload()
        if (!fromSnap) reflowAll()
    }

    /** bitDroid 2: glass dock, search pill, pastel Material You icons, the glass bento page. */
    private fun applyBitDroid2() {
        prefs.edit().putString("top_style", "bitdroid2").putBoolean("glance", true)
            .putString("icon_shape", "bitdroid").putString("icon_theme", IconTheme.ORIGINAL)
            .putString("dock_style", "glass").putBoolean("labels", false).putBoolean("grid_panel", false)
            .putBoolean("search_pill", true).putInt("columns", 4).putFloat("icon_scale", 1.26f)
            .putString("library", LibraryStyle.BENTO).apply()
        topStyle = "bitdroid2"
        showGlance = true
        iconShape = "bitdroid"
        dockStyle = "glass"
        showLabels = false
        gridPanel = false
        searchPill = true
        iconScale = 1.26f
        libraryStyle = LibraryStyle.BENTO
        columns = 4
        iconTheme = IconTheme.ORIGINAL
        reload()
        if (!fromSnap) reflowAll()
    }

    /** Morph / Orbit: 4 columns, no labels, one tile shape for everything, outlined search bar. */
    private fun applyMorphLike(style: String, shape: String) {
        prefs.edit().putString("top_style", style).putBoolean("glance", true)
            .putString("icon_shape", shape).putString("icon_theme", IconTheme.ORIGINAL)
            .putString("dock_style", "clear").putBoolean("labels", false).putBoolean("grid_panel", false)
            .putBoolean("search_pill", true).putBoolean("dots", true).putInt("columns", 4).putFloat("icon_scale", 1.26f)
            .putString("swipe_down", SwipeDown.NOTIFICATIONS)
            .putString("library", LibraryStyle.BENTO).apply()
        topStyle = style
        showGlance = true
        iconShape = shape
        dockStyle = "clear"
        showLabels = false
        gridPanel = false
        searchPill = true
        showDots = true
        iconScale = 1.26f
        swipeDown = SwipeDown.NOTIFICATIONS
        libraryStyle = LibraryStyle.BENTO
        columns = 4
        iconTheme = IconTheme.ORIGINAL
        // built-in tiles: Morph starts with them on page one, Orbit has its own first page
        // (a style you've been in before already has its own tiles in its saved layout)
        if (!fromSnap) for (i in pages.indices) pages[i] = pages[i].copy(widgets = pages[i].widgets.filter { it.id >= 0 })
        if (fromSnap) {
            // nothing to add: the saved layout is restored as it was
        } else if (style == "morph") {
            ensurePage(0)
            val tiles = buildList {
                add(WidgetItem(DT_MUSIC, 0, 0, 2, 2))
                add(WidgetItem(DT_CLOCK, 2, 0, 2, 1))
                add(WidgetItem(DT_DATE, 2, 1, 2, 1))
                // battery right under the top tiles, above the apps
                if (iconRows(0) >= 4) add(WidgetItem(DT_BATTERY, 0, 2, 4, 1))
            }
            pages[0] = pages[0].copy(widgets = tiles + pages[0].widgets)
        } else if (style == "bloom") {
            // Bloom 2: a big clock tile on top, then a cookie weather badge and a wide music pill
            ensurePage(0)
            val tiles = buildList {
                add(WidgetItem(DT_CLOCK, 0, 0, 4, 2))
                if (iconRows(0) >= 4) add(WidgetItem(DT_MUSIC, 0, 2, 4, 1))
            }
            pages[0] = pages[0].copy(widgets = tiles + pages[0].widgets)
        }
        reload()
        if (!fromSnap) reflowAll()
    }

    /** Put a built-in tile (negative id) back on [page]. */
    fun addTile(id: Int, page: Int) {
        if (id == org.driftvane.launcher.ui.DriftTiles.SEARCH) { changeSearchPill(true); return }
        if (allWidgetIds().contains(id)) return
        val (sx, sy) = when (id) { DT_MUSIC -> 2 to 2; DT_BATTERY -> 4 to 1; else -> 2 to 1 }
        addWidget(page, id, sy, sx.coerceAtMost(columns))
    }

    fun finishSetup(homeStyle: String, shape: String? = null) {
        applyHomeStyle(homeStyle, shape)
        setupDone = true
        prefs.edit().putBoolean("setup_done", true).apply()
    }

    /** Show the setup again (Home settings > Run setup again). */
    fun restartSetup() {
        setupDone = false
        prefs.edit().putBoolean("setup_done", false).apply()
    }

    /** bitDroid: Material You icons follow the wallpaper, so redraw them when its colors change. */
    private var lastThemeTone = 0
    fun checkThemeColors() {
        val tone = runCatching { context.getColor(android.R.color.system_accent1_100) }.getOrDefault(0)
        if (lastThemeTone != 0 && tone != lastThemeTone && iconTheme == IconTheme.MATERIAL_YOU) reload()
        lastThemeTone = tone
    }

    fun changeAccent(i: Int) {
        accentIndex = i; prefs.edit().putInt("accent", i).apply()
        if (iconTheme == IconTheme.THEMED || iconTheme == IconTheme.LIGHT || iconTheme == IconTheme.OUTLINE) reload()
    }
    fun changeLabels(v: Boolean) { showLabels = v; prefs.edit().putBoolean("labels", v).apply() }
    fun changeStackColorful(v: Boolean) { stackColorful = v; prefs.edit().putBoolean("stack_colorful", v).apply() }
    fun changeIconScale(v: Float) { iconScale = v; prefs.edit().putFloat("icon_scale", v).apply() }
    fun changeDots(v: Boolean) { showDots = v; prefs.edit().putBoolean("dots", v).apply() }
    fun changeDock(v: Boolean) { showDock = v; prefs.edit().putBoolean("dock", v).apply() }
    fun changeLibrary(v: String) { libraryStyle = v; prefs.edit().putString("library", v).apply() }
    fun changeSwipeDown(v: String) { swipeDown = v; prefs.edit().putString("swipe_down", v).apply() }
    fun changeGlass(v: Float) { glassStrength = v; prefs.edit().putFloat("glass", v).apply() }

    /** Blur the wallpaper on the home screen so apps stand out (off by default). */
    var homeBlur by mutableStateOf(prefs.getBoolean("home_blur", false))
        private set
    fun changeHomeBlur(v: Boolean) { homeBlur = v; prefs.edit().putBoolean("home_blur", v).apply() }

    /** How strong the home screen wallpaper blur is (0.1..1, 0.5 = normal). */
    var homeBlurAmount by mutableStateOf(prefs.getFloat("home_blur_amount", 0.5f))
        private set
    fun changeHomeBlurAmount(v: Float) { homeBlurAmount = v; prefs.edit().putFloat("home_blur_amount", v).apply() }
    fun changeShape(v: String) { iconShape = v; prefs.edit().putString("icon_shape", v).apply() }
    fun changeTheme(v: String) { iconTheme = v; prefs.edit().putString("icon_theme", v).apply(); reload() }
    fun changeDockStyle(v: String) { dockStyle = v; prefs.edit().putString("dock_style", v).apply() }
    fun changeHaptics(v: Boolean) { haptics = v; prefs.edit().putBoolean("haptics", v).apply() }
    fun changeLock(v: Boolean) { lockLayout = v; prefs.edit().putBoolean("lock_layout", v).apply() }
    fun changeLabelSize(v: Float) { labelSize = v; prefs.edit().putFloat("label_size", v).apply() }

    fun setHidden(key: String, hidden: Boolean) {
        hiddenApps = if (hidden) hiddenApps + key else hiddenApps - key
        prefs.edit().putStringSet("hidden_apps", hiddenApps).apply()
        if (hidden) {
            dock.remove(key)
            val from = pages.indexOfFirst { key in it.items }
            for (i in pages.indices) pages[i] = pages[i].copy(items = pages[i].items.gapOut(key))
            if (from >= 0) pullForward(from)
            for (id in folders.keys.toList()) folders[id]?.let { f -> folders[id] = f.copy(apps = f.apps - key) }
            cleanupFolders(); compact(); save()
        } else {
            addToHome(key)
        }
    }

    /** Apps that aren't hidden (library, search, suggestions). */
    fun visibleApps(): List<AppEntry> = apps.values.filter { it.key !in hiddenApps }
    fun changeColumns(v: Int) {
        columns = v; prefs.edit().putInt("columns", v).apply(); reflowAll()
    }
    fun changeTopStyle(v: String) { topStyle = v; prefs.edit().putString("top_style", v).apply(); reflowAll() }
    fun changeGridPanel(v: Boolean) { gridPanel = v; prefs.edit().putBoolean("grid_panel", v).apply() }
    fun changeGlance(v: Boolean) {
        showGlance = v; prefs.edit().putBoolean("glance", v).apply(); reflowAll()
    }

    /** Grid rows on a page below the clock tiles (widgets and icons share them). */
    fun iconRows(page: Int): Int = (rows - (if (page == 0 && showGlance) glanceRows else 0)).coerceAtLeast(1)

    /** Which grid cells widgets cover on [page] (row-major), optionally ignoring one widget. */
    fun covered(page: Int, exceptId: Int? = null): BooleanArray {
        val r = iconRows(page); val c = columns
        val grid = BooleanArray(r * c)
        pages.getOrNull(page)?.widgets?.forEach { w ->
            if (w.id == exceptId) return@forEach
            for (y in w.row until (w.row + w.spanY).coerceAtMost(r))
                for (x in w.col until (w.col + w.spanX).coerceAtMost(c))
                    if (x >= 0 && y >= 0) grid[y * c + x] = true
        }
        return grid
    }

    /** Cells icons can use on [page], in reading order. Icon i sits in freeCells[i]. */
    fun freeCells(page: Int): List<Int> = covered(page).withIndex().filter { !it.value }.map { it.index }

    private val orbitFirst get() = topStyle == "orbit" && showGlance
    fun capacity(page: Int) = if (page == 0 && orbitFirst) ORBIT_RING else freeCells(page).size

    /** Can a widget sit at this spot on [page] without leaving the grid or overlapping another? */
    fun fits(page: Int, col: Int, row: Int, spanX: Int, spanY: Int, exceptId: Int? = null): Boolean {
        val r = iconRows(page); val c = columns
        if (page == 0 && orbitFirst) return false // Orbit's first page is the ring, no widgets
        if (col < 0 || row < 0 || spanX < 1 || spanY < 1 || col + spanX > c || row + spanY > r) return false
        val grid = covered(page, exceptId)
        for (y in row until row + spanY) for (x in col until col + spanX) if (grid[y * c + x]) return false
        return true
    }

    /** First spot (top to bottom, left to right) where a widget of this size fits. */
    private fun findSpot(page: Int, spanX: Int, spanY: Int, exceptId: Int? = null): Pair<Int, Int>? {
        for (y in 0..(iconRows(page) - spanY)) for (x in 0..(columns - spanX))
            if (fits(page, x, y, spanX, spanY, exceptId)) return x to y
        return null
    }

    /** Keep widgets inside the grid (after a column or clock-card change) and off each other. */
    private fun fixWidgets() {
        val queue = pages.map { it.widgets }.toMutableList()
        for (i in pages.indices) pages[i] = pages[i].copy(widgets = emptyList())
        var p = 0
        while (p < queue.size) {
            while (pages.size <= p) pages.add(Page())
            val placed = mutableListOf<WidgetItem>()
            val homeless = mutableListOf<WidgetItem>()
            for (w0 in queue[p]) {
                val sx = w0.spanX.coerceIn(1, columns)
                val sy = w0.spanY.coerceIn(1, iconRows(p))
                var w = w0.copy(
                    spanX = sx, spanY = sy,
                    col = w0.col.coerceIn(0, columns - sx), row = w0.row.coerceIn(0, iconRows(p) - sy),
                )
                if (!fits(p, w.col, w.row, w.spanX, w.spanY)) {
                    val spot = findSpot(p, w.spanX, w.spanY)
                    if (spot == null) { homeless += w; continue }
                    w = w.copy(col = spot.first, row = spot.second)
                }
                placed += w
                pages[p] = pages[p].copy(widgets = placed.toList())
            }
            if (homeless.isNotEmpty()) {
                if (p + 1 >= queue.size) queue.add(emptyList())
                queue[p + 1] = homeless + queue[p + 1]
            }
            p++
        }
    }

    // ---- apps ----
    private val callback = object : LauncherApps.Callback() {
        override fun onPackageRemoved(packageName: String, user: UserHandle) = reload()
        override fun onPackageAdded(packageName: String, user: UserHandle) = reload()
        override fun onPackageChanged(packageName: String, user: UserHandle) = reload()
        override fun onPackagesAvailable(p: Array<out String>, user: UserHandle, r: Boolean) = reload()
        override fun onPackagesUnavailable(p: Array<out String>, user: UserHandle, r: Boolean) = reload()
    }

    fun start() { launcherApps.registerCallback(callback); reload() }
    fun stop() = launcherApps.unregisterCallback(callback)

    fun reload() {
        scope.launch {
            val list = withContext(Dispatchers.Default) { loadApps() }
            apps.clear()
            list.forEach { apps[it.key] = it }
            syncLayout()
            if (prefs.getBoolean("move_battery_tile", false)) {
                // 0.11.1: battery tile goes right under the top tiles (if that spot is free)
                prefs.edit().remove("move_battery_tile").apply()
                val bat = findWidget(DT_BATTERY)
                if (bat != null && bat.first == 0) {
                    val w = pages[0].widgets[bat.second]
                    if (w.row != 2) setWidgetRect(DT_BATTERY, 0, 2, w.spanX.coerceAtMost(columns), 1)
                }
            }
            // the Bloom weather badge is gone (bitPrecip's Now widget replaces it)
            if (pages.any { p -> p.widgets.any { it.id == -5 } }) {
                for (i in pages.indices) pages[i] = pages[i].copy(widgets = pages[i].widgets.filter { it.id != -5 })
                save()
            }
            prefs.getString("pending_style", null)?.let { st ->
                prefs.edit().remove("pending_style").apply()
                applyHomeStyle(st)
            }
            if (prefs.getBoolean("pending_reflow", false)) {
                prefs.edit().remove("pending_reflow").apply()
                reflowAll()
            }
            loaded = true
        }
    }

    private fun loadApps(): List<AppEntry> {
        val me = Process.myUserHandle()
        val size = (context.resources.displayMetrics.density * 72).toInt()
        return launcherApps.getActivityList(null, me)
            .filter { it.componentName.packageName != context.packageName }
            .map { entryFor(it, size) }
            .sortedBy { it.label.lowercase() }
    }

    private fun entryFor(info: LauncherActivityInfo, size: Int): AppEntry {
        val packed = if (iconPack.isNotEmpty())
            org.driftvane.launcher.IconPacks.iconFor(context, iconPack, info.componentName) else null
        val d = packed ?: info.getIcon(context.resources.displayMetrics.densityDpi)
        return AppEntry(
            key = info.componentName.flattenToString(),
            label = info.label.toString(),
            component = info.componentName,
            user = info.user,
            icon = renderTile(d, size).asImageBitmap(),
            category = info.applicationInfo.category,
            installedAt = info.firstInstallTime,
        )
    }

    private fun renderTile(d: Drawable, s: Int): Bitmap {
        val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val inset = s / 4
        val accent = accent.toArgb()
        fun full(x: Drawable) { x.setBounds(-inset, -inset, s + inset, s + inset); x.draw(c) }
        fun padded(x: Drawable) { val p = (s * 0.18f).toInt(); x.setBounds(p, p, s - p, s - p); x.draw(c) }
        /** silhouette of the icon in one color (monochrome layer when the app has one) */
        fun mono(color: Int) {
            if (d is AdaptiveIconDrawable) {
                val m = d.monochrome?.mutate()
                if (m != null) { m.setTint(color); full(m); return }
                d.foreground?.mutate()?.let { it.colorFilter = PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN); full(it); it.colorFilter = null }
            } else {
                val x = d.mutate(); x.colorFilter = PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN); padded(x); x.colorFilter = null
            }
        }
        when (iconTheme) {
            // bitDroid: every app on the wallpaper's light Material You tone with a deep ink symbol,
            // like the system apps and the home screen widgets
            IconTheme.MATERIAL_YOU -> {
                c.drawColor(context.getColor(android.R.color.system_accent1_100))
                mono(context.getColor(android.R.color.system_accent1_800))
            }
            IconTheme.THEMED -> { c.drawColor(0xFF23202C.toInt()); mono(lighten(accent)) }
            IconTheme.LIGHT -> { c.drawColor(0xFFF3F0F6.toInt()); mono(darken(accent)) }
            IconTheme.MONO -> { c.drawColor(0xFF19181D.toInt()); mono(0xFFF2F2F2.toInt()) }
            IconTheme.OUTLINE -> { c.drawColor(deep(accent)); mono(lighten(accent)) }
            else -> {
                if (d is AdaptiveIconDrawable) {
                    d.background?.let { full(it) }
                    d.foreground?.let { full(it) }
                } else {
                    c.drawColor(0xFF2A2733.toInt())
                    padded(d)
                }
            }
        }
        return bmp
    }

    /**
     * Liquid glass tile: frosted gradient, a bright rim at the top, a soft inner edge, and the
     * app's symbol. Apps with a themed (monochrome) icon get a crisp white symbol; every other
     * app gets its full icon as a small rounded badge floating on the glass, so nothing comes
     * out blank and every icon follows the look.
     */
    private fun glassTile(c: Canvas, d: Drawable, s: Int) {
        val f = s.toFloat()
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        // frosted body
        p.shader = LinearGradient(0f, 0f, f * 0.3f, f, 0x73FFFFFF, 0x1FFFFFFF, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, f, f, p)
        // soft accent glow from the bottom
        p.shader = android.graphics.RadialGradient(f * 0.5f, f * 1.05f, f * 0.75f,
            (accent.toArgb() and 0x00FFFFFF) or 0x55000000, 0x00000000, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, f, f, p)
        // bright rim along the top, fading down
        p.shader = LinearGradient(0f, 0f, 0f, f * 0.22f, 0x80FFFFFF.toInt(), 0x00FFFFFF, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, f, f * 0.22f, p)
        // inner edge
        p.shader = null
        p.style = Paint.Style.STROKE
        p.strokeWidth = f * 0.035f
        p.color = 0x59FFFFFF
        c.drawRect(p.strokeWidth / 2, p.strokeWidth / 2, f - p.strokeWidth / 2, f - p.strokeWidth / 2, p)
        p.style = Paint.Style.FILL
        val mono = (d as? AdaptiveIconDrawable)?.monochrome
        if (mono != null) {
            // white symbol with a soft shadow so it reads on any wallpaper
            val inset = s / 4
            val sh = mono.constantState?.newDrawable()?.mutate() ?: mono.mutate()
            sh.setTint(0x40000000)
            sh.setBounds(-inset, -inset + s / 48, s + inset, s + inset + s / 48); sh.draw(c)
            val m = mono.constantState?.newDrawable()?.mutate() ?: mono.mutate()
            m.setTint(0xF8FFFFFF.toInt())
            m.setBounds(-inset, -inset, s + inset, s + inset); m.draw(c)
        } else {
            // the full icon as a rounded badge on the glass
            val b = (f * 0.62f).toInt()
            val badge = Bitmap.createBitmap(b, b, Bitmap.Config.ARGB_8888)
            val bc = Canvas(badge)
            if (d is AdaptiveIconDrawable) {
                val i = b / 4
                d.background?.let { it.setBounds(-i, -i, b + i, b + i); it.draw(bc) }
                d.foreground?.let { it.setBounds(-i, -i, b + i, b + i); it.draw(bc) }
            } else {
                d.setBounds(0, 0, b, b); d.draw(bc)
            }
            val o = (s - b) / 2f
            // shadow, then the badge clipped to a rounded square
            p.color = 0x33000000
            c.drawRoundRect(o, o + f * 0.03f, o + b, o + b + f * 0.03f, b * 0.3f, b * 0.3f, p)
            p.shader = android.graphics.BitmapShader(badge, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
                .apply { setLocalMatrix(android.graphics.Matrix().apply { setTranslate(o, o) }) }
            c.drawRoundRect(o, o, o + b, o + b, b * 0.3f, b * 0.3f, p)
            p.shader = null
        }
    }

    private fun lighten(c: Int): Int {
        val r = (android.graphics.Color.red(c) + 255 * 2) / 3
        val g = (android.graphics.Color.green(c) + 255 * 2) / 3
        val b = (android.graphics.Color.blue(c) + 255 * 2) / 3
        return android.graphics.Color.rgb(r, g, b)
    }

    /** Very dark tint of the accent: the tile color for the outline theme. */
    private fun deep(c: Int): Int = android.graphics.Color.rgb(
        (android.graphics.Color.red(c) * 0.28f + 14).toInt(), (android.graphics.Color.green(c) * 0.28f + 12).toInt(),
        (android.graphics.Color.blue(c) * 0.28f + 16).toInt(),
    )

    private fun darken(c: Int): Int = android.graphics.Color.rgb(
        android.graphics.Color.red(c) * 2 / 3, android.graphics.Color.green(c) * 2 / 3, android.graphics.Color.blue(c) * 2 / 3,
    )

    // ---- app shortcuts (long-press menu) ----
    fun shortcutsFor(key: String): List<AppShortcut> = runCatching {
        val app = apps[key] ?: return emptyList()
        if (!launcherApps.hasShortcutHostPermission()) return emptyList()
        val q = LauncherApps.ShortcutQuery()
            .setPackage(app.component.packageName)
            .setActivity(app.component)
            .setQueryFlags(
                LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or
                    LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or
                    LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED
            )
        (launcherApps.getShortcuts(q, app.user) ?: emptyList())
            .sortedBy { it.rank }
            .take(4)
            .map { AppShortcut(it.id, (it.shortLabel ?: it.longLabel ?: "").toString(), it.`package`, it.userHandle) }
            .filter { it.label.isNotBlank() }
    }.getOrDefault(emptyList())

    fun startShortcut(sc: AppShortcut) {
        runCatching { launcherApps.startShortcut(sc.pkg, sc.id, null, null, sc.user) }
    }

    // ---- launch stats for Suggestions ----
    fun recordLaunch(key: String) {
        val n = prefs.getInt("launch_$key", 0)
        prefs.edit().putInt("launch_$key", n + 1).apply()
    }
    fun launches(key: String): Int = prefs.getInt("launch_$key", 0)
    fun suggestions(n: Int = 8): List<AppEntry> =
        visibleApps().sortedByDescending { prefs.getInt("launch_${it.key}", 0) }
            .filter { prefs.getInt("launch_${it.key}", 0) > 0 }.take(n)
    fun recentlyAdded(n: Int = 8): List<AppEntry> {
        val week = System.currentTimeMillis() - 7L * 24 * 3600 * 1000
        return visibleApps().filter { it.installedAt > week && !isSystemish(it) }
            .sortedByDescending { it.installedAt }.take(n)
    }

    // ---- layout ----
    private fun resolveDefault(intent: Intent): String? {
        val ri = context.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY) ?: return null
        val pkg = ri.activityInfo?.packageName ?: return null
        return apps.values.firstOrNull { it.component.packageName == pkg }?.key
    }

    private fun defaultDock(): List<String> = listOfNotNull(
        // bitDroid dock: bitDialer, bitMessages, bitLMP, bitClips (each falls back to the usual app)
        resolveDefault(Intent(Intent.ACTION_DIAL)),
        resolveDefault(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:"))),
        apps.values.firstOrNull { it.label.contains("bitlmp", ignoreCase = true) || it.label.contains("alexlmp", ignoreCase = true) }?.key
            ?: resolveDefault(Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com"))),
        apps.values.firstOrNull { it.component.packageName in setOf("com.cashhwocky.bitclips", "com.bitdroid.clips", "com.bitdroid.bitclips") }?.key
            ?: apps.values.firstOrNull { it.label.contains("bitclips", ignoreCase = true) }?.key
            ?: resolveDefault(Intent(MediaStore.ACTION_IMAGE_CAPTURE)),
    ).distinct()

    /** The apps a fresh home screen starts with; everything else lives in the App Library. */
    private fun essentials(): List<String> {
        fun cat(c: String) = resolveDefault(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, c))
        fun pkg(vararg names: String) = names.firstNotNullOfOrNull { n -> apps.values.firstOrNull { it.component.packageName == n }?.key }
        // bitDroid: a fresh home screen starts with all the bit-themed apps (the dock stays as is:
        // bitDialer, bitMessages, bitLMP, bitClips). Each falls back to whatever app handles that job.
        val picks = listOfNotNull(
            pkg("com.bitdroid.maps") ?: cat(Intent.CATEGORY_APP_MAPS),
            pkg("com.cashhwocky.bitfocus"),
            // bitTube: on the home screen by default (by package, or by name if the package changes)
            pkg("com.cashhwocky.bittube", "com.bitdroid.tube", "com.bitdroid.bittube")
                ?: apps.values.firstOrNull { it.label.contains("bittube", ignoreCase = true) }?.key,
            // bitPrecip: the bitDroid weather app, on home by default
            pkg("com.cashhwocky.bitprecip", "com.bitdroid.precip", "com.bitdroid.bitprecip")
                ?: apps.values.firstOrNull { it.label.contains("bitprecip", ignoreCase = true) }?.key,
            // bitClips: right next to bitTube
            pkg("com.cashhwocky.bitclips", "com.bitdroid.clips", "com.bitdroid.bitclips")
                ?: apps.values.firstOrNull { it.label.contains("bitclips", ignoreCase = true) }?.key,
            // the camera moved out of the dock (bitClips took its spot), so it lives on home
            resolveDefault(Intent(MediaStore.ACTION_IMAGE_CAPTURE)),
            pkg("org.lineageos.glimpse") ?: cat(Intent.CATEGORY_APP_GALLERY),
            pkg("org.lineageos.etar", "ws.xsoh.etar") ?: cat(Intent.CATEGORY_APP_CALENDAR),
            pkg("com.android.deskclock", "com.google.android.deskclock"),
            pkg("com.android.contacts") ?: cat(Intent.CATEGORY_APP_CONTACTS),
            pkg("org.lineageos.jelly") ?: cat(Intent.CATEGORY_APP_BROWSER),
            pkg("org.lineageos.recorder"),
            pkg("com.android.documentsui", "com.google.android.documentsui") ?: cat(Intent.CATEGORY_APP_FILES),
            pkg("com.android.calculator2") ?: cat(Intent.CATEGORY_APP_CALCULATOR),
            pkg("com.android.settings"),
            pkg("com.android.vending"),
            pkg("com.google.android.youtube"),
        )
        return picks.distinct().filter { it !in dock }.take(15)
    }

    /** Apps DriftHome has already seen; only apps installed after that are added to home. */
    private fun seenApps(): Set<String>? = prefs.getStringSet("seen_apps", null)
    private fun markSeen(keys: Collection<String>) =
        prefs.edit().putStringSet("seen_apps", (seenApps() ?: emptySet()) + keys).apply()

    private fun hiddenFromHome(): Set<String> = prefs.getStringSet("hidden_home", emptySet()) ?: emptySet()

    private fun placedApps(): Set<String> =
        (dock + pages.flatMap { it.items } + folders.values.flatMap { it.apps }).toSet()

    private fun syncLayout() {
        if (dock.isEmpty() && pages.isEmpty()) restore()
        if (dock.isEmpty() && pages.isEmpty()) {
            dock.addAll(defaultDock())
            pages.add(Page())
            essentials().forEach { append(it) }
            markSeen(apps.keys)
        } else {
            dock.removeAll { !isFolder(it) && it !in apps }
            for (id in folders.keys.toList()) {
                val f = folders[id]!!
                folders[id] = f.copy(apps = f.apps.filter { it in apps })
            }
            // bitDroid: an uninstalled app's spot gets filled by the apps after it
            var firstGone = -1
            for (i in pages.indices) {
                if (firstGone < 0 && pages[i].items.any { it != EMPTY && !(if (isFolder(it)) it in folders else it in apps) }) firstGone = i
                pages[i] = pages[i].copy(items = pages[i].items.map {
                    if (it == EMPTY || (if (isFolder(it)) it in folders else it in apps)) it else EMPTY
                }.trimEmpty())
            }
            if (firstGone >= 0) pullForward(firstGone)
            cleanupFolders()
            val placed = placedApps()
            val hidden = hiddenFromHome() + hiddenApps
            // first run of this version: everything already installed counts as seen
            val seen = seenApps() ?: apps.keys.toSet().also { markSeen(it) }
            // newly installed apps go to the first free spot on home
            apps.keys.filter { it !in seen && it !in placed && it !in hidden }.forEach { append(it) }
            markSeen(apps.keys)
        }
        if (pages.isEmpty()) pages.add(Page())
        fixWidgets()
        for (i in pages.indices) spill(i)
        compact()
        save()
    }

    /** Add to the first page with room, starting from the last page. */
    private fun append(key: String) {
        if (pages.isEmpty()) pages.add(Page())
        for (p in pages.indices) {
            val items = pages[p].items
            val gap = items.indexOf(EMPTY)
            if (gap >= 0 && gap < capacity(p)) {
                pages[p] = pages[p].copy(items = items.toMutableList().also { it[gap] = key }); return
            }
            if (items.size < capacity(p)) { pages[p] = pages[p].copy(items = items + key); return }
        }
        pages.add(Page(items = listOf(key)))
    }

    /**
     * Put [key] in grid cell [index] of [page]. An empty cell just takes it; a taken cell
     * shifts the apps after it forward into the next gap (or onto the next page).
     */
    private fun placeAt(page: Int, index: Int, key: String) {
        while (pages.size <= page) pages.add(Page())
        val list = pages[page].items.toMutableList()
        while (list.size <= index) list.add(EMPTY)
        if (list[index] == EMPTY) {
            list[index] = key
        } else {
            list.add(index, key)
            val gap = list.subList(index + 1, list.size).indexOf(EMPTY)
            if (gap >= 0) list.removeAt(index + 1 + gap)
        }
        pages[page] = pages[page].copy(items = list.trimEmpty())
        spill(page)
    }

    /** Insert at a position; anything that no longer fits spills onto the next page. */
    fun insertAt(page: Int, index: Int, key: String) {
        while (pages.size <= page) pages.add(Page())
        val list = pages[page].items.toMutableList()
        list.add(index.coerceIn(0, list.size), key)
        pages[page] = pages[page].copy(items = list)
        spill(page)
    }

    private fun spill(from: Int) {
        var p = from
        while (p < pages.size) {
            val cap = capacity(p)
            var items = pages[p].items.trimEmpty()
            if (items.size > cap) {
                // close gaps at the end of the page before moving apps to the next one
                val m = items.toMutableList()
                while (m.size > cap && m.lastIndexOf(EMPTY) >= 0) m.removeAt(m.lastIndexOf(EMPTY))
                items = m
            }
            pages[p] = pages[p].copy(items = items)
            if (items.size <= cap) { p++; continue }
            val keep = items.take(cap)
            val extra = items.drop(cap)
            pages[p] = pages[p].copy(items = keep)
            if (p + 1 >= pages.size) pages.add(Page())
            pages[p + 1] = pages[p + 1].copy(items = (extra + pages[p + 1].items).trimEmpty())
            p++
        }
    }

    private fun reflowAll() {
        fixWidgets()
        for (i in pages.indices) spill(i)
        compact()
        save()
    }

    /** Close gaps from page [from] on: apps after a gap move back, the next page's first app fills the last spot. */
    private fun pullForward(from: Int) {
        for (i in from until pages.size) {
            if (i == 0 && orbitFirst) continue
            val items = pages[i].items.filter { it != EMPTY }.toMutableList()
            val cap = capacity(i)
            var j = i + 1
            while (items.size < cap && j < pages.size) {
                val next = pages[j].items.filter { it != EMPTY }
                if (next.isEmpty()) { j++; continue }
                items.add(next.first())
                pages[j] = pages[j].copy(items = next.drop(1))
            }
            pages[i] = pages[i].copy(items = items)
        }
    }

    private fun compact() {
        val keep = pages.map { it.copy(items = it.items.trimEmpty()) }
            .filterIndexed { i, p -> i == 0 || p.items.isNotEmpty() || p.widgets.isNotEmpty() }
        pages.clear(); pages.addAll(keep)
        if (pages.isEmpty()) pages.add(Page())
    }

    /** Remove a key from wherever it is (dock, pages, folders). */
    fun detach(key: String, source: Source) {
        when (source) {
            is Source.Dock -> dock.remove(key)
            is Source.OnPage -> if (source.page in pages.indices) {
                pages[source.page] = pages[source.page].copy(items = pages[source.page].items.gapOut(key))
            }
            is Source.InFolder -> folders[source.folder]?.let {
                folders[source.folder] = it.copy(apps = it.apps - key)
            }
            is Source.Library -> {
                // Dragging out of the App Library copies the app to home: take it off its old spot.
                prefs.edit().putStringSet("hidden_home", hiddenFromHome() - key).apply()
                if (key in dock) dock.remove(key)
                for (i in pages.indices) if (key in pages[i].items) pages[i] = pages[i].copy(items = pages[i].items.gapOut(key))
                for (id in folders.keys.toList()) folders[id]?.let { f -> if (key in f.apps) folders[id] = f.copy(apps = f.apps - key) }
            }
        }
    }

    fun moveToPage(key: String, source: Source, page: Int, index: Int) {
        detach(key, source)
        placeAt(page, index, key)
        cleanupFolders(); compact(); save()
    }

    fun moveToDock(key: String, source: Source, index: Int): Boolean {
        if (source !is Source.Dock && dock.size >= 5) return false
        detach(key, source)
        dock.add(index.coerceIn(0, dock.size), key)
        cleanupFolders(); compact(); save()
        return true
    }

    /** Drop an app onto another app (new folder) or onto a folder (add to it). */
    fun dropOnto(key: String, source: Source, page: Int, target: String) {
        if (isFolder(key) || key == target) return
        if (isFolder(target)) {
            detach(key, source)
            val f = folders[target] ?: return
            folders[target] = f.copy(apps = f.apps + key)
        } else {
            val idx = pages.getOrNull(page)?.items?.indexOf(target) ?: return
            if (idx < 0) return
            detach(key, source)
            val id = "folder:" + System.currentTimeMillis()
            folders[id] = Folder(suggestFolderName(target, key), listOf(target, key))
            val list = pages[page].items.toMutableList()
            val at = list.indexOf(target)
            if (at >= 0) list[at] = id
            pages[page] = pages[page].copy(items = list)
        }
        cleanupFolders(); compact(); save()
    }

    /** Add apps to a folder from its Add apps picker. */
    fun addToFolder(id: String, keys: Collection<String>) {
        val f = folders[id] ?: return
        val add = keys.filter { it !in f.apps && !isFolder(it) }
        if (add.isEmpty()) return
        folders[id] = f.copy(apps = f.apps + add)
        save()
    }

    fun renameFolder(id: String, name: String) {
        folders[id]?.let { folders[id] = it.copy(name = name); save() }
    }

    /** Folders with 0 apps disappear; folders with 1 app turn back into that app. */
    private fun cleanupFolders() {
        for (id in folders.keys.toList()) {
            val f = folders[id] ?: continue
            if (f.apps.size >= 2) continue
            val replacement = f.apps.firstOrNull()
            folders.remove(id)
            for (i in pages.indices) {
                val items = pages[i].items
                val at = items.indexOf(id)
                if (at >= 0) {
                    val list = items.toMutableList()
                    list[at] = replacement ?: EMPTY
                    pages[i] = pages[i].copy(items = list)
                }
            }
            val d = dock.indexOf(id)
            if (d >= 0) { if (replacement != null) dock[d] = replacement else dock.removeAt(d) }
        }
    }

    private fun suggestFolderName(a: String, b: String): String {
        val ca = apps[a]?.let { categoryOf(it) }
        val cb = apps[b]?.let { categoryOf(it) }
        return if (ca != null && ca == cb && ca != "More") ca else "Folder"
    }

    fun addToHome(key: String) {
        prefs.edit().putStringSet("hidden_home", hiddenFromHome() - key).apply()
        if (key in placedApps()) return
        append(key); save()
    }

    fun removeFromHome(key: String) {
        if (!isFolder(key)) prefs.edit().putStringSet("hidden_home", hiddenFromHome() + key).apply()
        dock.remove(key)
        // bitDroid: the gap closes up: later apps (also from the next pages) slide back to fill it
        val from = pages.indexOfFirst { key in it.items }
        for (i in pages.indices) pages[i] = pages[i].copy(items = pages[i].items.gapOut(key))
        if (from >= 0) pullForward(from)
        // removing a folder puts its apps back on the home screen
        folders.remove(key)?.apps?.forEach { append(it) }
        compact(); save()
    }

    fun toggleDock(key: String) {
        if (key in dock) {
            dock.remove(key); append(key)
        } else if (dock.size < 5) {
            for (i in pages.indices) pages[i] = pages[i].copy(items = pages[i].items.gapOut(key))
            dock.add(key)
        }
        compact(); save()
    }

    fun setPageItems(page: Int, items: List<String>) {
        if (page in pages.indices) { pages[page] = pages[page].copy(items = items); save() }
    }

    // ---- widgets ----
    /** Add a widget [spanX]×[spanY] cells at the first free spot, starting on [page]. */
    fun addWidget(page: Int, id: Int, spanY: Int, spanX: Int = columns) {
        val sx = spanX.coerceIn(1, columns)
        var p = page.coerceAtLeast(0)
        while (true) {
            ensurePage(p)
            val sy = spanY.coerceIn(1, iconRows(p))
            val spot = findSpot(p, sx, sy)
            if (spot != null) {
                pages[p] = pages[p].copy(widgets = pages[p].widgets + WidgetItem(id, spot.first, spot.second, sx, sy))
                spill(p); save(); return
            }
            p++
        }
    }

    fun removeWidget(id: Int): Boolean {
        for (i in pages.indices) {
            if (pages[i].widgets.any { it.id == id }) {
                pages[i] = pages[i].copy(widgets = pages[i].widgets.filter { it.id != id })
                if (id >= 0) onWidgetRemoved?.invoke(id)
                compact(); save(); return true
            }
        }
        return false
    }

    /** Set by the activity so removed widgets are also released from the widget host. */
    var onWidgetRemoved: ((Int) -> Unit)? = null

    fun ensurePage(i: Int) { while (pages.size <= i) pages.add(Page()) }
    fun tidy() { cleanupFolders(); compact(); save() }

    private fun findWidget(id: Int): Pair<Int, Int>? {
        for (p in pages.indices) {
            val i = pages[p].widgets.indexOfFirst { it.id == id }
            if (i >= 0) return p to i
        }
        return null
    }

    /**
     * Move and/or resize a widget on its page. Returns false (nothing changes) if the new spot
     * leaves the grid or overlaps another widget. Icons flow around it.
     */
    fun setWidgetRect(id: Int, col: Int, row: Int, spanX: Int, spanY: Int): Boolean {
        val (p, i) = findWidget(id) ?: return false
        if (!fits(p, col, row, spanX, spanY, exceptId = id)) return false
        val ws = pages[p].widgets.toMutableList()
        if (ws[i].col == col && ws[i].row == row && ws[i].spanX == spanX && ws[i].spanY == spanY) return true
        ws[i] = ws[i].copy(col = col, row = row, spanX = spanX, spanY = spanY)
        pages[p] = pages[p].copy(widgets = ws)
        spill(p); save()
        return true
    }

    /** Move a widget to the previous (-1) or next (+1) page, into the first spot it fits. */
    fun moveWidgetPage(id: Int, dir: Int) {
        val (p, i) = findWidget(id) ?: return
        val target = p + dir
        if (target < 0) return
        ensurePage(target)
        val w = pages[p].widgets[i]
        val sy = w.spanY.coerceAtMost(iconRows(target))
        val spot = findSpot(target, w.spanX, sy) ?: return
        pages[p] = pages[p].copy(widgets = pages[p].widgets.filter { it.id != id })
        pages[target] = pages[target].copy(widgets = pages[target].widgets + w.copy(col = spot.first, row = spot.second, spanY = sy))
        spill(target); compact(); save()
    }

    fun allWidgetIds(): List<Int> = pages.flatMap { p -> p.widgets.map { it.id } }

    fun resetLayout() {
        prefs.edit().remove("layout").remove("hidden_home").apply()
        prefs.edit().apply { prefs.all.keys.filter { it.startsWith("layout_style_") }.forEach { remove(it) } }.apply()
        dock.clear(); pages.clear(); folders.clear()
        syncLayout()
    }

    // ---- persistence ----
    private fun save() {
        val o = JSONObject()
        o.put("dock", JSONArray(dock.toList()))
        o.put("pages", JSONArray(pages.map { p ->
            JSONObject()
                .put("items", JSONArray(p.items))
                .put("widgets", JSONArray(p.widgets.map {
                    JSONObject().put("id", it.id).put("col", it.col).put("row", it.row).put("spanX", it.spanX).put("spanY", it.spanY)
                }))
        }))
        o.put("folders", JSONObject().apply {
            folders.forEach { (id, f) -> put(id, JSONObject().put("name", f.name).put("apps", JSONArray(f.apps))) }
        })
        prefs.edit().putString("layout", o.toString()).apply()
    }

    private fun restore() {
        restoreFrom(prefs.getString("layout", null) ?: return)
    }

    private fun restoreFrom(saved: String) {
        runCatching {
            val o = JSONObject(saved)
            o.optJSONArray("dock")?.let { d -> for (i in 0 until d.length()) dock.add(d.getString(i)) }
            o.optJSONObject("folders")?.let { fo ->
                fo.keys().forEach { id ->
                    val f = fo.getJSONObject(id)
                    val a = f.getJSONArray("apps")
                    folders[id] = Folder(f.optString("name", "Folder"), List(a.length()) { a.getString(it) })
                }
            }
            val p = o.getJSONArray("pages")
            for (i in 0 until p.length()) {
                val e = p.get(i)
                if (e is JSONArray) { // v0.1 format
                    pages.add(Page(items = List(e.length()) { e.getString(it) }))
                } else if (e is JSONObject) {
                    val it2 = e.getJSONArray("items")
                    val w = e.optJSONArray("widgets") ?: JSONArray()
                    pages.add(Page(
                        widgets = List(w.length()) {
                            val o2 = w.getJSONObject(it)
                            if (o2.has("spanX")) {
                                WidgetItem(o2.getInt("id"), o2.optInt("col"), o2.optInt("row"), o2.optInt("spanX", 4), o2.optInt("spanY", 2))
                            } else {
                                // older layouts: full or half width, stacked at the top (placed by fixWidgets)
                                val half = o2.optBoolean("half", false)
                                WidgetItem(o2.getInt("id"), 0, 0, if (half) (columns + 1) / 2 else columns, o2.optInt("rows", 2))
                            }
                        },
                        items = List(it2.length()) { it2.getString(it) },
                    ))
                }
            }
        }
    }

    // ---- categories ----
    private fun isSystemish(e: AppEntry): Boolean {
        val p = e.component.packageName
        return p.startsWith("com.android") || p.startsWith("org.lineageos") ||
            p.startsWith("com.google.android") || p.startsWith("org.driftvane")
    }

    fun categoryOf(e: AppEntry): String {
        val p = e.component.packageName.lowercase()
        val l = e.label.lowercase()
        fun has(vararg w: String) = w.any { p.contains(it) || l.contains(it) }
        return when {
            e.category == ApplicationInfo.CATEGORY_SOCIAL ||
                has("telegram", "hachigram", "whatsapp", "discord", "snapchat", "instagram", "messenger",
                    "signal", "twitter", "reddit", "tiktok", "messag", "mms") -> "Social"
            e.category == ApplicationInfo.CATEGORY_AUDIO ||
                has("music", "spotify", "alexlmp", "bitlmp", "soundcloud", "podcast", "audio", "radio") -> "Music"
            e.category == ApplicationInfo.CATEGORY_VIDEO || e.category == ApplicationInfo.CATEGORY_IMAGE ||
                has("youtube", "netflix", "video", "camera", "photo", "gallery", "twitch", "glimpse") -> "Photo & Video"
            e.category == ApplicationInfo.CATEGORY_GAME || has("game", "roblox", "minecraft") -> "Games"
            e.category == ApplicationInfo.CATEGORY_PRODUCTIVITY ||
                has("docs", "drive", "sheets", "slides", "office", "notes", "calendar", "mail", "gmail",
                    "zoom", "classroom", "notion", "files") -> "Productivity"
            e.category == ApplicationInfo.CATEGORY_MAPS || e.category == ApplicationInfo.CATEGORY_NEWS ||
                has("maps", "uber", "news", "weather") -> "Travel & News"
            has("chrome", "browser", "jelly", "firefox", "brave") -> "Browsers"
            has("bank", "pay", "wallet", "cash", "venmo", "shop", "amazon") -> "Money & Shopping"
            isSystemish(e) -> "Utilities"
            else -> "More"
        }
    }

    fun categories(): List<Pair<String, List<AppEntry>>> {
        val order = listOf("Social", "Music", "Photo & Video", "Games", "Productivity", "Browsers",
            "Money & Shopping", "Travel & News", "More", "Utilities")
        return visibleApps().sortedBy { it.label.lowercase() }.groupBy(::categoryOf).toList()
            .sortedBy { order.indexOf(it.first).let { i -> if (i < 0) 99 else i } }
    }
}
