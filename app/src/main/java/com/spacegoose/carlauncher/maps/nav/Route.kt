package com.spacegoose.carlauncher.maps.nav

import com.spacegoose.carlauncher.maps.osm.Geo
import com.spacegoose.carlauncher.vehicle.GeoPoint
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.util.Locale

/** One instruction of a route: what to do at [location], then drive [distance] metres on [name]. */
data class Maneuver(
    /** OSRM's maneuver type: turn, new name, depart, arrive, merge, on ramp, off ramp, fork, end of road, continue, roundabout, rotary, ... */
    val type: String,
    /** left, slight left, sharp left, right, ..., straight, uturn; null when there is none. */
    val modifier: String?,
    val location: GeoPoint,
    /** The road taken here (the one the car drives on after the maneuver). Empty when it has no name. */
    val name: String,
    /** Road number, e.g. "I 95" or "A1". */
    val ref: String = "",
    /** Where the road leads, from the signs, e.g. "Boston, Providence". */
    val destinations: String = "",
    /** Exit number of a motorway exit, or the roundabout exit to take. */
    val exit: Int? = null,
    val exitRef: String = "",
    /** Compass direction after the maneuver. */
    val bearingAfter: Double = 0.0,
    /** Metres and seconds from this maneuver to the next one. */
    val distance: Double,
    val duration: Double,
) {
    /** The road named the way a driver reads it: name, number, or where it goes. */
    val roadLabel: String
        get() = when {
            name.isNotBlank() && ref.isNotBlank() && !name.contains(ref) -> "$name ($ref)"
            name.isNotBlank() -> name
            ref.isNotBlank() -> ref
            else -> ""
        }
}

data class Route(
    val points: List<GeoPoint>,
    val maneuvers: List<Maneuver>,
    val distance: Double,
    val duration: Double,
) {
    /** Metres from the start to each point of [points]. */
    val pointAlong: DoubleArray by lazy {
        val out = DoubleArray(points.size)
        for (i in 1 until points.size) out[i] = out[i - 1] + Geo.distanceMeters(points[i - 1], points[i])
        out
    }

    /** Metres from the start (measured on the route line) to each maneuver. */
    val maneuverAlong: DoubleArray by lazy {
        // OSRM's step distances add up to the line's length, but snapping each maneuver to the line is exact.
        val out = DoubleArray(maneuvers.size)
        var searchFrom = 0
        maneuvers.forEachIndexed { i, m ->
            var best = searchFrom
            var bestD = Double.MAX_VALUE
            for (j in searchFrom until points.size) {
                val d = Geo.distanceMeters(points[j], m.location)
                if (d < bestD) { bestD = d; best = j }
                if (bestD < 1.0) break
            }
            out[i] = pointAlong.getOrElse(best) { 0.0 }
            searchFrom = best
        }
        if (out.isNotEmpty()) out[out.lastIndex] = pointAlong.lastOrNull() ?: 0.0
        out
    }

    val length: Double get() = pointAlong.lastOrNull() ?: 0.0
}

/** Routes from the public OSRM router, with turn-by-turn steps. */
object OsrmRoutes {
    const val ROUTER = "https://router.project-osrm.org"
    private val json = Json { ignoreUnknownKeys = true }

    /**
     * A driving route request. With [heading] (the car's direction of travel), the route starts the way the
     * car is already going rather than with a U-turn.
     */
    fun url(from: GeoPoint, to: GeoPoint, heading: Double? = null, base: String = ROUTER): String {
        val bearings = heading?.let { String.format(Locale.US, "&bearings=%d,60;", ((it.toInt() % 360) + 360) % 360) } ?: ""
        return String.format(
            Locale.US,
            "%s/route/v1/driving/%.6f,%.6f;%.6f,%.6f?overview=full&geometries=polyline6&steps=true&alternatives=false%s",
            base.trimEnd('/'), from.lon, from.lat, to.lon, to.lat, bearings,
        )
    }

