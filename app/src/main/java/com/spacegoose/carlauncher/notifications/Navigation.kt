package com.spacegoose.carlauncher.notifications

import android.graphics.Bitmap

/** The navigation app's current instruction, read from its ongoing notification. */
data class NavInstruction(
    val packageName: String,
    val appLabel: String,
    /** "0.3 mi", or null when the app didn't give a distance. */
    val distance: String?,
    /** "Turn left onto Main St". */
    val instruction: String,
    /** "12 min · 5.2 mi · 6:42 PM ETA", or null. */
    val eta: String?,
    /** The app's turn arrow, when it sends one. */
    val arrow: Bitmap?,
)

/**
 * Turn-by-turn apps (Google Maps, Waze and others) keep an ongoing notification with the next turn while
 * navigating. The fields are used differently by each app, so [parse] works out which line is the distance,
 * which the instruction and which the arrival estimate. Pure, for unit tests.
 */
object Navigation {
    val KNOWN_APPS = setOf(
        "com.google.android.apps.maps",
        "com.waze",
        "com.here.app.maps",
        "com.sygic.aura",
        "net.osmand",
        "net.osmand.plus",
        "app.organicmaps",
        "com.mapquest.android.ace",
    )

    /** Whether a notification is a live navigation instruction. */
    fun isNavigation(packageName: String, category: String?, ongoing: Boolean): Boolean =
        category == android.app.Notification.CATEGORY_NAVIGATION || (ongoing && packageName in KNOWN_APPS)

    private val distanceOnly = Regex("""^(?:in\s+)?(\d+(?:[.,]\d+)?\s?(?:ft|feet|yd|mi|miles?|m|km|meters?|metres?))$""", RegexOption.IGNORE_CASE)
    private val leadingDistance = Regex("""^(?:in\s+)?(\d+(?:[.,]\d+)?\s?(?:ft|feet|yd|mi|miles?|m|km|meters?|metres?))\s*[,·:-]?\s+(.+)$""", RegexOption.IGNORE_CASE)
    private val trailingDistance = Regex("""^(.+?)\s+in\s+(\d+(?:[.,]\d+)?\s?(?:ft|feet|yd|mi|miles?|m|km|meters?|metres?))$""", RegexOption.IGNORE_CASE)
    private val etaLike = Regex("""\bETA\b|arriv|\b\d{1,2}:\d{2}\b|\d+\s?(?:min|hr|h)\b""", RegexOption.IGNORE_CASE)

    data class Parsed(val distance: String?, val instruction: String, val eta: String?)

    /** Sorts [title], [text] and [subText] into distance, instruction and arrival. Null when there's no instruction. */
    fun parse(title: String?, text: String?, subText: String?): Parsed? {
        val lines = listOfNotNull(title, text, subText).map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.isEmpty()) return null
        var distance: String? = null
        var instruction: String? = null
        var eta: String? = null
        for (line in lines) {
            val only = distanceOnly.matchEntire(line)
            if (only != null) {
                if (distance == null) distance = only.groupValues[1]
                continue
            }
            if (instruction == null) {
                val lead = leadingDistance.matchEntire(line)
                if (lead != null) {
                    if (distance == null) distance = lead.groupValues[1]
                    instruction = lead.groupValues[2]
                    continue
                }
                val trail = trailingDistance.matchEntire(line)
                if (trail != null) {
                    instruction = trail.groupValues[1]
                    if (distance == null) distance = trail.groupValues[2]
                    continue
                }
            }
            if (eta == null && etaLike.containsMatchIn(line)) {
                eta = line
                continue
            }
            if (instruction == null) instruction = line else if (eta == null) eta = line
        }
        val step = instruction ?: return distance?.let { Parsed(null, it, eta) }
        return Parsed(distance, step, eta)
    }
}
