package com.spacegoose.carlauncher

import com.spacegoose.carlauncher.headsup.HeadsUp
import com.spacegoose.carlauncher.vehicle.maintenance.DueLevel
import com.spacegoose.carlauncher.vehicle.maintenance.Maintenance
import com.spacegoose.carlauncher.vehicle.maintenance.MaintenanceItem
import com.spacegoose.carlauncher.vehicle.maintenance.MaintenanceState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MaintenanceTest {
    @org.junit.Before fun englishNumbers() = java.util.Locale.setDefault(java.util.Locale.US)

    private val day = 24 * 60 * 60 * 1000L
    private val now = 1_800_000_000_000L
    private val oil = MaintenanceItem("oil", "Oil change", everyKm = 8000.0, everyDays = 180)

    @Test fun neverRecordedIsntGuessed() {
        val s = Maintenance.status(oil, 60_000.0, now)
        assertFalse(s.recorded)
        assertEquals(DueLevel.OK, s.level)
        assertEquals("Not recorded yet", Maintenance.describe(s, imperial = false))
    }

    @Test fun distanceAndDate() {
        val done = oil.copy(doneAtKm = 50_000.0, doneAtMillis = now - 30 * day)
        val ok = Maintenance.status(done, 52_000.0, now)
        assertEquals(DueLevel.OK, ok.level)
        assertEquals(6000.0, ok.kmLeft!!, 0.01)
        assertEquals(150L, ok.daysLeft)
        assertEquals("in 6,000 km", Maintenance.describe(ok, imperial = false))

        val soon = Maintenance.status(done, 57_700.0, now)
        assertEquals(DueLevel.SOON, soon.level)

        val due = Maintenance.status(done, 58_200.0, now)
        assertEquals(DueLevel.DUE, due.level)
        assertEquals("200 km overdue", Maintenance.describe(due, imperial = false))
    }

    @Test fun dateComesDueFirst() {
        val done = oil.copy(doneAtKm = 50_000.0, doneAtMillis = now - 179 * day)
        val s = Maintenance.status(done, 51_000.0, now)
        assertEquals(DueLevel.SOON, s.level)
        assertEquals("tomorrow", Maintenance.describe(s, imperial = false))
    }

    @Test fun markDoneAndDrive() {
        var state = MaintenanceState(odometerKm = 10_000.0, odometerSet = true, items = listOf(oil))
        state = Maintenance.markDone(state, "oil", now)
        state = Maintenance.addDistance(state, 1_000.0)
        val s = Maintenance.statuses(state, now).single()
        assertEquals(7000.0, s.kmLeft!!, 0.01)
        // Glitches don't count.
        assertEquals(state, Maintenance.addDistance(state, -5.0))
        assertEquals(state, Maintenance.addDistance(state, 50_000.0))
    }

    @Test fun correctingTheOdometerKeepsDistanceSinceDone() {
        var state = MaintenanceState(odometerKm = 1_000.0, items = listOf(oil.copy(doneAtKm = 500.0, doneAtMillis = now)))
        state = Maintenance.setOdometer(state, 80_000.0)
        assertTrue(state.odometerSet)
        assertEquals(7500.0, Maintenance.statuses(state, now).single().kmLeft!!, 0.01)
    }

    @Test fun carOdometerIsTrustedWhenSensible() {
        val state = MaintenanceState(odometerKm = 80_000.0, odometerSet = true)
        assertEquals(80_012.0, Maintenance.carOdometer(state, 80_012.0).odometerKm, 0.01)
        assertEquals(state, Maintenance.carOdometer(state, 10.0))
        val fresh = Maintenance.carOdometer(MaintenanceState(), 42_000.0)
        assertTrue(fresh.odometerSet)
    }

    @Test fun miles() {
        val done = oil.copy(everyKm = 5000 * Maintenance.KM_PER_MILE, doneAtKm = 0.0, doneAtMillis = now)
        val s = Maintenance.status(done, 4580 * Maintenance.KM_PER_MILE, now)
        assertEquals("in 420 mi", Maintenance.describe(s, imperial = true))
    }

    @Test fun savedStateRoundTrips() {
        val state = MaintenanceState(odometerKm = 1234.5, odometerSet = true, items = listOf(oil.copy(doneAtMillis = now)))
        assertEquals(state, Maintenance.decode(Maintenance.encode(state)))
        assertEquals(MaintenanceState(), Maintenance.decode("not json"))
    }

    @Test fun headsUpChipNamesTheMostUrgent() {
        val state = MaintenanceState(
            odometerKm = 60_000.0,
            items = listOf(
                oil.copy(doneAtKm = 51_000.0, doneAtMillis = now),
                MaintenanceItem("ins", "Insurance renewal", everyDays = 365, doneAtMillis = now - 360 * day),
                MaintenanceItem("tires", "Tire rotation", everyKm = 10_000.0),
            ),
        )
        val chip = HeadsUp.maintenance(Maintenance.statuses(state, now), imperial = false)
        assertNotNull(chip)
        assertEquals("Oil change +1", chip!!.title)
        assertTrue(chip.urgent)
        val fine = MaintenanceState(items = listOf(oil.copy(doneAtKm = 0.0, doneAtMillis = now)))
        assertNull(HeadsUp.maintenance(Maintenance.statuses(fine, now), imperial = false))
    }
}
