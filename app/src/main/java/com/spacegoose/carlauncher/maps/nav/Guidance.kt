package com.spacegoose.carlauncher.maps.nav

import com.spacegoose.carlauncher.vehicle.GeoPoint
import com.spacegoose.carlauncher.vehicle.SpeedUnit
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** The kind of arrow drawn for a maneuver. */
enum class TurnIcon {
    STRAIGHT, SLIGHT_LEFT, LEFT, SHARP_LEFT, SLIGHT_RIGHT, RIGHT, SHARP_RIGHT, UTURN_LEFT, UTURN_RIGHT,
    MERGE, FORK_LEFT, FORK_RIGHT, RAMP_LEFT, RAMP_RIGHT, ROUNDABOUT_LEFT, ROUNDABOUT_RIGHT, ARRIVE, DEPART,
}

/** Words and arrows for maneuvers. */
object Instructions {
    private val compass = listOf("north", "northeast", "east", "southeast", "south", "southwest", "west", "northwest")

    fun icon(m: Maneuver, driveOnLeft: Boolean = false): TurnIcon {
        val mod = m.modifier.orEmpty()
        val left = mod.contains("left")
        return when (m.type) {
            "arrive" -> TurnIcon.ARRIVE
            "depart" -> TurnIcon.DEPART
            "merge" -> TurnIcon.MERGE
            "fork" -> if (left) TurnIcon.FORK_LEFT else TurnIcon.FORK_RIGHT
            "on ramp", "off ramp" -> if (left) TurnIcon.RAMP_LEFT else TurnIcon.RAMP_RIGHT
            "roundabout", "rotary", "roundabout turn", "exit roundabout", "exit rotary" ->
                if (driveOnLeft) TurnIcon.ROUNDABOUT_LEFT else TurnIcon.ROUNDABOUT_RIGHT
            else -> when (mod) {
                "uturn" -> if (driveOnLeft) TurnIcon.UTURN_RIGHT else TurnIcon.UTURN_LEFT
                "sharp left" -> TurnIcon.SHARP_LEFT
                "left" -> TurnIcon.LEFT
                "slight left" -> TurnIcon.SLIGHT_LEFT
                "sharp right" -> TurnIcon.SHARP_RIGHT
                "right" -> TurnIcon.RIGHT
                "slight right" -> TurnIcon.SLIGHT_RIGHT
                else -> TurnIcon.STRAIGHT
            }
        }
    }

    private fun ordinal(n: Int): String = when (n) {
        1 -> "1st"; 2 -> "2nd"; 3 -> "3rd"
        else -> "${n}th"
    }

    private fun turnVerb(mod: String?): String = when (mod) {
        "uturn" -> "Make a U-turn"
        "sharp left" -> "Turn sharp left"
        "left" -> "Turn left"
        "slight left" -> "Bear left"
        "sharp right" -> "Turn sharp right"
        "right" -> "Turn right"
        "slight right" -> "Bear right"
        "straight" -> "Go straight"
        else -> "Continue"
    }

    private fun side(mod: String?): String? = when {
        mod == null -> null
        mod.contains("left") -> "left"
        mod.contains("right") -> "right"
        else -> null
    }

    /** " onto Main Street", " towards Boston", or "". */
    private fun onto(m: Maneuver, word: String = "onto"): String = when {
        m.roadLabel.isNotBlank() -> " $word ${m.roadLabel}"
        m.destinations.isNotBlank() -> " towards ${m.destinations.substringAfter(": ")}"
        else -> ""
    }

    /** What to do, e.g. "Turn left onto Main Street". [destination] names the place when arriving. */
    fun text(m: Maneuver, destination: String = ""): String {
        val mod = m.modifier
        return when (m.type) {
            "depart" -> {
                val dir = compass[(((m.bearingAfter + 22.5) % 360) / 45).toInt().coerceIn(0, 7)]
                "Head $dir" + onto(m, "on")
            }
            "arrive" -> {
                val where = destination.ifBlank { "your destination" }
                when (side(mod)) {
                    "left" -> "Arrive at $where, on the left"
                    "right" -> "Arrive at $where, on the right"
                    else -> "Arrive at $where"
                }
            }
            "new name" -> "Continue" + onto(m)
            "continue" -> if (mod == null || mod == "straight") "Continue" + onto(m) else turnVerb(mod) + onto(m, "to stay on")
            "merge" -> (side(mod)?.let { "Merge $it" } ?: "Merge") + onto(m)
            "on ramp" -> (side(mod)?.let { "Take the ramp on the $it" } ?: "Take the ramp") + onto(m)
            "off ramp" -> {
                val exit = if (m.exitRef.isNotBlank()) "Take exit ${m.exitRef.substringBefore(';')}" else
                    side(mod)?.let { "Take the exit on the $it" } ?: "Take the exit"
                exit + onto(m)
            }
            "fork" -> (side(mod)?.let { "Keep $it at the fork" } ?: "Keep straight at the fork") + onto(m)
            "end of road" -> "At the end of the road, " + turnVerb(mod).replaceFirstChar { it.lowercase() } + onto(m)
            "roundabout", "rotary" -> {
                val exit = m.exit
                if (exit != null) "At the roundabout, take the ${ordinal(exit)} exit" + onto(m)
                else "Enter the roundabout" + onto(m)
            }
            "roundabout turn" -> "At the roundabout, " + turnVerb(mod).replaceFirstChar { it.lowercase() } + onto(m)
            "exit roundabout", "exit rotary" -> "Exit the roundabout" + onto(m)
            else -> turnVerb(mod) + onto(m)
        }
    }

