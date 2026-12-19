package com.spacegoose.carlauncher.maps.osm

import com.spacegoose.carlauncher.vehicle.GeoPoint
import com.spacegoose.carlauncher.vehicle.SpeedUnit
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** A road from OpenStreetMap, with what the dashboard shows about it. Points are lat,lon pairs. */
@Serializable
data class Road(
    val id: Long,
    val name: String = "",
    val ref: String = "",
    val highway: String = "",
    /** The OSM maxspeed tags as mapped: both ways, forward, backward. */
    val maxSpeed: String? = null,
    val maxSpeedForward: String? = null,
    val maxSpeedBackward: String? = null,
    val oneway: Boolean = false,
    val tunnel: Boolean = false,
    val toll: Boolean = false,
    val coords: List<Double>,
) {
    val size: Int get() = coords.size / 2
    fun point(i: Int) = GeoPoint(coords[2 * i], coords[2 * i + 1])
    val label: String get() = name.ifBlank { ref }
}

@Serializable
enum class HazardKind(val label: String, val warnMeters: Double) {
    LEVEL_CROSSING("Railway crossing", 300.0),
    SPEED_BUMP("Speed bump", 120.0),
    TOLL("Toll", 500.0),
    TUNNEL("Tunnel", 300.0),
}

/** Something on the road worth a heads-up: a level crossing, speed bump, toll or tunnel. */
@Serializable
data class Hazard(val id: Long, val kind: HazardKind, val lat: Double, val lon: Double) {
    val point get() = GeoPoint(lat, lon)
}

/** The roads and hazards around a point, saved so they still work with no signal. */
@Serializable
data class RoadArea(val lat: Double, val lon: Double, val fetchedAt: Long, val roads: List<Road>, val hazards: List<Hazard>)

/** A speed limit, in the unit it is posted in. */
data class SpeedLimit(val value: Int, val unit: SpeedUnit) {
    val metersPerSecond: Double get() = if (unit == SpeedUnit.MPH) value * 0.44704 else value / 3.6
    val label: String get() = "$value ${unit.label}"
}

object SpeedLimits {
    private val number = Regex("""^\s*(\d+(?:\.\d+)?)\s*(mph|km/h|kmh|kph)?\s*$""", RegexOption.IGNORE_CASE)

    /** OSM maxspeed: "50" (km/h), "30 mph", "50;30" (first counts). "none", "signals", "RU:urban" give null. */
    fun parse(raw: String?): SpeedLimit? {
        val first = raw?.split(';')?.firstOrNull()?.trim() ?: return null
        val m = number.matchEntire(first) ?: return null
        val v = m.groupValues[1].toDoubleOrNull()?.roundToInt() ?: return null
        if (v <= 0 || v > 200) return null
        val unit = if (m.groupValues[2].equals("mph", ignoreCase = true)) SpeedUnit.MPH else SpeedUnit.KMH
        return SpeedLimit(v, unit)
    }
}

/** A street crossing the road ahead. */
data class CrossStreet(val name: String, val meters: Double)

/** What the map shows about the road the car is on. */
data class RoadInfo(
    val road: Road,
    val forward: Boolean,
    val limit: SpeedLimit?,
    val crossStreets: List<CrossStreet>,
)

data class HazardAlert(val hazard: Hazard, val meters: Double)

/** Turns an Overpass API answer into roads and hazards. */
object OverpassRoads {
    private val json = Json { ignoreUnknownKeys = true }
    private const val DRIVEABLE =
        "motorway|trunk|primary|secondary|tertiary|unclassified|residential|living_street|road|" +
            "motorway_link|trunk_link|primary_link|secondary_link|tertiary_link"

