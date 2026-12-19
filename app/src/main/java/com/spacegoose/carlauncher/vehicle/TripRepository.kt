package com.spacegoose.carlauncher.vehicle

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json

/** Keeps the current trip, saved now and then so it survives the launcher restarting. */
class TripRepository(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("trip", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }
    private val _trip = MutableStateFlow(TripComputer.current(load(), System.currentTimeMillis()))
    val trip: StateFlow<Trip> = _trip.asStateFlow()
    private var savedAt = 0L

    /** Moves the trip on; returns the metres driven since the last reading (for the maintenance odometer). */
    fun feed(metersPerSecond: Float?, fuelPercent: Int?): Double {
        val now = System.currentTimeMillis()
        val current = TripComputer.current(_trip.value, now)
        val next = TripComputer.update(current, metersPerSecond, fuelPercent, now)
        _trip.value = next
        if (now - savedAt > SAVE_EVERY_MS) save(next)
        return (next.distanceMeters - current.distanceMeters).coerceAtLeast(0.0)
    }

    fun reset() {
        val fresh = Trip(startedAt = System.currentTimeMillis(), fuelStartPercent = _trip.value.fuelNowPercent, fuelNowPercent = _trip.value.fuelNowPercent)
        _trip.value = fresh
        save(fresh)
    }

    private fun save(t: Trip) {
        savedAt = System.currentTimeMillis()
        prefs.edit().putString(KEY, json.encodeToString(Trip.serializer(), t)).apply()
    }

    private fun load(): Trip? = prefs.getString(KEY, null)?.let { runCatching { json.decodeFromString(Trip.serializer(), it) }.getOrNull() }

    private companion object {
        const val KEY = "trip"
        const val SAVE_EVERY_MS = 30_000L
    }
}