    /** A distance the way it is said out loud: "500 feet", "a quarter mile", "300 meters", "1.5 kilometers". */
    fun spokenDistance(meters: Double, unit: SpeedUnit): String = when (unit) {
        SpeedUnit.MPH -> {
            val feet = meters * 3.28084
            val miles = meters / 1609.344
            when {
                feet < 1000 -> "${((feet / 100).roundToInt() * 100).coerceAtLeast(100)} feet"
                miles < 0.375 -> "a quarter mile"
                miles < 0.625 -> "half a mile"
                miles < 0.875 -> "three quarters of a mile"
                miles < 1.25 -> "1 mile"
                miles < 10 -> "${"%.1f".format(miles).removeSuffix(".0")} miles"
                else -> "${miles.roundToInt()} miles"
            }
        }
        SpeedUnit.KMH -> when {
            meters < 1000 -> "${((meters / 50).roundToInt() * 50).coerceAtLeast(50)} meters"
            meters < 1250 -> "1 kilometer"
            meters < 10_000 -> "${"%.1f".format(meters / 1000).removeSuffix(".0")} kilometers"
            else -> "${(meters / 1000).roundToInt()} kilometers"
        }
    }

    /** "12 minutes", "1 hour 5 minutes". */
    fun spokenDuration(seconds: Double): String {
        val minutes = max(1, (seconds / 60).roundToInt())
        val h = minutes / 60
        val m = minutes % 60
        fun plural(n: Int, word: String) = if (n == 1) "1 $word" else "$n ${word}s"
        return when {
            h == 0 -> plural(m, "minute")
            m == 0 -> plural(h, "hour")
            else -> plural(h, "hour") + " " + plural(m, "minute")
        }
    }

    /** "12 min", "1 h 5 min". */
    fun formatDuration(seconds: Double): String {
        val minutes = max(1, (seconds / 60).roundToInt())
        return if (minutes < 60) "$minutes min" else "${minutes / 60} h ${minutes % 60} min"
    }
}

/** Where the car is along a route. */
data class RouteProgress(
    /** Metres driven along the route line. */
    val along: Double,
    /** How far the car is from the route line. */
    val offRouteMeters: Double,
    /** Index of the maneuver coming up next. */
    val nextIndex: Int,
    val metersToNext: Double,
    val metersLeft: Double,
    val secondsLeft: Double,
    /** Index of the route point the car is past, for drawing only the part still to drive. */
    val pointIndex: Int,
    /** The car's position snapped onto the route. */
    val snapped: GeoPoint,
)

/**
 * Follows the car along a route: snaps each GPS fix onto the route line, works out the next maneuver and
 * the distance to it, and notices when the car has left the route.
 */
class RouteTracker(val route: Route) {
    private var lastSegment = 0
    private var offSince: Long? = null

    /** Further than this from the line counts as off the route. */
    var offRouteMeters = 45.0
    /** ...for this long, so one bad GPS fix doesn't reroute. */
    var offRouteMillis = 4_000L

    fun update(p: GeoPoint): RouteProgress {
        val pts = route.points
        val along = route.pointAlong
        // Look near where the car last was first, so a route that comes back past itself doesn't jump ahead.
        val windowStart = (lastSegment - 5).coerceAtLeast(0)
        val windowEnd = (lastSegment + 400).coerceAtMost(pts.size - 1)
        var best = nearest(p, windowStart, windowEnd)
        if (best.dist > offRouteMeters) {
            val all = nearest(p, 0, pts.size - 1)
            if (all.dist < best.dist - 10) best = all
        }
        lastSegment = best.segment
        val a = along[best.segment] + best.t * (along.getOrElse(best.segment + 1) { along[best.segment] } - along[best.segment])
        val maneuverAlong = route.maneuverAlong
        // The next maneuver is the first one still ahead (a few metres of slack: the car is at it, not past it).
        var next = maneuverAlong.indexOfFirst { it > a + 5 }
        if (next < 0) next = route.maneuvers.lastIndex
        val toNext = (maneuverAlong[next] - a).coerceAtLeast(0.0)
        val left = (route.length - a).coerceAtLeast(0.0)
        // Time left: the rest of the current step in proportion, then every later step.
        val stepStart = maneuverAlong.getOrElse(next - 1) { 0.0 }
        val stepLen = (maneuverAlong[next] - stepStart).coerceAtLeast(1.0)
        val currentStepSeconds = route.maneuvers.getOrNull(next - 1)?.duration ?: 0.0
        var seconds = currentStepSeconds * (toNext / stepLen).coerceIn(0.0, 1.0)
        for (i in next until route.maneuvers.size) seconds += route.maneuvers[i].duration
        return RouteProgress(
            along = a,
            offRouteMeters = best.dist,
            nextIndex = next,
            metersToNext = toNext,
            metersLeft = left,
            secondsLeft = seconds,
            pointIndex = best.segment,
            snapped = best.point,
        )
    }

