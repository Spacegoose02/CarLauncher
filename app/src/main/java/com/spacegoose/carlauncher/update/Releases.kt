package com.spacegoose.carlauncher.update

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull

/** The APK attached to a release. [sha256] is GitHub's own digest of the file (lower-case hex), when it gives one. */
data class ApkAsset(val name: String, val url: String, val size: Long, val sha256: String?)

/** A published release, as far as the updater cares. */
data class Release(
    val version: String,
    val title: String,
    val notes: String,
    val pageUrl: String,
    val apk: ApkAsset?,
)

/**
 * Reading GitHub's "latest release" answer and comparing versions. Pure, so it can be unit tested.
 * The release workflow names the APKs CarLauncher-v1.2.3.apk (release build) and CarLauncher-v1.2.3-debug.apk.
 */
object Releases {
    /** Where releases are published. */
    const val REPO = "Spacegoose02/carlauncher"
    const val LATEST_URL = "https://api.github.com/repos/$REPO/releases/latest"

    private val json = Json { ignoreUnknownKeys = true }

    fun parseLatest(text: String): Release? {
        val root = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull() ?: return null
        fun str(o: JsonObject, k: String) = (o[k] as? JsonPrimitive)?.takeIf { it.isString }?.content
        if ((root["draft"] as? JsonPrimitive)?.booleanOrNull == true) return null
        if ((root["prerelease"] as? JsonPrimitive)?.booleanOrNull == true) return null
        val tag = str(root, "tag_name") ?: return null
        val version = tag.removePrefix("v").removePrefix("V")
        if (parseVersion(version) == null) return null
        val assets = (root["assets"] as? JsonArray).orEmpty().mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val name = str(o, "name") ?: return@mapNotNull null
            val url = str(o, "browser_download_url") ?: return@mapNotNull null
            if (!url.startsWith("https://")) return@mapNotNull null
            val size = (o["size"] as? JsonPrimitive)?.longOrNull ?: 0L
            val digest = str(o, "digest")
                ?.takeIf { it.startsWith("sha256:", ignoreCase = true) }
                ?.substringAfter(':')
                ?.lowercase()
                ?.takeIf { it.length == 64 && it.all { c -> c in '0'..'9' || c in 'a'..'f' } }
            ApkAsset(name, url, size, digest)
        }
        return Release(
            version = version,
            title = str(root, "name")?.takeIf { it.isNotBlank() } ?: "Car Launcher $version",
            notes = str(root, "body").orEmpty().trim(),
            pageUrl = str(root, "html_url") ?: "https://github.com/$REPO/releases/tag/$tag",
            apk = pickApk(assets),
        )
    }

    /** The release build's APK: an .apk that isn't the debug one; the debug one only if it's all there is. */
    fun pickApk(assets: List<ApkAsset>): ApkAsset? {
        val apks = assets.filter { it.name.endsWith(".apk", ignoreCase = true) }
        return apks.firstOrNull { !it.name.contains("debug", ignoreCase = true) } ?: apks.firstOrNull()
    }

    /** "1.2.3" (or "v1.2", "1.2.3-beta") as numbers; null when it isn't a version. */
    fun parseVersion(text: String): List<Int>? {
        val core = text.trim().removePrefix("v").substringBefore('-').substringBefore('+')
        val parts = core.split('.')
        if (parts.isEmpty() || parts.size > 4) return null
        return parts.map { it.toIntOrNull()?.takeIf { n -> n >= 0 } ?: return null }
    }

    /** True when [remote] is a later version than [local]. A local version that can't be read counts as older. */
    fun isNewer(remote: String, local: String): Boolean {
        val r = parseVersion(remote) ?: return false
        val l = parseVersion(local) ?: return true
        for (i in 0 until maxOf(r.size, l.size)) {
            val a = r.getOrElse(i) { 0 }
            val b = l.getOrElse(i) { 0 }
            if (a != b) return a > b
        }
        return false
    }

    /** Release notes trimmed for the car's screen: markdown headings and links made plain, and kept short. */
    fun plainNotes(notes: String, maxLines: Int = 12): String {
        val lines = notes.lines()
            .map { line ->
                line.trim()
                    .replace(Regex("^#+\\s*"), "")
                    .replace(Regex("\\[([^\\]]+)]\\([^)]*\\)"), "$1")
                    .replace(Regex("^[*-]\\s+"), "• ")
                    .replace("**", "")
            }
            .filter { it.isNotBlank() }
        return if (lines.size <= maxLines) lines.joinToString("\n")
        else (lines.take(maxLines) + "…").joinToString("\n")
    }
}
