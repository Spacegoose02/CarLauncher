package com.spacegoose.carlauncher.vehicle.maintenance

import com.spacegoose.carlauncher.settings.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * The maintenance schedule and the odometer it counts from. Distance comes from the trip computer as the car
 * drives (or from the car itself when it reports its odometer). Saved in the settings store, so backups carry it.
 */
class MaintenanceRepository(private val settings: SettingsRepository) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(MaintenanceState())
    val state: StateFlow<MaintenanceState> = _state.asStateFlow()
    @Volatile private var loaded = false
    private var pendingSave: Job? = null

    init {
        scope.launch { reload() }
    }

    /** Reads the saved schedule again, e.g. after a settings backup was restored. */
    suspend fun reload() {
        val saved = runCatching { settings.readMaintenance() }.getOrNull()
        // Distance driven before loading finished is kept on top of the saved odometer.
        val early = if (loaded) 0.0 else _state.value.odometerKm
        _state.value = Maintenance.decode(saved).let { s -> if (early > 0) Maintenance.addDistance(s, early) else s }
        loaded = true
    }

    /** Driven distance from the trip computer. Saved now and then rather than every metre. */
    fun addDistance(km: Double) {
        if (km <= 0) return
        _state.update { Maintenance.addDistance(it, km) }
        saveSoon(DRIVE_SAVE_DELAY_MS)
    }

    /** The odometer the car itself reported (OBD-II PID A6). */
    fun carOdometer(km: Double) {
        val before = _state.value
        _state.update { Maintenance.carOdometer(it, km) }
        if (_state.value != before) saveSoon(DRIVE_SAVE_DELAY_MS)
    }

    fun setOdometer(km: Double) = change { Maintenance.setOdometer(it, km) }
    fun markDone(id: String) = change { Maintenance.markDone(it, id, System.currentTimeMillis()) }
    fun upsert(item: MaintenanceItem) = change { Maintenance.upsert(it, item) }
    fun remove(id: String) = change { Maintenance.remove(it, id) }

    private fun change(transform: (MaintenanceState) -> MaintenanceState) {
        _state.update(transform)
        saveSoon(0L)
    }

    private fun saveSoon(delayMs: Long) {
        if (delayMs > 0 && pendingSave?.isActive == true) return
        pendingSave?.cancel()
        pendingSave = scope.launch {
            delay(delayMs)
            while (!loaded) delay(100)
            runCatching { settings.saveMaintenance(Maintenance.encode(_state.value)) }
        }
    }

    private companion object {
        const val DRIVE_SAVE_DELAY_MS = 60_000L
    }
}
