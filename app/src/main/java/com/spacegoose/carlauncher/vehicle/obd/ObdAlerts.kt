package com.spacegoose.carlauncher.vehicle.obd

/** Something about the car worth saying out loud. */
enum class ObdAlert {
    OVERHEATING,
    BATTERY_NOT_CHARGING,
    BATTERY_LOW,
    FUEL_LOW,
    CHECK_ENGINE,
}

/** What [ObdAlerts] remembers between readings. */
data class AlertState(
    /** Alerts whose condition holds now (after it has held long enough). */
    val active: Set<ObdAlert> = emptySet(),
    /** When each condition started holding, while it waits out [ObdAlerts.holdMillis]. */
    val pendingSince: Map<ObdAlert, Long> = emptyMap(),
    val lastSpokenAt: Map<ObdAlert, Long> = emptyMap(),
)

/** The next state, and the sentences to speak now. */
data class AlertStep(val state: AlertState, val speak: List<String>)

/**
 * Spoken warnings from the engine data: overheating, a battery that isn't charging or is running flat, low fuel,
 * and the check engine light coming on. Each is said once when it starts (after holding for a few seconds, so a
 * blip isn't announced), then again only after a long quiet spell. Thresholds have a gap between on and off, so a
 * value sitting on the line doesn't flap. Pure, so it can be unit tested.
 */
object ObdAlerts {
    const val OVERHEAT_ON_C = 112
    const val OVERHEAT_OFF_C = 105
    /** Engine running and the battery below this: the alternator isn't charging it. */
    const val CHARGING_ON_V = 12.6f
    const val CHARGING_OFF_V = 13.0f
    /** Engine off and the battery below this: it may not start the car next time. */
    const val LOW_ON_V = 11.9f
    const val LOW_OFF_V = 12.3f
    const val FUEL_ON_PERCENT = 10
    const val FUEL_OFF_PERCENT = 15
    /** Rpm above this counts as the engine running. */
    const val RUNNING_RPM = 400
    /** Say the same alert again at most this often while it lasts or comes back. */
    const val REPEAT_AFTER_MS = 15 * 60_000L

    fun holdMillis(alert: ObdAlert): Long = when (alert) {
        ObdAlert.OVERHEATING -> 5_000L
        ObdAlert.BATTERY_NOT_CHARGING, ObdAlert.BATTERY_LOW -> 30_000L
        ObdAlert.FUEL_LOW -> 20_000L
        ObdAlert.CHECK_ENGINE -> 0L
    }

    fun step(
        state: AlertState,
        reading: ObdReading,
        codes: TroubleCodeReport,
        now: Long,
        imperial: Boolean,
    ): AlertStep {
        val holding = conditions(state.active + state.pendingSince.keys, reading, codes)
        val pending = state.pendingSince.filterKeys { it in holding }.toMutableMap()
        val active = mutableSetOf<ObdAlert>()
        val spoken = state.lastSpokenAt.toMutableMap()
        val speak = mutableListOf<String>()
        for (alert in holding) {
            if (alert in state.active) {
                active += alert
                continue
            }
            val since = pending.getOrPut(alert) { now }
            if (now - since < holdMillis(alert)) continue
            pending.remove(alert)
            active += alert
            val last = spoken[alert]
            if (last == null || now - last >= REPEAT_AFTER_MS) {
                spoken[alert] = now
                speak += sentence(alert, reading, codes, imperial)
            }
        }
        return AlertStep(AlertState(active, pending, spoken), speak)
    }

    /** Which conditions hold now, most serious first. [wasOn] are the ones already on or waiting, which use the "off" thresholds. */
    internal fun conditions(wasOn: Set<ObdAlert>, r: ObdReading, codes: TroubleCodeReport): List<ObdAlert> {
        val out = mutableListOf<ObdAlert>()
        r.coolantC?.let { c ->
            if (c >= (if (ObdAlert.OVERHEATING in wasOn) OVERHEAT_OFF_C else OVERHEAT_ON_C)) out += ObdAlert.OVERHEATING
        }
        val volts = r.batteryVolts
        val running = (r.rpm ?: 0) > RUNNING_RPM
        if (volts != null && volts > 5f) { // under 5 V is the adapter misreading, not a real battery
            if (running && volts < (if (ObdAlert.BATTERY_NOT_CHARGING in wasOn) CHARGING_OFF_V else CHARGING_ON_V)) {
                out += ObdAlert.BATTERY_NOT_CHARGING
            }
            if (r.rpm == 0 && volts < (if (ObdAlert.BATTERY_LOW in wasOn) LOW_OFF_V else LOW_ON_V)) out += ObdAlert.BATTERY_LOW
        }
        r.fuelPercent?.let { f ->
            if (f <= (if (ObdAlert.FUEL_LOW in wasOn) FUEL_OFF_PERCENT else FUEL_ON_PERCENT)) out += ObdAlert.FUEL_LOW
        }
        if (codes.checkEngine) out += ObdAlert.CHECK_ENGINE
        return out
    }

    fun sentence(alert: ObdAlert, r: ObdReading, codes: TroubleCodeReport, imperial: Boolean): String = when (alert) {
        ObdAlert.OVERHEATING -> {
            val c = r.coolantC ?: OVERHEAT_ON_C
            val temp = if (imperial) "${c * 9 / 5 + 32} degrees Fahrenheit" else "$c degrees"
            "Warning. The engine is overheating, coolant at $temp. Pull over when it's safe and turn the engine off."
        }
        ObdAlert.BATTERY_NOT_CHARGING ->
            "The battery isn't charging. It's at ${volts(r.batteryVolts)} volts with the engine running. Have the alternator checked soon."
        ObdAlert.BATTERY_LOW -> "The car battery is low, ${volts(r.batteryVolts)} volts. It may not start next time."
        ObdAlert.FUEL_LOW -> "Fuel is low, ${r.fuelPercent ?: FUEL_ON_PERCENT} percent left."
        ObdAlert.CHECK_ENGINE -> {
            val first = codes.codes.firstOrNull()
            when {
                first == null -> "The check engine light came on."
                first.info.urgent -> "The check engine light came on: ${spell(first.code)}, ${first.info.summary}. ${DtcDescriptions.URGENT_ADVICE}"
                else -> "The check engine light came on: ${spell(first.code)}, ${first.info.summary}."
            }
        }
    }

    private fun volts(v: Float?): String = if (v == null) "low" else String.format(java.util.Locale.US, "%.1f", v)

    /** "P0420" read out as "P 0 4 2 0", so the voice doesn't say "P four hundred twenty". */
    fun spell(code: String): String = code.toCharArray().joinToString(" ")
}
