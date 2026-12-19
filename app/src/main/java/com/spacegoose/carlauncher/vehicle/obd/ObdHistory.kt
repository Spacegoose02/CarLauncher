package com.spacegoose.carlauncher.vehicle.obd

/** The values the live graphs can show, with how to read each from a reading. */
enum class ObdMetric(val label: String, val unitMetric: String, val read: (ObdReading) -> Float?) {
    RPM("RPM", "", { it.rpm?.toFloat() }),
    SPEED("Speed", "km/h", { it.speedKmh?.toFloat() }),
    COOLANT("Coolant", "°C", { it.coolantC?.toFloat() }),
    BATTERY("Battery", "V", { it.batteryVolts }),
    LOAD("Engine load", "%", { it.engineLoadPercent?.toFloat() }),
    THROTTLE("Throttle", "%", { it.throttlePercent?.toFloat() }),
    INTAKE("Intake air", "°C", { it.intakeC?.toFloat() }),
    FUEL("Fuel", "%", { it.fuelPercent?.toFloat() }),
}

/** One metric's value at one time. */
data class Sample(val atMillis: Long, val value: Float)

/**
 * The last few minutes of readings, for the live graphs. Immutable: [add] returns a new history, so it can sit in a
 * StateFlow. Pure, so it can be unit tested.
 */
class ObdHistory private constructor(
    private val series: Map<ObdMetric, List<Sample>>,
    val windowMillis: Long,
) {
    constructor(windowMillis: Long = DEFAULT_WINDOW_MS) : this(emptyMap(), windowMillis)

    fun samples(metric: ObdMetric): List<Sample> = series[metric].orEmpty()

    val isEmpty: Boolean get() = series.values.all { it.isEmpty() }

    /** Adds what [reading] has at [now] and drops samples older than the window. */
    fun add(reading: ObdReading, now: Long): ObdHistory {
        val cutoff = now - windowMillis
        val next = ObdMetric.entries.associateWith { m ->
            val old = series[m].orEmpty()
            val kept = if (old.isNotEmpty() && old.first().atMillis < cutoff) old.dropWhile { it.atMillis < cutoff } else old
            val v = m.read(reading)
            // A new sample at most every MIN_STEP_MS per metric: plenty for a graph and keeps the list short.
            if (v == null || (kept.isNotEmpty() && now - kept.last().atMillis < MIN_STEP_MS)) kept else kept + Sample(now, v)
        }
        return ObdHistory(next, windowMillis)
    }

    companion object {
        const val DEFAULT_WINDOW_MS = 5 * 60_000L
        const val MIN_STEP_MS = 500L

        /** The range a graph should cover: the samples' own, widened to at least [minSpan] so a flat line isn't noise. */
        fun range(samples: List<Sample>, minSpan: Float): Pair<Float, Float>? {
            if (samples.isEmpty()) return null
            var lo = samples.minOf { it.value }
            var hi = samples.maxOf { it.value }
            if (hi - lo < minSpan) {
                val mid = (hi + lo) / 2f
                lo = mid - minSpan / 2f
                hi = mid + minSpan / 2f
            }
            return lo to hi
        }
    }
}
