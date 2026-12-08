package com.spacegoose.carlauncher.vehicle

import android.content.Context
import android.os.SystemClock
import com.spacegoose.carlauncher.vehicle.obd.Elm327Source
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Owns the drive's data sources (GPS and the OBD-II adapter) for the whole app, so they keep running while
 * another app (usually the map) covers the dashboard. The dashboard starts them; [DriveService] keeps the
 * process allowed to use them in the background; they stop once neither needs them.
 */
class DriveTracker(
    context: Context,
    private val vehicle: VehicleDataSource,
    private val obd: Elm327Source,
    private val trips: TripRepository,
    val parking: ParkingRepository,
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val drivingState = DrivingState()

    private var dashboardShowing = false
    private var serviceRunning = false

    /** The adapter to connect to; blank when none is set up. */
    var obdAddress: String = ""
        private set

    /** Follows the "remember where I parked" setting. */
    var rememberParking: Boolean = true

    /** elapsedRealtime when the car last moved (or tracking began), for stopping after a long rest. */
    @Volatile
    var lastMovingAt: Long = SystemClock.elapsedRealtime()
        private set

    val dashboardVisible: Boolean get() = dashboardShowing

    init {
        // Each GPS fix moves the trip on, using the car's own speed when an OBD-II adapter gives one.
        scope.launch {
            vehicle.speed.collect { s ->
                val reading = obd.reading.value
                trips.feed(reading.speedKmh?.let { it / 3.6f } ?: s?.metersPerSecond, reading.fuelPercent)
                val now = SystemClock.elapsedRealtime()
                val wasMoving = drivingState.moving
                val moving = drivingState.update(s?.metersPerSecond, now)
                if (moving) lastMovingAt = now
                // Came to rest after driving: that's where the car is parked (until it moves again).
                if (wasMoving && !moving) parkHere()
            }
        }
    }

    /** The dashboard came on screen. */
    fun dashboardStarted(obdAddress: String, background: Boolean) {
        dashboardShowing = true
        lastMovingAt = SystemClock.elapsedRealtime()
        this.obdAddress = obdAddress
        vehicle.start()
        obd.start(obdAddress)
        if (background) DriveService.start(appContext, this)
    }

    /** The dashboard was covered or the screen went off. */
    fun dashboardStopped() {
        dashboardShowing = false
        if (!serviceRunning) stopSources()
    }

    /** The adapter setting changed. */
    fun obdAddressChanged(address: String) {
        obdAddress = address
        if (dashboardShowing || serviceRunning) obd.start(address)
    }

    /** Background tracking was turned off in settings. */
    fun backgroundTurnedOff() = DriveService.stop(appContext)

    internal fun serviceStarted() {
        serviceRunning = true
    }

    internal fun serviceStopped() {
        serviceRunning = false
        if (!dashboardShowing) stopSources()
    }

    /** True once the car has stood still for a long time with the dashboard hidden: background tracking can end. */
    internal fun idleLongEnough(nowElapsed: Long): Boolean =
        !dashboardShowing && !drivingState.moving && nowElapsed - lastMovingAt > IDLE_STOP_MS

    private fun stopSources() {
        // Tracking ends with the car off or left alone: remember where it is.
        parkHere()
        vehicle.stop()
        obd.stop()
    }

    private fun parkHere() {
        if (!rememberParking) return
        vehicle.position.value?.let { parking.park(it) }
    }

    companion object {
        /** Stand still this long with the dashboard hidden and background tracking stops, to save battery. */
        const val IDLE_STOP_MS = 10 * 60_000L
    }
}