    /** True once the car has been off the route long enough to look for a new one. */
    fun isOffRoute(progress: RouteProgress, nowMillis: Long): Boolean {
        if (progress.offRouteMeters <= offRouteMeters) {
            offSince = null
            return false
        }
        val since = offSince ?: nowMillis.also { offSince = it }
        return nowMillis - since >= offRouteMillis
    }

    private class Hit(val segment: Int, val t: Double, val dist: Double, val point: GeoPoint)

    private fun nearest(p: GeoPoint, from: Int, to: Int): Hit {
        val pts = route.points
        val kx = 111_320.0 * cos(Math.toRadians(p.lat))
        val ky = 110_540.0
        var best = Hit(from, 0.0, Double.MAX_VALUE, pts[from])
        for (i in from until max(from + 1, to)) {
            if (i + 1 >= pts.size) break
            val a = pts[i]
            val b = pts[i + 1]
            val ax = (a.lon - p.lon) * kx
            val ay = (a.lat - p.lat) * ky
            val bx = (b.lon - p.lon) * kx
            val by = (b.lat - p.lat) * ky
            val dx = bx - ax
            val dy = by - ay
            val len2 = dx * dx + dy * dy
            val t = if (len2 == 0.0) 0.0 else (-(ax * dx + ay * dy) / len2).coerceIn(0.0, 1.0)
            val x = ax + t * dx
            val y = ay + t * dy
            val d = sqrt(x * x + y * y)
            if (d < best.dist) {
                best = Hit(i, t, d, GeoPoint(a.lat + t * (b.lat - a.lat), a.lon + t * (b.lon - a.lon)))
            }
        }
        if (pts.size == 1) best = Hit(0, 0.0, com.spacegoose.carlauncher.maps.osm.Geo.distanceMeters(p, pts[0]), pts[0])
        return best
    }
}

/**
 * Decides when to speak: an early warning on long stretches, one closer in with the distance, and one at
 * the turn itself. Each is said once per maneuver.
 */
class VoicePrompts(private val unit: SpeedUnit) {
    enum class Stage { FAR, NEAR, NOW }

    private val said = mutableSetOf<Pair<Int, Stage>>()

    fun reset() = said.clear()

    /**
     * What to say now, or null. [speedMps] sets how early: prompts come a set number of seconds before the
     * turn, so they come earlier on a motorway than in town.
     */
    fun next(route: Route, progress: RouteProgress, speedMps: Double, destination: String): String? {
        val i = progress.nextIndex
        val m = route.maneuvers.getOrNull(i) ?: return null
        if (m.type == "depart") return null
        val d = progress.metersToNext
        val speed = speedMps.coerceAtLeast(8.0)
        val nowAt = max(40.0, speed * 5)
        val nearAt = max(200.0, speed * 15)
        val farAt = max(800.0, speed * 60)
        // How long the stretch before this maneuver is: no early warning right after the previous turn.
        val stretch = route.maneuverAlong[i] - route.maneuverAlong.getOrElse(i - 1) { 0.0 }
        val text = Instructions.text(m, destination)
        val stage = when {
            d <= nowAt -> Stage.NOW
            d <= nearAt && stretch > nearAt + nowAt -> Stage.NEAR
            d <= farAt && stretch > farAt * 1.3 && d > nearAt * 1.5 -> Stage.FAR
            else -> return null
        }
        // Once a closer prompt has been said, the farther ones are skipped for good.
        if (said.any { it.first == i && it.second >= stage }) return null
        said += i to stage
        return when (stage) {
            Stage.NOW -> {
                // Two turns close together are said as one: "Turn left, then turn right".
                val after = route.maneuvers.getOrNull(i + 1)
                val gap = route.maneuverAlong.getOrElse(i + 1) { Double.MAX_VALUE } - route.maneuverAlong[i]
                if (after != null && m.type != "arrive" && gap < max(150.0, speed * 8)) {
                    said += (i + 1) to Stage.NEAR
                    "$text, then ${Instructions.text(after, destination).replaceFirstChar { it.lowercase() }}"
                } else text
            }
            else -> "In ${Instructions.spokenDistance(d, unit)}, ${text.replaceFirstChar { it.lowercase() }}"
        }
    }
}
