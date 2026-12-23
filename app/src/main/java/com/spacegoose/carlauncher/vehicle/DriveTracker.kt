package com.spacegoose.carlauncher.vehicle

import android.content.Context
import android.os.SystemClock
import com.spacegoose.carlauncher.notifications.Speaker
import com.spacegoose.carlauncher.vehicle.maintenance.MaintenanceRepository
import com.spacegoose.carlauncher.vehicle.obd.AlertState
import com.spacegoose.carlauncher.vehicle.obd.Elm327Source
import com.spacegoose.carlauncher.vehicle.obd.ObdAlerts
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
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
    private val maintenance: MaintenanceRepository,
    private val speaker: Speaker,
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val drivingState = DrivingState()

    private var dashboardShowing = false
    private var serviceRunning = false

    private val _moving = MutableStateFlow(false)
    /** Whether the car counts as moving (on above 12 km/h, off after a minute stopped; see [DrivingState]). */
    val moving: StateFlow<Boolean> = _moving.asStateFlow()

    /** Follows the "keep tracking" setting, as the dashboard last passed it. */
    private var background = false

    /** The launcher's own map is giving directions, so tracking goes on behind other apps whatever the setting. */
    private var navigating = false

    /** The adapter to connect to; blank when none is set up. */
    var obdAddress: String = ""
        private set

    /** Follows the "remember where I parked" setting. */
    var rememberParking: Boolean = true

    /** Follows the spoken car alerts setting. */
    var spokenAlerts: Boolean = true

    /** Speak temperatures in Fahrenheit (follows the speed unit). */
    var imperial: Boolean = true

    private var alertState = AlertState()

    /** elapsedRealtime when the car last moved (or tracking began), for stopping after a long rest. */
    @Volatile
    var lastMovingAt: Long = SystemClock.elapsedRealtime()
        private set

    val dashboardVisible: Boolean get() = dashboardShowing

    init {
        // Each GPS fix moves the trip on. With the signal gone there are no fixes to go by, so look every second
        // until the car counts as stopped: an OBD-II adapter still gives the speed in a tunnel.
        scope.launch {
            vehicle.speed.collectLatest { s ->
                onSpeed(s?.metersPerSecond)
                while (s == null && (drivingState.moving || obd.reading.value.speedKmh != null)) {
                    delay(NO_SIGNAL_CHECK_MS)
                    onSpeed(null)
                }
            }
        }
        // Overheating, a flat or uncharged battery, low fuel and the check engine light, said out loud. This runs
        // wherever the adapter is connected, including behind a full-screen map.
        scope.launch {
            combine(obd.reading, obd.troubleCodes) { r, c -> r to c }.collect { (reading, codes) ->
                val step = ObdAlerts.step(alertState, reading, codes, System.currentTimeMillis(), imperial)
                alertState = step.state
                if (spokenAlerts) step.speak.forEach { speaker.say(it) }
            }
        }
    }

    /** Takes in the GPS speed (null with no signal), using the car's own when an OBD-II adapter gives one. */
    private fun onSpeed(gps: Float?) {
        val reading = obd.reading.value
        val car = reading.speedKmh?.let { it / 3.6f }
        val best = car ?: gps
        if (best != null) {
            val meters = trips.feed(best, reading.fuelPercent)
            // The car's own odometer, when it reports one, wins over counting distance.
            val odometer = reading.odometerKm
            if (odometer != null) maintenance.carOdometer(odometer) else maintenance.addDistance(meters / 1000.0)
        }
        val now = SystemClock.elapsedRealtime()
        val wasMoving = drivingState.moving
        val moving = drivingState.update(gps ?: car, now)
        _moving.value = moving
        if (moving && best != null) lastMovingAt = now
        // Came to rest after driving: that's where the car is parked (until it moves again).
        if (wasMoving && !moving && (dashboardShowing || serviceRunning)) parkHere()
    }

    /** Directions on the launcher's own map started or ended. */
    fun navigationChanged(active: Boolean) {
        if (navigating == active) return
        navigating = active
        if (active) {
            if (dashboardShowing) DriveService.start(appContext, this)
        } else if (!background) DriveService.stop(appContext)
    }

    /** The dashboard came on screen. */
    fun dashboardStarted(obdAddress: String, background: Boolean) {
        dashboardShowing = true
        lastMovingAt = SystemClock.elapsedRealtime()
        this.obdAddress = obdAddress
        this.background = background
        vehicle.start()
        obd.start(obdAddress)
        if (background || navigating) DriveService.start(appContext, this)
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
    fun backgroundTurnedOff() {
        background = false
        if (!navigating) DriveService.stop(appContext)
    }

    internal fun serviceStarted() {
        serviceRunning = true
    }

    internal fun serviceStopped() {
        serviceRunning = false
        if (!dashboardShowing) stopSources()
    }

    /** True once the car has stood still for a long time with the dashboard hidden: background tracking can end. */
    internal fun idleLongEnough(nowElapsed: Long): Boolean =
        !dashboardShowing && !drivingState.moving && nowElapsed - lastMovingAt > (if (navigating) NAVIGATING_IDLE_STOP_MS else IDLE_STOP_MS)

    private fun stopSources() {
        // Tracking ends with the car off or left alone: remember where it is.
        parkHere()
        obd.stop()
        vehicle.stop()
    }

    private fun parkHere() {
        if (!rememberParking) return
        vehicle.position.value?.let { parking.park(it) }
    }

    companion object {
        /** Stand still this long with the dashboard hidden and background tracking stops, to save battery. */
        const val IDLE_STOP_MS = 10 * 60_000L
        /** On a route a long standstill is more likely a jam or a fuel stop, so directions wait longer. */
        const val NAVIGATING_IDLE_STOP_MS = 45 * 60_000L
        private const val NO_SIGNAL_CHECK_MS = 1_000L
    }
}
