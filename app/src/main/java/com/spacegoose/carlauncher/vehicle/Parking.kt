package com.spacegoose.carlauncher.vehicle

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Where the car was left, and when (System.currentTimeMillis). */
@Serializable
data class ParkedSpot(val lat: Double, val lon: Double, val at: Long) {
    val point: GeoPoint get() = GeoPoint(lat, lon)
}

/** Remembers the last place the car stopped for good: when it came to rest, or when tracking ended. */
class ParkingRepository(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("parking", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }
    private val _spot = MutableStateFlow(load())
    val spot: StateFlow<ParkedSpot?> = _spot.asStateFlow()

    /** Called whenever the spot changes, e.g. to send it to the config server. */
    var onParked: ((ParkedSpot) -> Unit)? = null

    fun park(at: GeoPoint, nowMillis: Long = System.currentTimeMillis()) {
        val spot = ParkedSpot(at.lat, at.lon, nowMillis)
        _spot.value = spot
        prefs.edit().putString(KEY, json.encodeToString(ParkedSpot.serializer(), spot)).apply()
        onParked?.invoke(spot)
    }

    fun clear() {
        _spot.value = null
        prefs.edit().remove(KEY).apply()
    }

    private fun load(): ParkedSpot? =
        prefs.getString(KEY, null)?.let { runCatching { json.decodeFromString(ParkedSpot.serializer(), it) }.getOrNull() }

    private companion object {
        const val KEY = "spot"
    }
}
