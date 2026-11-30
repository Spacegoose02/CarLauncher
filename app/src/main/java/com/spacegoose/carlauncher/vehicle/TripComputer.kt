package com.spacegoose.carlauncher.vehicle

import kotlinx.serialization.Serializable

/** One trip so far. Times are wall-clock milliseconds. */
@Serializable
data class Trip(
    val startedAt: Long,
    val distanceMeters: Double = 0.0,
    val movingMillis: Long = 0L,
    val maxMetersPerSecond: Float = 0f,
    /** The tank level (percent, from the OBD-II adapter) when the trip started, and now; null without an adapter. */
    val fuelStartPercent: Int? = null,
    val fuelNowPercent: Int? = null,
    /** The last reading taken in, so a gap (the launcher was closed, the car parked) isn't counted as driving. */
    val lastAt: Long = startedAt,
)

/**
 * The trip computer's arithmetic: distance from speed over time, driving time, average and top speed, and fuel
 * from the tank level. Pure, so it can be unit tested; [TripRepository] feeds it and keeps the trip.
 */
object TripComputer {
    /** Readings further apart than this aren't joined up (GPS lost, launcher closed). */
    const val MAX_GAP_MS = 10_000L
    /** Parked this long, the next drive is a new trip. */
    const val NEW_TRIP_AFTER_MS = 4 * 60 * 60 * 1000L
    /** Slower than this counts as stopped (GPS drifts a little while parked). */
    const val MOVING_MPS = 1f
    /** A jump in the tank level this big is a fill-up. */
    private const val REFUEL_PERCENT = 5
    /** Below these the average and the economy aren't meaningful yet. */
    private const val MIN_MOVING_MS = 60_000L
    private const val MIN_ECONOMY_METERS = 5_000.0
    private const val MIN_ECONOMY_PERCENT = 2

    fun update(trip: Trip, metersPerSecond: Float?, fuelPercent: Int?, now: Long): Trip {
        val dt = now - trip.lastAt
        var start = trip.fuelStartPercent ?: fuelPercent
        val before = trip.fuelNowPercent
        // After a fill-up, shift the start level up too, so the fuel used so far stays the same.
        if (start != null && fuelPercent != null && before != null && fuelPercent - before >= REFUEL_PERCENT) {
            start += fuelPercent - before
        }
        var next = trip.copy(lastAt = now, fuelStartPercent = start, fuelNowPercent = fuelPercent ?: before)
        val mps = metersPerSecond?.coerceAtLeast(0f)
        if (mps != null && dt in 1..MAX_GAP_MS && mps >= MOVING_MPS) {
            next = next.copy(
                distanceMeters = trip.distanceMeters + mps * dt / 1000.0,
                movingMillis = trip.movingMillis + dt,
                maxMetersPerSecond = maxOf(trip.maxMetersPerSecond, mps),
            )
        }
        return next
    }

    /** Carry on with [trip], or start a new one when there is none or the car has been parked a long time. */
    fun current(trip: Trip?, now: Long): Trip =
        if (trip == null || now - trip.lastAt > NEW_TRIP_AFTER_MS) Trip(startedAt = now) else trip

    fun averageMetersPerSecond(trip: Trip): Float? =
        if (trip.movingMillis < MIN_MOVING_MS) null else (trip.distanceMeters / (trip.movingMillis / 1000.0)).toFloat()

    fun fuelUsedPercent(trip: Trip): Int? {
        val start = trip.fuelStartPercent ?: return null
        val now = trip.fuelNowPercent ?: return null
        return (start - now).coerceAtLeast(0)
    }

    /** Litres per 100 km, once enough distance and fuel have gone by; needs the tank size. */
    fun litresPer100Km(trip: Trip, tankLitres: Int): Double? {
        val used = fuelUsedPercent(trip) ?: return null
        if (tankLitres <= 0 || used < MIN_ECONOMY_PERCENT || trip.distanceMeters < MIN_ECONOMY_METERS) return null
        return tankLitres * used / 100.0 / (trip.distanceMeters / 100_000.0)
    }

    /** US miles per gallon from litres per 100 km. */
    fun mpg(litresPer100Km: Double): Double = 235.214583 / litresPer100Km
}
