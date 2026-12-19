package com.spacegoose.carlauncher

import com.spacegoose.carlauncher.vehicle.obd.AlertState
import com.spacegoose.carlauncher.vehicle.obd.DtcKind
import com.spacegoose.carlauncher.vehicle.obd.MonitorStatus
import com.spacegoose.carlauncher.vehicle.obd.ObdAlert
import com.spacegoose.carlauncher.vehicle.obd.ObdAlerts
import com.spacegoose.carlauncher.vehicle.obd.ObdReading
import com.spacegoose.carlauncher.vehicle.obd.TroubleCode
import com.spacegoose.carlauncher.vehicle.obd.TroubleCodeReport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ObdAlertsTest {
    private val none = TroubleCodeReport()

    /** Feeds the same reading every second for [seconds] and collects what was said. */
    private fun run(reading: ObdReading, seconds: Int, codes: TroubleCodeReport = none, start: AlertState = AlertState(), from: Long = 0L): Pair<AlertState, List<String>> {
        var state = start
        val said = mutableListOf<String>()
        for (i in 0..seconds) {
            val step = ObdAlerts.step(state, reading, codes, from + i * 1000L, imperial = false)
            state = step.state
            said += step.speak
        }
        return state to said
    }

    @Test fun overheatingIsSaidOnceAfterItHolds() {
        val hot = ObdReading(coolantC = 115, rpm = 900)
        assertTrue(run(hot, 3).second.isEmpty()) // a blip isn't announced
        val (state, said) = run(hot, 60)
        assertEquals(1, said.size)
        assertTrue(said[0].contains("overheating"))
        assertTrue(ObdAlert.OVERHEATING in state.active)
    }

    @Test fun hysteresisKeepsItOnJustBelowTheLine() {
        val (state, _) = run(ObdReading(coolantC = 115), 10)
        val (after, said) = run(ObdReading(coolantC = 108), 10, start = state, from = 20_000)
        assertTrue(ObdAlert.OVERHEATING in after.active)
        assertTrue(said.isEmpty())
        val (cool, _) = run(ObdReading(coolantC = 100), 1, start = after, from = 40_000)
        assertTrue(ObdAlert.OVERHEATING !in cool.active)
    }

    @Test fun notRepeatedWithinTheQuietSpell() {
        val (s1, said1) = run(ObdReading(coolantC = 115), 10)
        val (s2, _) = run(ObdReading(coolantC = 90), 1, start = s1, from = 20_000)
        val (_, said2) = run(ObdReading(coolantC = 115), 10, start = s2, from = 30_000)
        assertEquals(1, said1.size)
        assertTrue(said2.isEmpty())
        val (_, said3) = run(ObdReading(coolantC = 115), 10, start = s2, from = ObdAlerts.REPEAT_AFTER_MS + 30_000)
        assertEquals(1, said3.size)
    }

    @Test fun batteryNotChargingOnlyWithTheEngineRunning() {
        assertEquals(1, run(ObdReading(rpm = 800, batteryVolts = 12.2f), 40).second.size)
        assertTrue(run(ObdReading(rpm = 800, batteryVolts = 14.1f), 40).second.isEmpty())
        // Engine off at 12.2 V is normal for a parked car.
        assertTrue(run(ObdReading(rpm = 0, batteryVolts = 12.2f), 40).second.isEmpty())
        assertEquals(1, run(ObdReading(rpm = 0, batteryVolts = 11.5f), 40).second.size)
    }

    @Test fun checkEngineNamesTheCodeLetterByLetter() {
        val codes = TroubleCodeReport(
            codes = listOf(TroubleCode("P0420", setOf(DtcKind.STORED))),
            monitor = MonitorStatus(milOn = true, storedCount = 1),
        )
        val said = run(ObdReading(), 1, codes).second
        assertEquals(1, said.size)
        assertTrue(said[0], said[0].contains("P 0 4 2 0"))
    }

    @Test fun fahrenheitWhenImperial() {
        val s = ObdAlerts.sentence(ObdAlert.OVERHEATING, ObdReading(coolantC = 115), none, imperial = true)
        assertTrue(s, s.contains("239 degrees Fahrenheit"))
    }
}