    /** Roads and hazards in [bbox] ("south,west,north,east"). */
    fun query(bbox: String): String {
        val around = "($bbox)"
        return """
            [out:json][timeout:25];
            way["highway"~"^($DRIVEABLE)$"]$around->.r;
            .r out tags geom qt;
            (
              node(w.r)["railway"~"^(level_crossing|crossing)$"];
              node(w.r)["traffic_calming"~"^(bump|hump|table|cushion|yes|dip)$"];
              node(w.r)["barrier"="toll_booth"];
              node(w.r)["highway"="toll_gantry"];
            );
            out qt;
        """.trimIndent()
    }

    fun parse(body: String): Pair<List<Road>, List<Hazard>> {
        val elements = json.parseToJsonElement(body).jsonObject["elements"] as? JsonArray ?: return emptyList<Road>() to emptyList()
        val roads = mutableListOf<Road>()
        val hazards = mutableListOf<Hazard>()
        for (e in elements) {
            val o = e as? JsonObject ?: continue
            val id = o["id"]?.jsonPrimitive?.longOrNull ?: continue
            val tags = (o["tags"] as? JsonObject)?.mapValues { it.value.jsonPrimitive.contentOrNull.orEmpty() } ?: emptyMap()
            when (o["type"]?.jsonPrimitive?.contentOrNull) {
                "way" -> {
                    val geom = o["geometry"] as? JsonArray ?: continue
                    val coords = ArrayList<Double>(geom.size * 2)
                    for (g in geom) {
                        val go = g as? JsonObject ?: continue
                        val lat = go["lat"]?.jsonPrimitive?.doubleOrNull ?: continue
                        val lon = go["lon"]?.jsonPrimitive?.doubleOrNull ?: continue
                        coords += lat
                        coords += lon
                    }
                    if (coords.size < 4) continue
                    val highway = tags["highway"].orEmpty()
                    val road = Road(
                        id = id,
                        name = tags["name"].orEmpty(),
                        ref = tags["ref"].orEmpty(),
                        highway = highway,
                        maxSpeed = tags["maxspeed"],
                        maxSpeedForward = tags["maxspeed:forward"],
                        maxSpeedBackward = tags["maxspeed:backward"],
                        oneway = tags["oneway"] == "yes" || tags["oneway"] == "1" || highway == "motorway" ||
                            tags["junction"] == "roundabout",
                        tunnel = tags["tunnel"].let { it != null && it != "no" },
                        toll = tags["toll"] == "yes",
                        coords = coords,
                    )
                    roads += road
                }
                "node" -> {
                    val lat = o["lat"]?.jsonPrimitive?.doubleOrNull ?: continue
                    val lon = o["lon"]?.jsonPrimitive?.doubleOrNull ?: continue
                    val kind = when {
                        tags.containsKey("railway") -> HazardKind.LEVEL_CROSSING
                        tags.containsKey("traffic_calming") -> HazardKind.SPEED_BUMP
                        tags["barrier"] == "toll_booth" || tags["highway"] == "toll_gantry" -> HazardKind.TOLL
                        else -> null
                    } ?: continue
                    hazards += Hazard(id, kind, lat, lon)
                }
            }
        }
        hazards += roadEnds(roads)
        return roads to hazards
    }

    /**
     * Tunnels and toll roads warn where they start: either end of a two-way road, the first end of a one-way
     * one. OpenStreetMap splits long roads into pieces, so an end that meets another piece of tunnel or toll
     * road is the middle, not a start, and is skipped.
     */
    private fun roadEnds(roads: List<Road>): List<Hazard> {
        val out = mutableListOf<Hazard>()
        for (kind in listOf(HazardKind.TUNNEL, HazardKind.TOLL)) {
            val these = roads.filter { if (kind == HazardKind.TUNNEL) it.tunnel else it.toll && !it.tunnel }
            val ends = HashMap<Long, MutableSet<Long>>()
            these.forEach { r ->
                ends.getOrPut(RoadMatcher.key(r.coords[0], r.coords[1])) { mutableSetOf() } += r.id
                ends.getOrPut(RoadMatcher.key(r.coords[r.coords.size - 2], r.coords[r.coords.size - 1])) { mutableSetOf() } += r.id
            }
            these.forEach { r ->
                val first = r.point(0)
                val last = r.point(r.size - 1)
                if (ends[RoadMatcher.key(first.lat, first.lon)]!!.size == 1) out += Hazard(-r.id * 2, kind, first.lat, first.lon)
                if (!r.oneway && ends[RoadMatcher.key(last.lat, last.lon)]!!.size == 1) out += Hazard(-r.id * 2 - 1, kind, last.lat, last.lon)
            }
        }
        return out
    }
}

