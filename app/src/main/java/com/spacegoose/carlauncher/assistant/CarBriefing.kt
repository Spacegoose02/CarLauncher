package com.spacegoose.carlauncher.assistant

import com.spacegoose.carlauncher.integrations.sports.GameState
import com.spacegoose.carlauncher.integrations.sports.TeamScore
import com.spacegoose.carlauncher.integrations.weather.WeatherNow
import com.spacegoose.carlauncher.vehicle.SpeedUnit
import com.spacegoose.carlauncher.vehicle.Trip
import com.spacegoose.carlauncher.vehicle.TripComputer
import com.spacegoose.carlauncher.vehicle.maintenance.Maintenance
import com.spacegoose.carlauncher.vehicle.maintenance.MaintenanceState
import com.spacegoose.carlauncher.vehicle.obd.ObdReading
import com.spacegoose.carlauncher.vehicle.obd.TroubleCodeReport
import kotlin.math.roundToInt

/** What the launcher knows about the car and the drive when the driver speaks. */
data class CarFacts(
    val now: Long,
    /** The date and time as the driver reads it. */
    val clock: String,
    val unit: SpeedUnit,
    val carName: String = "",
    val moving: Boolean = false,
    /** An OBD-II adapter is set up, and it's connected now. */
    val adapterSetUp: Boolean = false,
    val adapterConnected: Boolean = false,
    val reading: ObdReading = ObdReading(),
    val codes: TroubleCodeReport = TroubleCodeReport(),
    val maintenance: MaintenanceState = MaintenanceState(),
    val trip: Trip? = null,
    val tankLitres: Int = 0,
    /** "Song by Artist in Wavelength", and whether it's playing. */
    val song: String? = null,
    val playing: Boolean = false,
    /** "Going to Home, 12 minutes left", from the launcher's own directions or another app's. */
    val navigation: String? = null,
    val homeSaved: Boolean = false,
    val workSaved: Boolean = false,
    val parkedSaved: Boolean = false,
    val weather: WeatherNow? = null,
    val scores: List<TeamScore> = emptyList(),
    /** Who the waiting messages are from. Never what they say. */
    val messagesFrom: List<String> = emptyList(),
)

/**
 * The car's state in words, sent along with what the driver said so Claude can answer without asking for it first.
 * No coordinates, contacts or message texts go in here. Pure, so it can be unit tested.
 */
object CarBriefing {
    fun write(f: CarFacts): String = buildString {
        val imperial = f.unit == SpeedUnit.MPH
        line("Time", f.clock)
        line("Units", if (imperial) "miles, Fahrenheit" else "kilometres, Celsius")
        line("Car", f.carName.trim().ifEmpty { "not named" })
        line("Moving", if (f.moving) "yes" else "no")
        engine(f, imperial)
        line("Odometer", if (f.maintenance.odometerSet) distance(f.maintenance.odometerKm, imperial) else "not entered")
        line(
            "Maintenance",
            Maintenance.statuses(f.maintenance, f.now).joinToString("; ") { "${it.item.name}: ${Maintenance.describe(it, imperial)}" }
                .ifEmpty { "nothing on the schedule" },
        )
        f.trip?.let { line("Trip so far", trip(it, f.tankLitres, imperial)) }
        line("Music", f.song?.let { "$it (${if (f.playing) "playing" else "paused"})" } ?: "nothing loaded")
        line("Directions", f.navigation ?: "none running")
        line(
            "Saved places",
            listOfNotNull("home".takeIf { f.homeSaved }, "work".takeIf { f.workSaved }, "parked car".takeIf { f.parkedSaved })
                .joinToString().ifEmpty { "none" },
        )
        f.weather?.let { w ->
            line("Weather", listOf(w.place, w.temp, w.label, w.hiLo, w.rainSoon.ifBlank { w.rainText }, w.alert.takeIf { w.hasAlert }.orEmpty())
                .filter { it.isNotBlank() }.joinToString(", "))
        }
        val games = f.scores.filter { it.state != GameState.NONE }
        if (games.isNotEmpty()) line("Scores", games.joinToString("; ") { "${it.name}: ${it.scoreline}, ${it.detail}" })
        line("Messages waiting", f.messagesFrom.distinct().joinToString().ifEmpty { "none" }.let { if (it == "none") it else "from $it" })
    }.trim()

    private fun StringBuilder.engine(f: CarFacts, imperial: Boolean) {
        if (!f.adapterSetUp) {
            line("Engine data", "no OBD-II adapter set up, so no codes or readings")
            return
        }
        val r = f.reading
        val readings = listOfNotNull(
            r.rpm?.let { "$it rpm" },
            r.coolantC?.let { "coolant ${temperature(it, imperial)}" },
            r.fuelPercent?.let { "fuel $it%" },
            r.batteryVolts?.let { String.format(java.util.Locale.US, "battery %.1f V", it) },
            r.engineLoadPercent?.let { "load $it%" },
            r.intakeC?.let { "intake air ${temperature(it, imperial)}" },
        ).joinToString()
        line("OBD-II adapter", if (f.adapterConnected) "connected" else "not connected; anything below is from earlier")
        line("Engine readings", readings.ifEmpty { "none" })
        val c = f.codes
        line("Check engine light", when (c.monitor?.milOn) { true -> "on"; false -> "off"; null -> "not read yet" })
        line(
            "Trouble codes",
            when {
                c.codes.isNotEmpty() -> c.codes.joinToString("; ") { code ->
                    val kinds = code.kinds.sortedBy { it.ordinal }.joinToString("/") { it.label.lowercase() }
                    "${code.code} ${code.info.summary} ($kinds)${if (code.info.urgent) " URGENT" else ""}"
                }
                c.scannedAt == 0L -> "not read yet"
                else -> "none"
            },
        )
    }

    private fun trip(t: Trip, tankLitres: Int, imperial: Boolean): String {
        val minutes = (t.movingMillis / 60_000.0).roundToInt()
        val economy = TripComputer.litresPer100Km(t, tankLitres)?.let {
            if (imperial) "${TripComputer.mpg(it).roundToInt()} mpg" else String.format(java.util.Locale.US, "%.1f L/100 km", it)
        }
        return listOfNotNull(
            String.format(java.util.Locale.US, "%.1f %s", t.distanceMeters / 1000 / (if (imperial) Maintenance.KM_PER_MILE else 1.0), if (imperial) "miles" else "km"),
            "$minutes minutes driving",
            economy,
        ).joinToString()
    }

    private fun distance(km: Double, imperial: Boolean) =
        String.format(java.util.Locale.US, "%,d %s", Math.round(if (imperial) km / Maintenance.KM_PER_MILE else km), if (imperial) "miles" else "km")

    private fun temperature(c: Int, imperial: Boolean) = if (imperial) "${(c * 9 / 5.0 + 32).roundToInt()}°F" else "$c°C"

    /** One fact on one line: line breaks in song titles and the like can't start a line of their own. */
    private fun StringBuilder.line(name: String, value: String) {
        append(name).append(": ").append(value.replace(Regex("[\\r\\n<>]+"), " ").trim()).append('\n')
    }
}