    /** The first route of an OSRM answer, or null when it found none. */
    fun parse(text: String): Route? {
        val root = json.parseToJsonElement(text) as? JsonObject ?: return null
        if (root.str("code") != "Ok") return null
        val route = (root["routes"] as? JsonArray)?.firstOrNull() as? JsonObject ?: return null
        val geometry = route.str("geometry") ?: return null
        val points = Polyline.decode(geometry, 6)
        if (points.size < 2) return null
        val maneuvers = mutableListOf<Maneuver>()
        (route["legs"] as? JsonArray)?.forEach { leg ->
            ((leg as? JsonObject)?.get("steps") as? JsonArray)?.forEach { s ->
                val step = s as? JsonObject ?: return@forEach
                val m = step["maneuver"] as? JsonObject ?: return@forEach
                val loc = m["location"] as? JsonArray ?: return@forEach
                val lon = loc.getOrNull(0)?.jsonPrimitive?.doubleOrNull ?: return@forEach
                val lat = loc.getOrNull(1)?.jsonPrimitive?.doubleOrNull ?: return@forEach
                val type = m.str("type") ?: return@forEach
                // A waypoint between legs arrives and departs again: only the last arrive matters.
                maneuvers += Maneuver(
                    type = type,
                    modifier = m.str("modifier"),
                    location = GeoPoint(lat, lon),
                    name = step.str("name").orEmpty(),
                    ref = step.str("ref").orEmpty(),
                    destinations = step.str("destinations").orEmpty(),
                    exit = m["exit"]?.jsonPrimitive?.intOrNull,
                    exitRef = step.str("exits").orEmpty(),
                    bearingAfter = m["bearing_after"]?.jsonPrimitive?.doubleOrNull ?: 0.0,
                    distance = step["distance"]?.jsonPrimitive?.doubleOrNull ?: 0.0,
                    duration = step["duration"]?.jsonPrimitive?.doubleOrNull ?: 0.0,
                )
            }
        }
        if (maneuvers.isEmpty()) return null
        return Route(
            points = points,
            maneuvers = maneuvers,
            distance = route["distance"]?.jsonPrimitive?.doubleOrNull ?: 0.0,
            duration = route["duration"]?.jsonPrimitive?.doubleOrNull ?: 0.0,
        )
    }

    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
}

/** Google's encoded polyline format, which OSRM uses for route lines (precision 5 or 6). */
object Polyline {
    fun decode(encoded: String, precision: Int = 5): List<GeoPoint> {
        val factor = Math.pow(10.0, precision.toDouble())
        val out = ArrayList<GeoPoint>(encoded.length / 4)
        var index = 0
        var lat = 0L
        var lon = 0L
        while (index < encoded.length) {
            var result = 0L
            var shift = 0
            var b: Int
            do {
                if (index >= encoded.length) return out
                b = encoded[index++].code - 63
                result = result or ((b and 0x1f).toLong() shl shift)
                shift += 5
            } while (b >= 0x20)
            lat += if (result and 1L != 0L) (result shr 1).inv() else result shr 1
            result = 0
            shift = 0
            do {
                if (index >= encoded.length) return out
                b = encoded[index++].code - 63
                result = result or ((b and 0x1f).toLong() shl shift)
                shift += 5
            } while (b >= 0x20)
            lon += if (result and 1L != 0L) (result shr 1).inv() else result shr 1
            out += GeoPoint(lat / factor, lon / factor)
        }
        return out
    }

    fun encode(points: List<GeoPoint>, precision: Int = 5): String {
        val factor = Math.pow(10.0, precision.toDouble())
        val sb = StringBuilder()
        var pLat = 0L
        var pLon = 0L
        fun put(v: Long) {
            var n = if (v < 0) (v shl 1).inv() else v shl 1
            while (n >= 0x20) {
                sb.append(((0x20 or (n and 0x1f).toInt()) + 63).toChar())
                n = n shr 5
            }
            sb.append((n.toInt() + 63).toChar())
        }
        for (p in points) {
            val lat = Math.round(p.lat * factor)
            val lon = Math.round(p.lon * factor)
            put(lat - pLat)
            put(lon - pLon)
            pLat = lat
            pLon = lon
        }
        return sb.toString()
    }
}
