package com.spacegoose.carlauncher.vehicle

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.GnssStatus
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** A satellite system, by [GnssStatus]'s constellation number. */
enum class Constellation(val label: String) {
    GPS("GPS"), GLONASS("GLONASS"), GALILEO("Galileo"), BEIDOU("BeiDou"), QZSS("QZSS"), SBAS("SBAS"), IRNSS("NavIC"), OTHER("Other");

    companion object {
        fun of(type: Int): Constellation = when (type) {
            GnssStatus.CONSTELLATION_GPS -> GPS
            GnssStatus.CONSTELLATION_GLONASS -> GLONASS
            GnssStatus.CONSTELLATION_GALILEO -> GALILEO
            GnssStatus.CONSTELLATION_BEIDOU -> BEIDOU
            GnssStatus.CONSTELLATION_QZSS -> QZSS
            GnssStatus.CONSTELLATION_SBAS -> SBAS
            7 /* CONSTELLATION_IRNSS, API 29 */ -> IRNSS
            else -> OTHER
        }
    }
}

/** One satellite in view. [cn0] is the signal strength in dB-Hz (about 10 weak to 45+ strong). */
data class Satellite(
    val svid: Int,
    val constellation: Constellation,
    val cn0: Float,
    val elevation: Float,
    val azimuth: Float,
    val usedInFix: Boolean,
)

data class GnssSnapshot(
    val satellites: List<Satellite> = emptyList(),
    /** How long the first fix took after the GPS started, or null before it has one. */
    val timeToFirstFixMs: Int? = null,
    /** How close the position is, in metres (68% of fixes fall within it), or null without a fix. */
    val accuracyM: Float? = null,
    val altitudeM: Double? = null,
    /** When the last fix came, on the elapsed-realtime clock. */
    val lastFixAt: Long = 0,
    val gpsOn: Boolean = true,
    val allowed: Boolean = true,
) {
    val inView: Int get() = satellites.size
    val used: Int get() = satellites.count { it.usedInFix }

    /** Strength in words, for the readout: from the satellites used and how close the position is. */
    val quality: String get() = Gnss.quality(used, accuracyM)
}

/** Pure parts of the satellite readout, so they can be unit tested. */
object Gnss {
    fun quality(used: Int, accuracyM: Float?): String = when {
        used == 0 || accuracyM == null -> "No fix"
        used >= 8 && accuracyM <= 8f -> "Excellent"
        used >= 6 && accuracyM <= 15f -> "Good"
        used >= 4 -> "Fair"
        else -> "Weak"
    }

    /** 0..4 bars for a signal strength in dB-Hz. */
    fun bars(cn0: Float): Int = when {
        cn0 >= 40f -> 4
        cn0 >= 30f -> 3
        cn0 >= 20f -> 2
        cn0 > 0f -> 1
        else -> 0
    }

    /** Satellites in view and used, per system, busiest first. */
    fun bySystem(sats: List<Satellite>): List<Triple<Constellation, Int, Int>> =
        sats.groupBy { it.constellation }
            .map { (c, list) -> Triple(c, list.size, list.count { it.usedInFix }) }
            .sortedWith(compareByDescending<Triple<Constellation, Int, Int>> { it.third }.thenByDescending { it.second })
}

/**
 * The satellites the GPS can see, for the satellite readout. Listens only while something on screen asks
 * ([start] / [stop] are counted), since the readout is the only user.
 */
class GnssMonitor(context: Context) {
    private val app = context.applicationContext
    private val lm = app.getSystemService(LocationManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private val _snapshot = MutableStateFlow(GnssSnapshot())
    val snapshot: StateFlow<GnssSnapshot> = _snapshot.asStateFlow()
    private var users = 0

    private val callback = object : GnssStatus.Callback() {
        override fun onSatelliteStatusChanged(status: GnssStatus) {
            val sats = (0 until status.satelliteCount).map { i ->
                Satellite(
                    svid = status.getSvid(i),
                    constellation = Constellation.of(status.getConstellationType(i)),
                    cn0 = status.getCn0DbHz(i),
                    elevation = status.getElevationDegrees(i),
                    azimuth = status.getAzimuthDegrees(i),
                    usedInFix = status.usedInFix(i),
                )
            }
            _snapshot.value = _snapshot.value.copy(satellites = sats)
        }

        override fun onFirstFix(ttffMillis: Int) {
            _snapshot.value = _snapshot.value.copy(timeToFirstFixMs = ttffMillis)
        }

        override fun onStopped() {
            _snapshot.value = _snapshot.value.copy(satellites = emptyList())
        }
    }

    private val listener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            _snapshot.value = _snapshot.value.copy(
                accuracyM = if (location.hasAccuracy()) location.accuracy else null,
                altitudeM = if (location.hasAltitude()) location.altitude else null,
                lastFixAt = SystemClock.elapsedRealtime(),
            )
        }

        // Overridden explicitly: before Android 11 these weren't default methods, and a missing one crashes.
        override fun onProviderEnabled(provider: String) {
            _snapshot.value = _snapshot.value.copy(gpsOn = true)
        }

        override fun onProviderDisabled(provider: String) {
            _snapshot.value = _snapshot.value.copy(gpsOn = false, satellites = emptyList(), accuracyM = null)
        }

        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
    }

    fun start() {
        users++
        if (users > 1) return
        val allowed = ContextCompat.checkSelfPermission(app, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        if (!allowed || lm == null || !lm.allProviders.contains(LocationManager.GPS_PROVIDER)) {
            _snapshot.value = GnssSnapshot(allowed = allowed, gpsOn = lm?.allProviders?.contains(LocationManager.GPS_PROVIDER) == true)
            return
        }
        try {
            _snapshot.value = GnssSnapshot(gpsOn = lm.isProviderEnabled(LocationManager.GPS_PROVIDER))
            lm.registerGnssStatusCallback(callback, handler)
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, listener, Looper.getMainLooper())
        } catch (e: SecurityException) {
            _snapshot.value = GnssSnapshot(allowed = false)
        }
    }

    fun stop() {
        if (users == 0) return
        users--
        if (users > 0) return
        runCatching { lm?.unregisterGnssStatusCallback(callback) }
        runCatching { lm?.removeUpdates(listener) }
    }
}