/**
 * Finds the road the car is on, its speed limit, and the streets crossing it ahead, from the roads around.
 * Remembers the last road so it doesn't flick between two close ones.
 */
class RoadMatcher(private val roads: List<Road>) {
    /** Roads at each point (by rounded position), for finding junctions. */
    private val atPoint: Map<Long, List<Road>> = HashMap<Long, MutableList<Road>>().also { map ->
        roads.forEach { r -> for (i in 0 until r.size) map.getOrPut(key(r.coords[2 * i], r.coords[2 * i + 1])) { mutableListOf() }.add(r) }
    }
    private var lastRoadId: Long? = null

    fun match(p: GeoPoint, heading: Double?, maxMeters: Double = 30.0): RoadInfo? {
        var best: Road? = null
        var bestSeg = 0
        var bestT = 0.0
        var bestScore = Double.MAX_VALUE
        var bestForward = true
        val kx = 111_320.0 * cos(Math.toRadians(p.lat))
        val ky = 110_540.0
        for (r in roads) {
            for (i in 0 until r.size - 1) {
                val ax = (r.coords[2 * i + 1] - p.lon) * kx
                val ay = (r.coords[2 * i] - p.lat) * ky
                val bx = (r.coords[2 * i + 3] - p.lon) * kx
                val by = (r.coords[2 * i + 2] - p.lat) * ky
                // Quick skip of far segments.
                if ((ax > maxMeters && bx > maxMeters) || (ax < -maxMeters && bx < -maxMeters) ||
                    (ay > maxMeters && by > maxMeters) || (ay < -maxMeters && by < -maxMeters)
                ) continue
                val dx = bx - ax
                val dy = by - ay
                val len2 = dx * dx + dy * dy
                val t = if (len2 == 0.0) 0.0 else (-(ax * dx + ay * dy) / len2).coerceIn(0.0, 1.0)
                val x = ax + t * dx
                val y = ay + t * dy
                val dist = sqrt(x * x + y * y)
                if (dist > maxMeters) continue
                var score = dist
                var forward = true
                if (heading != null && len2 > 0) {
                    val segBearing = Geo.bearing(r.point(i), r.point(i + 1))
                    val diff = Geo.angleBetween(segBearing, heading)
                    forward = diff <= 90
                    val off = if (forward) diff else 180 - diff
                    score += off / 90.0 * 25.0
                    // Driving the wrong way up a one-way street is unlikely: it's probably the road next to it.
                    if (r.oneway && !forward) score += 20.0
                }
                if (r.id == lastRoadId) score -= 8.0
                if (score < bestScore) {
                    bestScore = score; best = r; bestSeg = i; bestT = t; bestForward = forward
                }
            }
        }
        val road = best ?: return null.also { lastRoadId = null }
        lastRoadId = road.id
        val raw = when {
            bestForward && road.maxSpeedForward != null -> road.maxSpeedForward
            !bestForward && road.maxSpeedBackward != null -> road.maxSpeedBackward
            else -> road.maxSpeed
        }
        return RoadInfo(road, bestForward, SpeedLimits.parse(raw), crossStreets(road, bestSeg, bestT, bestForward))
    }

