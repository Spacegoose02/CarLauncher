package com.spacegoose.carlauncher.apps

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Resources
import android.graphics.drawable.Drawable
import android.util.DisplayMetrics
import androidx.core.content.res.ResourcesCompat
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory

data class IconPackInfo(val packageName: String, val label: String)

/** Icon packs in the ADW / Nova format, which almost every pack on the Play Store ships. */
object IconPacks {
    /** The intents icon packs answer to; any one is enough. */
    val ACTIONS = listOf(
        "org.adw.launcher.THEMES",
        "com.novalauncher.THEME",
        "com.teslacoilsw.launcher.THEME",
        "com.gau.go.launcherex.theme",
    )

    fun installed(context: Context): List<IconPackInfo> {
        val pm = context.packageManager
        return ACTIONS.flatMap { action ->
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(Intent(action), 0)
        }
            .map { it.activityInfo.applicationInfo }
            .distinctBy { it.packageName }
            .map { IconPackInfo(it.packageName, pm.getApplicationLabel(it).toString()) }
            .sortedBy { it.label.lowercase() }
    }

    /**
     * An appfilter entry's component, "ComponentInfo{com.app/com.app.Main}", as "com.app/com.app.Main", with a
     * short class name (".Main") spelled out. Null for anything else (some packs list malformed entries).
     */
    fun normalize(raw: String): String? {
        val inner = raw.trim().removePrefix("ComponentInfo{").removeSuffix("}")
        val slash = inner.indexOf('/')
        if (slash <= 0 || slash == inner.lastIndex) return null
        val pkg = inner.substring(0, slash)
        val cls = inner.substring(slash + 1).let { if (it.startsWith(".")) pkg + it else it }
        return "$pkg/$cls"
    }

    fun key(component: ComponentName): String = "${component.packageName}/${component.className}"
}

/** One installed icon pack: which drawable it has for which app. */
class IconPack(context: Context, val packageName: String) {
    private val res: Resources = context.packageManager.getResourcesForApplication(packageName)
    private val drawables: Map<String, String> = readAppFilter()

    val size: Int get() = drawables.size

    /** The pack's icon for [component], or null when the pack doesn't theme that app. */
    @SuppressLint("DiscouragedApi") // Icon packs are only reachable by name.
    fun icon(component: ComponentName): Drawable? {
        val name = drawables[IconPacks.key(component)] ?: return null
        val id = res.getIdentifier(name, "drawable", packageName).takeIf { it != 0 } ?: return null
        return runCatching { ResourcesCompat.getDrawableForDensity(res, id, DisplayMetrics.DENSITY_XXHIGH, null) }.getOrNull()
    }

    @SuppressLint("DiscouragedApi")
    private fun readAppFilter(): Map<String, String> {
        // Usually res/xml/appfilter.xml, sometimes only assets/appfilter.xml.
        val id = res.getIdentifier("appfilter", "xml", packageName)
        val parser: XmlPullParser = if (id != 0) {
            res.getXml(id)
        } else {
            val stream = runCatching { res.assets.open("appfilter.xml") }.getOrNull() ?: return emptyMap()
            XmlPullParserFactory.newInstance().newPullParser().apply { setInput(stream, "UTF-8") }
        }
        val out = HashMap<String, String>()
        runCatching {
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG && parser.name == "item") {
                    val component = parser.getAttributeValue(null, "component")?.let(IconPacks::normalize)
                    val drawable = parser.getAttributeValue(null, "drawable")
                    if (component != null && !drawable.isNullOrBlank()) out.putIfAbsent(component, drawable)
                }
                event = parser.next()
            }
        }
        return out
    }
}
