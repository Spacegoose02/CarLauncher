package com.spacegoose.carlauncher.vehicle.maintenance

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * One thing to look after: an oil change, a filter, insurance renewal. It comes due every [everyKm] of driving,
 * every [everyDays], or whichever comes first when both are set.
 */
@Serializable
data class MaintenanceItem(
    val id: String,
    val name: String,
    val emoji: String = "🔧",
    val everyKm: Double? = null,
    val everyDays: Int? = null,
    /** The odometer (km) and the time (epoch ms) when it was last done; null when never recorded. */
    val doneAtKm: Double? = null,
    val doneAtMillis: Long? = null,
)

/** Everything the maintenance tracker keeps: the car's odometer and the schedule. */
@Serializable
data class MaintenanceState(
    /** The car's odometer in km, as set by the person (or read from the car) plus everything driven since. */
    val odometerKm: Double = 0.0,
    /** False until the person enters the odometer or the car reports it; until then distances count from zero. */
    val odometerSet: Boolean = false,
    val items: List<MaintenanceItem> = Maintenance.defaults(),
)

enum class DueLevel { OK, SOON, DUE }

/** How close one item is to being due. Remaining values go negative once overdue; null when that measure isn't used. */
data class DueStatus(
    val item: MaintenanceItem,
    val level: DueLevel,
    val kmLeft: Double?,
    val daysLeft: Long?,
    /** 0 just done, 1 due now, above 1 overdue: the furthest along of distance and time. */
    val progress: Float,
) {
    /** False until the person records when it was last done: there's nothing to count from yet. */
    val recorded: Boolean get() = item.doneAtKm != null || item.doneAtMillis != null
}

/** The schedule arithmetic. Pure, so it can be unit tested. */
object Maintenance {
    /** "Soon" in the last 10% of the interval, or the last 500 km / 14 days, whichever warns first. */
    const val SOON_FRACTION = 0.9
    const val SOON_KM = 500.0
    const val SOON_DAYS = 14L
    private const val DAY_MS = 24 * 60 * 60 * 1000L
    const val KM_PER_MILE = 1.609344

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun decode(text: String?): MaintenanceState =
        if (text.isNullOrBlank()) MaintenanceState() else runCatching { json.decodeFromString(MaintenanceState.serializer(), text) }.getOrElse { MaintenanceState() }

    fun encode(state: MaintenanceState): String = json.encodeToString(MaintenanceState.serializer(), state)

    /** The usual schedule, in round numbers for whichever unit the person uses. Items start as never done. */
    fun defaults(imperial: Boolean = true): List<MaintenanceItem> {
        fun dist(miles: Int, km: Int) = if (imperial) miles * KM_PER_MILE else km.toDouble()
        return listOf(
            MaintenanceItem("oil", "Oil change", "🛢️", everyKm = dist(5_000, 8_000), everyDays = 180),
            MaintenanceItem("tires", "Tire rotation", "🔄", everyKm = dist(6_000, 10_000)),
            MaintenanceItem("air_filter", "Engine air filter", "🌬️", everyKm = dist(15_000, 25_000), everyDays = 365),
            MaintenanceItem("cabin_filter", "Cabin air filter", "🍃", everyKm = dist(15_000, 25_000), everyDays = 365),
            MaintenanceItem("brakes", "Brake check", "🛑", everyKm = dist(12_000, 20_000), everyDays = 365),
            MaintenanceItem("insurance", "Insurance renewal", "📄", everyDays = 365),
            MaintenanceItem("registration", "Registration", "🪪", everyDays = 365),
        )
    }

