package com.spacegoose.carlauncher.maps.nav

import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.spacegoose.carlauncher.integrations.Http
import com.spacegoose.carlauncher.notifications.Speaker
import com.spacegoose.carlauncher.vehicle.GeoPoint
import com.spacegoose.carlauncher.vehicle.SpeedUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

enum class NavStatus { ROUTING, GUIDING, REROUTING, NO_ROUTE, ARRIVED }

/** Turn-by-turn navigation as the map shows it. */
data class NavState(
    val destination: Destination,
    val status: NavStatus,
    val route: Route? = null,
    val progress: RouteProgress? = null,
    /** A line for the driver when something needs saying: no signal, no route found. */
    val message: String? = null,
)

/**
 * Turn-by-turn navigation on the launcher's own map: routes from OSRM, followed along with the GPS, spoken
 * with the device's text-to-speech voice, and worked out again when the car leaves the route.
 *
 * Once a route is fetched, guidance keeps going with no signal; only a new route needs one. The destination
 * is saved, so guidance picks up again if the launcher restarts mid-drive.
 */
class Navigator(context: Context, private val scope: CoroutineScope, private val online: StateFlow<Boolean>) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("navigation", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }
    private val speaker by lazy { Speaker(app) }

    private val _state = MutableStateFlow<NavState?>(null)
    val state: StateFlow<NavState?> = _state.asStateFlow()
    private val _recents = MutableStateFlow(loadRecents())
    /** Places driven to lately, newest first. */
    val recents: StateFlow<List<Destination>> = _recents.asStateFlow()

    /** Spoken guidance on or off (the map's mute button and settings). */
    @Volatile var voice = true
    @Volatile var unit = SpeedUnit.MPH
        set(value) {
            if (field != value) prompts = VoicePrompts(value)
            field = value
        }

    private var tracker: RouteTracker? = null
    private var prompts = VoicePrompts(unit)
    private var routeJob: Job? = null
    private var lastAttempt = 0L
    private var lastPosition: GeoPoint? = null
    private var lastHeading: Double? = null

    init {
        // Pick up a drive the launcher was in the middle of (a restart, a crash, the head unit sleeping at a light).
        val saved = prefs.getString(KEY_ACTIVE, null)?.let { runCatching { json.decodeFromString(Destination.serializer(), it) }.getOrNull() }
        val savedAt = prefs.getLong(KEY_ACTIVE_AT, 0)
        if (saved != null && System.currentTimeMillis() - savedAt < RESUME_MS) {
            _state.value = NavState(saved, NavStatus.ROUTING)
        }
    }

    fun start(destination: Destination) {
        routeJob?.cancel()
        tracker = null
        prompts = VoicePrompts(unit)
        prefs.edit()
            .putString(KEY_ACTIVE, json.encodeToString(Destination.serializer(), destination))
            .putLong(KEY_ACTIVE_AT, System.currentTimeMillis())
            .apply()
        remember(destination)
        _state.value = NavState(destination, NavStatus.ROUTING)
        lastAttempt = 0
        lastPosition?.let { requestRoute(it, lastHeading, rerouting = false) }
    }

    fun stop() {
        routeJob?.cancel()
        routeJob = null
        tracker = null
        _state.value = null
        prefs.edit().remove(KEY_ACTIVE).remove(KEY_ACTIVE_AT).apply()
        speaker.stop()
    }

    fun forget(destination: Destination) {
        _recents.value = _recents.value.filter { it != destination }
        saveRecents()
    }

    /** Called with each GPS fix, whether or not the map is showing. */
    fun onPosition(p: GeoPoint, heading: Double?, speedMps: Double) {
        lastPosition = p
        lastHeading = heading
        val s = _state.value ?: return
        if (s.status == NavStatus.ARRIVED) return
        val t = tracker
        if (t == null) {
            // Still waiting for a first route: ask again every so often (the signal may be back).
            if (routeJob?.isActive != true) requestRoute(p, heading, rerouting = false)
            return
        }
        val progress = t.update(p)
        val route = t.route
        if (progress.nextIndex == route.maneuvers.lastIndex && progress.metersToNext < ARRIVED_METERS) {
            arrive(s)
            return
        }
        var status = if (s.status == NavStatus.REROUTING && routeJob?.isActive == true) NavStatus.REROUTING else NavStatus.GUIDING
        var message: String? = null
        if (t.isOffRoute(progress, SystemClock.elapsedRealtime())) {
            status = NavStatus.REROUTING
            if (!online.value) message = "Off the route. A new route needs a signal."
            else if (routeJob?.isActive != true) requestRoute(p, heading, rerouting = true)
        } else if (voice) {
            prompts.next(route, progress, speedMps, s.destination.name)?.let(speaker::speak)
        }
        _state.value = s.copy(status = status, route = route, progress = progress, message = message)
    }

    private fun arrive(s: NavState) {
        if (voice) speaker.speak("You have arrived at ${s.destination.name}")
        _state.value = s.copy(status = NavStatus.ARRIVED, message = null)
        prefs.edit().remove(KEY_ACTIVE).remove(KEY_ACTIVE_AT).apply()
        scope.launch(Dispatchers.Main) {
            delay(ARRIVED_SHOW_MS)
            if (_state.value?.status == NavStatus.ARRIVED && _state.value?.destination == s.destination) stop()
        }
    }

    private fun requestRoute(from: GeoPoint, heading: Double?, rerouting: Boolean) {
        val now = SystemClock.elapsedRealtime()
        if (now - lastAttempt < if (rerouting) REROUTE_GAP_MS else RETRY_MS) return
        val s = _state.value ?: return
        if (!online.value) {
            _state.value = s.copy(message = if (tracker == null) "Waiting for a signal to find a route." else "Off the route. A new route needs a signal.")
            return
        }
        lastAttempt = now
        val destination = s.destination
        routeJob = scope.launch(Dispatchers.Main) {
            val route = try {
                withContext(Dispatchers.IO) { OsrmRoutes.parse(Http.getText(OsrmRoutes.url(from, destination.point, heading))) }
            } catch (e: Exception) {
                Log.w(TAG, "Route request failed: ${e.message}")
                null
            }
            val current = _state.value
            if (current == null || current.destination != destination) return@launch
            if (route == null) {
                _state.value = current.copy(
                    status = if (tracker == null) NavStatus.NO_ROUTE else current.status,
                    message = if (tracker == null) "Couldn't find a route. Trying again…" else current.message,
                )
                return@launch
            }
            val first = tracker == null
            tracker = RouteTracker(route)
            prompts = VoicePrompts(unit)
            val progress = tracker!!.update(from)
            _state.value = current.copy(status = NavStatus.GUIDING, route = route, progress = progress, message = null)
            if (voice) {
                val opening = route.maneuvers.firstOrNull()?.let { Instructions.text(it) }
                val eta = Instructions.spokenDuration(route.duration)
                speaker.speak(
                    if (first) listOfNotNull("Starting route to ${destination.name}, $eta", opening).joinToString(". ")
                    else "New route. $eta to go"
                )
            }
        }
    }

    /** Searches for places, nearest to [near] first. Throws when there's no connection. */
    suspend fun search(query: String, near: GeoPoint?): List<Destination> {
        PlaceSearch.coordinates(query)?.let { return listOf(it) }
        return withContext(Dispatchers.IO) { PlaceSearch.parse(Http.getText(PlaceSearch.url(query, near)), near) }
    }

    private fun remember(d: Destination) {
        _recents.value = (listOf(d) + _recents.value.filter { it.name != d.name || it.detail != d.detail }).take(MAX_RECENTS)
        saveRecents()
    }

    private fun loadRecents(): List<Destination> = runCatching {
        json.decodeFromString(ListSerializer(Destination.serializer()), prefs.getString(KEY_RECENTS, "[]")!!)
    }.getOrDefault(emptyList())

    private fun saveRecents() {
        prefs.edit().putString(KEY_RECENTS, json.encodeToString(ListSerializer(Destination.serializer()), _recents.value)).apply()
    }

    private companion object {
        const val TAG = "Navigator"
        const val KEY_ACTIVE = "active"
        const val KEY_ACTIVE_AT = "active_at"
        const val KEY_RECENTS = "recents"
        const val MAX_RECENTS = 8
        const val ARRIVED_METERS = 30.0
        const val ARRIVED_SHOW_MS = 20_000L
        const val RESUME_MS = 3L * 60 * 60 * 1000
        const val RETRY_MS = 15_000L
        const val REROUTE_GAP_MS = 8_000L
    }
}
