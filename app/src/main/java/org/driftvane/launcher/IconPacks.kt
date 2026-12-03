package org.driftvane.launcher

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Resources
import android.graphics.drawable.Drawable
import android.util.Xml

/*
 * bitDroid: third-party icon-pack support. Finds installed icon packs (the apps that register as
 * ADW / Nova / GO themes), reads their appfilter.xml, and maps each app's component to the pack's
 * drawable. Picked in Home settings; "None" uses the app's own icon as before.
 */
object IconPacks {

    data class Pack(val pkg: String, val label: String)

    private val INTENTS = listOf(
        "org.adw.launcher.THEMES", "com.gau.go.launcherex.theme",
        "com.novalauncher.THEME", "com.anddoes.launcher.THEME", "app.lawnchair.icons.THEMED_ICON",
    )

    /** Every icon pack installed on the phone. */
    fun installed(ctx: Context): List<Pack> {
        val pm = ctx.packageManager
        val found = LinkedHashMap<String, Pack>()
        for (action in INTENTS) {
            val intent = android.content.Intent(action)
            val list = runCatching { pm.queryIntentActivities(intent, 0) }.getOrDefault(emptyList())
            for (ri in list) {
                val pkg = ri.activityInfo.packageName
                if (pkg !in found) found[pkg] = Pack(pkg, ri.loadLabel(pm).toString())
            }
        }
        return found.values.sortedBy { it.label.lowercase() }
    }

    // one parsed pack kept in memory: component -> drawable name
    private var cachedPkg: String? = null
    private var cachedMap: Map<String, String> = emptyMap()
    private var cachedRes: Resources? = null

    @Synchronized
    private fun load(ctx: Context, pkg: String) {
        if (cachedPkg == pkg) return
        val pm = ctx.packageManager
        val res = runCatching { pm.getResourcesForApplication(pkg) }.getOrNull()
        val map = HashMap<String, String>()
        if (res != null) {
            val parser = runCatching {
                val id = res.getIdentifier("appfilter", "xml", pkg)
                if (id != 0) res.getXml(id) else {
                    // some packs ship it as a raw asset
                    val ins = res.assets.open("appfilter.xml")
                    Xml.newPullParser().apply { setInput(ins, "utf-8") }
                }
            }.getOrNull()
            if (parser != null) runCatching {
                var ev = parser.eventType
                while (ev != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
                    if (ev == org.xmlpull.v1.XmlPullParser.START_TAG && parser.name == "item") {
                        val comp = parser.getAttributeValue(null, "component")
                        val draw = parser.getAttributeValue(null, "drawable")
                        if (comp != null && draw != null && comp.startsWith("ComponentInfo{")) {
                            val inner = comp.substring(14, comp.length - 1) // pkg/cls
                            map[inner] = draw
                        }
                    }
                    ev = parser.next()
                }
            }
        }
        cachedPkg = pkg; cachedMap = map; cachedRes = res
    }

    /** The pack's icon for [component], or null if the pack has none (fall back to the app icon). */
    fun iconFor(ctx: Context, pkg: String, component: ComponentName): Drawable? {
        if (pkg.isEmpty()) return null
        load(ctx, pkg)
        val res = cachedRes ?: return null
        val name = cachedMap[component.flattenToShortString()] ?: cachedMap["${component.packageName}/${component.className}"]
            ?: return null
        val id = runCatching { res.getIdentifier(name, "drawable", pkg) }.getOrDefault(0)
        if (id == 0) return null
        return runCatching { res.getDrawable(id, null) }.getOrNull()
    }
}