    /**
     * Walks along the road from the car in its direction of travel and lists the named streets that meet it,
     * following the road on when OpenStreetMap splits it into pieces.
     */
    fun crossStreets(start: Road, segment: Int, t: Double, forward: Boolean, limit: Int = 3, maxMeters: Double = 2000.0): List<CrossStreet> {
        val out = mutableListOf<CrossStreet>()
        val seenNames = mutableSetOf<String>()
        val visited = mutableSetOf(start.id)
        var road = start
        var dir = forward
        // The first point ahead of the car and the distance to it.
        var idx = if (dir) segment + 1 else segment
        val here = GeoPoint(
            road.coords[2 * segment] + t * (road.coords[2 * segment + 2] - road.coords[2 * segment]),
            road.coords[2 * segment + 1] + t * (road.coords[2 * segment + 3] - road.coords[2 * segment + 1]),
        )
        var prev = here
        var travelled = 0.0
        val ourName = start.label
        while (out.size < limit && travelled < maxMeters) {
            if (idx !in 0 until road.size) {
                // End of this piece: carry on along the same street if it continues.
                val end = road.point(if (dir) road.size - 1 else 0)
                val next = atPoint[key(end.lat, end.lon)].orEmpty().firstOrNull { it.id !in visited && it.label == ourName && ourName.isNotBlank() }
                    ?: break
                visited += next.id
                road = next
                val endKey = key(end.lat, end.lon)
                dir = key(road.coords[0], road.coords[1]) == endKey
                idx = if (dir) 1 else road.size - 2
                continue
            }
            val pt = road.point(idx)
            travelled += Geo.distanceMeters(prev, pt)
            prev = pt
            atPoint[key(pt.lat, pt.lon)].orEmpty().forEach { other ->
                val n = other.label
                if (other.id != road.id && n.isNotBlank() && n != ourName && seenNames.add(n)) {
                    out += CrossStreet(n, travelled)
                }
            }
            idx += if (dir) 1 else -1
        }
        return out.take(limit)
    }

    /** The nearest hazard ahead within its warning distance, or null. Hazards on the car's own tunnel or toll road are skipped. */
    fun nextHazard(p: GeoPoint, heading: Double?, hazards: List<Hazard>, current: Road?): HazardAlert? {
        heading ?: return null
        return hazards.asSequence()
            .filterNot { (it.kind == HazardKind.TUNNEL && current?.tunnel == true) || (it.kind == HazardKind.TOLL && it.id < 0 && current?.toll == true) }
            .map { HazardAlert(it, Geo.distanceMeters(p, it.point)) }
            .filter { it.meters <= it.hazard.kind.warnMeters }
            // Tighter than cameras: speed bumps on the next street over shouldn't alert.
            .filter { a -> a.meters < 20 || Geo.angleBetween(heading, Geo.bearing(p, a.hazard.point)) <= 25.0 }
            .minByOrNull { it.meters }
    }

    companion object {
        /** A point rounded to about a centimetre, so the same OSM node in two roads gives the same key. */
        fun key(lat: Double, lon: Double): Long =
            Math.round((lat + 90) * 1e6) * 400_000_000L + Math.round((lon + 180) * 1e6)
    }
}

/** One square of the road grid: [TILE_DEGREES] on a side (about 1 km north to south). */
data class RoadTile(val x: Int, val y: Int) {
    val south get() = y * TILE_DEGREES - 90
    val west get() = x * TILE_DEGREES - 180
    val name get() = "${x}_$y"

    companion object {
        const val TILE_DEGREES = 0.01

        fun of(lat: Double, lon: Double) = RoadTile(floor((lon + 180) / TILE_DEGREES).toInt(), floor((lat + 90) / TILE_DEGREES).toInt())

        /** The tiles within [meters] of [p]: usually one to four. */
        fun around(p: GeoPoint, meters: Double): Set<RoadTile> {
            val dLat = meters / 110_540.0
            val dLon = meters / (111_320.0 * cos(Math.toRadians(p.lat)).coerceAtLeast(0.05))
            val a = of(p.lat - dLat, p.lon - dLon)
            val b = of(p.lat + dLat, p.lon + dLon)
            return buildSet { for (x in a.x..b.x) for (y in a.y..b.y) add(RoadTile(x, y)) }
        }
    }
}
