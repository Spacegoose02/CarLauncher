package com.spacegoose.carlauncher

import com.spacegoose.carlauncher.vehicle.Trip
import com.spacegoose.carlauncher.vehicle.TripComputer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class TripComputerTest {
    private fun drive(start: Trip, mps: Float, seconds: Int, fuel: Int? = null): Trip {
        var t = start
        repeat(seconds) { t = TripComputer.update(t, mps, fuel, t.lastAt + 1000) }
        return t
    }

    @Test fun distanceAndTimeAddUp() {
        val t = drive(Trip(startedAt = 0), 20f, 120)
        assertEquals(2400.0, t.distanceMeters, 0.01)
        assertEquals(120_000L, t.movingMillis)
        assertEquals(20f, TripComputer.averageMetersPerSecond(t)!!, 0.01f)
        assertEquals(20f, t.maxMetersPerSecond)
    }

    @Test fun stoppedAndGapsDontCount() {
        val parked = drive(Trip(startedAt = 0), 0.3f, 30)
        assertEquals(0.0, parked.distanceMeters, 0.0)
        val afterGap = TripComputer.update(parked, 30f, null, parked.lastAt + 60_000)
        assertEquals(0.0, afterGap.distanceMeters, 0.0)
        assertNull(TripComputer.averageMetersPerSecond(afterGap))
    }

    @Test fun newTripAfterALongStop() {
        val t = Trip(startedAt = 0, lastAt = 1000)
        assertSame(t, TripComputer.current(t, 1000 + 60_000))
        assertEquals(TripComputer.NEW_TRIP_AFTER_MS + 2000, TripComputer.current(t, TripComputer.NEW_TRIP_AFTER_MS + 2000).startedAt)
    }

    @Test fun fuelAndEconomy() {
        var t = drive(Trip(startedAt = 0), 25f, 10, fuel = 80)
        t = drive(t, 25f, 400, fuel = 76) // 10 km, 4% of a 50 L tank = 2 L
        assertEquals(4, TripComputer.fuelUsedPercent(t))
        val l100 = TripComputer.litresPer100Km(t, 50)!!
        assertEquals(19.5, l100, 0.6)
        assertNull(TripComputer.litresPer100Km(t, 0))
        assertTrue(TripComputer.mpg(10.0) in 23.4..23.6)
    }

    @Test fun fillUpKeepsFuelUsed() {
        var t = drive(Trip(startedAt = 0), 25f, 5, fuel = 50)
        t = drive(t, 25f, 5, fuel = 47)
        t = drive(t, 0f, 5, fuel = 95)
        assertEquals(3, TripComputer.fuelUsedPercent(t))
    }
}
