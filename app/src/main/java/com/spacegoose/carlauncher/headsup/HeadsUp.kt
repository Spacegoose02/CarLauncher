package com.spacegoose.carlauncher.headsup

import com.spacegoose.carlauncher.integrations.sports.GameState
import com.spacegoose.carlauncher.notifications.IncomingMessage
import com.spacegoose.carlauncher.notifications.Messages
import com.spacegoose.carlauncher.integrations.sports.TeamScore
import com.spacegoose.carlauncher.integrations.weather.WeatherNow
import com.spacegoose.carlauncher.vehicle.obd.DtcKind
import com.spacegoose.carlauncher.vehicle.obd.TroubleCodeReport
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

enum class HeadsUpKind { CHECK_ENGINE, MESSAGE, WEATHER_ALERT, RAIN, LIVE_SCORE, DRIVE_TIME }

/** One chip on the heads-up strip: a glance-sized fact that matters right now. */
data class HeadsUpItem(
    val kind: HeadsUpKind,
    val emoji: String,
    val title: String,
    val detail: String,
    /** Shown in a warning colour. */
    val urgent: Boolean = false,
    /** Stable id, so chips animate in and out on their own. */
    val id: String = "$kind:$title",
    /** What a tap acts on: for a message, its notification key. */
    val ref: String? = null,
)

/**
 * Picks what the heads-up strip shows, most important first: the check engine light, weather alerts, rain on the way, games
 * your teams are playing right now, then drive times home and to work. Nothing relevant, nothing shown.
 */
object HeadsUp {
    const val MAX_ITEMS = 4

    /** Drive times older than this are dropped rather than shown stale. */
    const val DRIVE_TIME_FRESH_MS = 15 * 60_000L

    fun pick(
        weather: WeatherNow?,
        scores: List<TeamScore>,
        driveTimes: List<DriveTime>,
        now: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
        use24h: Boolean = false,
        engine: TroubleCodeReport? = null,
        messages: List<IncomingMessage> = emptyList(),
    ): List<HeadsUpItem> {
        val items = mutableListOf<HeadsUpItem>()
        checkEngine(engine)?.let { items += it }
        Messages.forDisplay(messages, now).forEach { m ->
            items += HeadsUpItem(
                HeadsUpKind.MESSAGE, "💬", m.sender, m.text,
                id = "${HeadsUpKind.MESSAGE}:${m.key}", ref = m.key,
            )
        }
        if (weather != null) {
            if (weather.hasAlert && weather.alert.isNotBlank()) {
                items += HeadsUpItem(HeadsUpKind.WEATHER_ALERT, "⚠️", "Weather alert", weather.alert.trim(), urgent = true)
            }
            val soon = weather.rainSoon.trim()
            if (soon.isNotEmpty()) {
                items += HeadsUpItem(HeadsUpKind.RAIN, rainEmoji(weather.icon), soon, weather.rainText.trim().ifEmpty { weather.place })
            }
        }
        scores.filter { it.state == GameState.LIVE }.forEach { s ->
            items += HeadsUpItem(
                HeadsUpKind.LIVE_SCORE, "🏟️",
                s.scoreline.ifBlank { s.abbreviation ?: s.name },
                s.detail.ifBlank { "Live" },
                id = "${HeadsUpKind.LIVE_SCORE}:${s.key}",
            )
        }
        val clock = DateTimeFormatter.ofPattern(if (use24h) "HH:mm" else "h:mm a")
        driveTimes.filter { now - it.fetchedAt < DRIVE_TIME_FRESH_MS }.sortedBy { it.place.ordinal }.forEach { d ->
            val arrive = Instant.ofEpochMilli(now + (d.seconds * 1000).toLong()).atZone(zone).format(clock)
            items += HeadsUpItem(
                HeadsUpKind.DRIVE_TIME, d.place.emoji,
                "${d.place.label} ${d.minutes} min",
                "Arrive $arrive",
                id = "${HeadsUpKind.DRIVE_TIME}:${d.place}",
            )
        }
        return items.take(MAX_ITEMS)
    }

    /** A chip when the check engine light is on or the car has stored codes; pending codes alone stay quiet. */
    fun checkEngine(report: TroubleCodeReport?): HeadsUpItem? {
        if (report == null) return null
        val stored = report.codes.filter { DtcKind.STORED in it.kinds }
        if (!report.checkEngine && stored.isEmpty()) return null
        val first = stored.firstOrNull() ?: report.codes.firstOrNull()
        val detail = when {
            first == null -> report.monitor?.storedCount?.takeIf { it > 0 }?.let { if (it == 1) "1 code" else "$it codes" } ?: "Tap to see why"
            stored.size > 1 -> "${first.code} and ${stored.size - 1} more"
            else -> "${first.code} · ${first.info.summary}"
        }
        return HeadsUpItem(HeadsUpKind.CHECK_ENGINE, "🔧", "Check engine", detail, urgent = true, id = HeadsUpKind.CHECK_ENGINE.name)
    }

    private fun rainEmoji(icon: String) = when (icon) {
        "snow" -> "❄️"
        "sleet" -> "🌨️"
        "thunder" -> "⛈️"
        else -> "🌧️"
    }
}