    /**
     * Where [item] stands at [odometerKm] and [now]. Each measure counts from when it was last done; one never
     * recorded (no date, or no odometer reading) isn't counted, rather than guessed.
     */
    fun status(item: MaintenanceItem, odometerKm: Double, now: Long): DueStatus {
        val kmLeft = item.everyKm?.takeIf { it > 0 }?.let { every -> item.doneAtKm?.let { it + every - odometerKm } }
        val daysLeft = item.everyDays?.takeIf { it > 0 }?.let { every ->
            item.doneAtMillis?.let { done -> Math.floorDiv(done + every * DAY_MS - now, DAY_MS) }
        }
        val kmProgress = kmLeft?.let { 1.0 - it / item.everyKm!! }
        val dayProgress = daysLeft?.let { 1.0 - it.toDouble() / item.everyDays!! }
        val progress = listOfNotNull(kmProgress, dayProgress).maxOrNull() ?: 0.0
        val due = (kmLeft != null && kmLeft <= 0) || (daysLeft != null && daysLeft <= 0)
        val soon = progress >= SOON_FRACTION ||
            (kmLeft != null && kmLeft <= SOON_KM) || (daysLeft != null && daysLeft <= SOON_DAYS)
        val level = when {
            due -> DueLevel.DUE
            soon -> DueLevel.SOON
            else -> DueLevel.OK
        }
        return DueStatus(item, level, kmLeft, daysLeft, progress.toFloat().coerceAtLeast(0f))
    }

    /** Every item, most urgent first. */
    fun statuses(state: MaintenanceState, now: Long): List<DueStatus> =
        state.items.map { status(it, state.odometerKm, now) }.sortedByDescending { it.progress }

    /** Marks [id] done now, at the current odometer. */
    fun markDone(state: MaintenanceState, id: String, now: Long): MaintenanceState =
        state.copy(items = state.items.map { if (it.id == id) it.copy(doneAtKm = state.odometerKm, doneAtMillis = now) else it })

    /** Adds driven distance (from the trip computer). Negative or absurd jumps are ignored. */
    fun addDistance(state: MaintenanceState, km: Double): MaintenanceState =
        if (km <= 0.0 || km > MAX_STEP_KM) state else state.copy(odometerKm = state.odometerKm + km)

    /**
     * The person typed the car's odometer. Items recorded against the old count keep the same distance since they
     * were done, so correcting the odometer doesn't make anything due.
     */
    fun setOdometer(state: MaintenanceState, km: Double): MaintenanceState {
        if (km < 0) return state
        val shift = km - state.odometerKm
        return state.copy(
            odometerKm = km,
            odometerSet = true,
            items = state.items.map { it.copy(doneAtKm = it.doneAtKm?.plus(shift)) },
        )
    }

    /** The car reported its own odometer: trust it when it's sensible (not a step backwards or a huge jump). */
    fun carOdometer(state: MaintenanceState, km: Double): MaintenanceState {
        if (km <= 0) return state
        if (!state.odometerSet) return setOdometer(state, km)
        val diff = km - state.odometerKm
        return if (diff in -5.0..MAX_STEP_KM) state.copy(odometerKm = km) else state
    }

    fun upsert(state: MaintenanceState, item: MaintenanceItem): MaintenanceState =
        if (state.items.any { it.id == item.id }) state.copy(items = state.items.map { if (it.id == item.id) item else it })
        else state.copy(items = state.items + item)

    fun remove(state: MaintenanceState, id: String): MaintenanceState = state.copy(items = state.items.filterNot { it.id == id })

    /** A short line for a card or chip: "Due now", "in 420 mi", "in 12 days", "3 days overdue". */
    fun describe(s: DueStatus, imperial: Boolean): String {
        val dist = s.kmLeft?.let { km ->
            val v = String.format(java.util.Locale.getDefault(), "%,d", Math.round(kotlin.math.abs(if (imperial) km / KM_PER_MILE else km)))
            val u = if (imperial) "mi" else "km"
            if (km <= 0) "$v $u overdue" else "in $v $u"
        }
        val days = s.daysLeft?.let { d ->
            when {
                d < 0 -> "${-d} ${if (d == -1L) "day" else "days"} overdue"
                d == 0L -> "due today"
                d == 1L -> "tomorrow"
                d < 60 -> "in $d days"
                else -> "in ${d / 30} months"
            }
        }
        // Whichever is nearer to due is the one that matters.
        val kmFrac = s.kmLeft?.let { it / s.item.everyKm!! }
        val dayFrac = s.daysLeft?.let { it.toDouble() / s.item.everyDays!! }
        return when {
            !s.recorded -> "Not recorded yet"
            dist != null && days != null -> if (kmFrac!! <= dayFrac!!) dist else days
            else -> dist ?: days ?: "No schedule"
        }
    }

    /** Odometer steps bigger than this (km) in one go are glitches, not driving. */
    private const val MAX_STEP_KM = 2_000.0
}
