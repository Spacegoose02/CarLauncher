package com.spacegoose.carlauncher.maps.osm

import android.content.Context
import android.util.Log
import com.spacegoose.carlauncher.vehicle.GeoPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

/**
 * The road the car is on (name, speed limit, streets crossing ahead) and road alerts (level crossings,
 * speed bumps, tolls, tunnels), from OpenStreetMap through the free Overpass API.
 *
 * Roads are fetched in small squares around the car and kept on the device, so roads driven before cost
 * nothing and still work with no signal. Only the squares within [NEAR_METERS] of the car are fetched.
 */
class RoadDataRepository(context: Context, private val scope: CoroutineScope, private val online: StateFlow<Boolean>) {
    private val app = context.applicationContext
    private val dir = File(app.filesDir, "roads").apply { mkdirs() }
    private val json = Json { ignoreUnknownKeys = true }
    private val loaded = LinkedHashMap<RoadTile, RoadArea>(16, 0.75f, true)
    private var matcher: RoadMatcher? = null
    private var hazards: List<Hazard> = emptyList()
    private val failedAt = mutableMapOf<RoadTile, Long>()
    private var backoffUntil = 0L

    private val _info = MutableStateFlow<RoadInfo?>(null)
    /** The road the car is on, or null when it isn't on a mapped road (or roads aren't loaded yet). */
    val info: StateFlow<RoadInfo?> = _info.asStateFlow()
    private val _hazard = MutableStateFlow<HazardAlert?>(null)
    val hazard: StateFlow<HazardAlert?> = _hazard.asStateFlow()

    private class Fix(val p: GeoPoint, val heading: Double?)
    private val fixes = Channel<Fix>(Channel.CONFLATED)

    init {
        // One worker: fixes that arrive while it is busy (a fetch, say) are dropped for the newest.
        scope.launch(Dispatchers.IO) {
            for (fix in fixes) runCatching { handle(fix) }.onFailure { Log.w(TAG, "Road data: ${it.message}") }
        }
    }

    fun onPosition(p: GeoPoint, heading: Double?) {
        fixes.trySend(Fix(p, heading))
    }

    fun clear() {
        _info.value = null
        _hazard.value = null
    }

    private fun handle(fix: Fix) {
        val wanted = RoadTile.around(fix.p, NEAR_METERS)
        var changed = false
        for (tile in wanted) {
            val have = loaded[tile]
            if (have != null && !stale(have)) continue
            val fromDisk = if (have == null) readTile(tile) else null
            if (fromDisk != null) {
                loaded[tile] = fromDisk
                changed = true
                if (!stale(fromDisk)) continue
            }
            val fetched = fetch(tile)
            if (fetched != null) {
                loaded[tile] = fetched
                changed = true
            }
        }
        // Keep the squares around the car in memory; the rest stay on disk.
        while (loaded.size > MAX_LOADED) {
            val oldest = loaded.keys.firstOrNull { it !in wanted } ?: break
            loaded.remove(oldest)
            changed = true
        }
        if (changed || matcher == null) {
            val roads = loaded.values.flatMap { it.roads }.distinctBy { it.id }
            hazards = loaded.values.flatMap { it.hazards }.distinctBy { it.id }
            matcher = RoadMatcher(roads)
        }
        val m = matcher ?: return
        val info = m.match(fix.p, fix.heading)
        _info.value = info
        _hazard.value = m.nextHazard(fix.p, fix.heading, hazards, info?.road)
    }

    private fun stale(a: RoadArea) = System.currentTimeMillis() - a.fetchedAt > MAX_AGE_MS && online.value

    private fun readTile(tile: RoadTile): RoadArea? = runCatching {
        json.decodeFromString(RoadArea.serializer(), File(dir, "${tile.name}.json").readText())
    }.getOrNull()

    private fun fetch(tile: RoadTile): RoadArea? {
        val now = System.currentTimeMillis()
        if (!online.value || now < backoffUntil) return null
        if (failedAt[tile]?.let { now - it < RETRY_MS } == true) return null
        return try {
            val (roads, hz) = OverpassRoads.parse(post(query(tile)))
            val area = RoadArea(tile.south + RoadTile.TILE_DEGREES / 2, tile.west + RoadTile.TILE_DEGREES / 2, now, roads, hz)
            runCatching { File(dir, "${tile.name}.json").writeText(json.encodeToString(RoadArea.serializer(), area)) }
            trimDisk()
            failedAt.remove(tile)
            area
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't fetch roads for ${tile.name}: ${e.message}")
            failedAt[tile] = now
            if (e is TooManyRequests) backoffUntil = now + BACKOFF_MS
            null
        }
    }

    private fun query(tile: RoadTile): String {
        val bbox = String.format(
            Locale.US, "%.4f,%.4f,%.4f,%.4f",
            tile.south, tile.west, tile.south + RoadTile.TILE_DEGREES, tile.west + RoadTile.TILE_DEGREES,
        )
        return OverpassRoads.query(bbox)
    }

    private class TooManyRequests : Exception("busy")

    private fun post(query: String): String {
        val conn = URL(OVERPASS_URL).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.connectTimeout = 15_000
            conn.readTimeout = 40_000
            conn.setRequestProperty("User-Agent", app.packageName)
            conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            conn.outputStream.use { it.write(("data=" + URLEncoder.encode(query, "UTF-8")).toByteArray()) }
            val code = conn.responseCode
            if (code == 429 || code == 504) throw TooManyRequests()
            if (code !in 200..299) throw IllegalStateException("HTTP $code")
            return conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    /** Keeps the saved squares under [MAX_SAVED_TILES], dropping the ones used longest ago. */
    private fun trimDisk() {
        val files = dir.listFiles().orEmpty()
        if (files.size <= MAX_SAVED_TILES) return
        files.sortedBy { it.lastModified() }.take(files.size - MAX_SAVED_TILES).forEach { it.delete() }
    }

    private companion object {
        const val TAG = "RoadData"
        const val OVERPASS_URL = "https://overpass-api.de/api/interpreter"
        const val NEAR_METERS = 400.0
        const val MAX_LOADED = 16
        const val MAX_SAVED_TILES = 1500
        const val MAX_AGE_MS = 60L * 24 * 60 * 60 * 1000
        const val RETRY_MS = 2L * 60 * 1000
        const val BACKOFF_MS = 60L * 1000
    }
}
