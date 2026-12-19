package com.spacegoose.carlauncher

import com.spacegoose.carlauncher.vehicle.BackgroundRemoval
import com.spacegoose.carlauncher.vehicle.obd.CodeExplainer
import com.spacegoose.carlauncher.vehicle.obd.DtcKind
import com.spacegoose.carlauncher.vehicle.obd.ObdHistory
import com.spacegoose.carlauncher.vehicle.obd.ObdMetric
import com.spacegoose.carlauncher.vehicle.obd.ObdReading
import com.spacegoose.carlauncher.vehicle.obd.TroubleCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ObdHistoryTest {
    @Test fun keepsOnlyTheWindowAndSkipsMissingValues() {
        var h = ObdHistory(windowMillis = 10_000)
        for (i in 0..30) h = h.add(ObdReading(rpm = 1000 + i), i * 1000L)
        val rpm = h.samples(ObdMetric.RPM)
        assertEquals(20_000L, rpm.first().atMillis)
        assertEquals(1030f, rpm.last().value)
        assertTrue(h.samples(ObdMetric.COOLANT).isEmpty())
    }

    @Test fun notMoreOftenThanTheStep() {
        var h = ObdHistory()
        h = h.add(ObdReading(rpm = 900), 0)
        h = h.add(ObdReading(rpm = 950), 100)
        assertEquals(1, h.samples(ObdMetric.RPM).size)
    }

    @Test fun flatLinesGetARange() {
        val r = ObdHistory.range(listOf(com.spacegoose.carlauncher.vehicle.obd.Sample(0, 14f)), 1f)!!
        assertEquals(13.5f, r.first)
        assertEquals(14.5f, r.second)
    }

    @Test fun backgroundCutOutFromAPlainBackdrop() {
        val w = 20
        val h = 10
        val wall = 0xFFEEEEEE.toInt()
        val car = 0xFF1C4F7A.toInt()
        val pixels = IntArray(w * h) { i -> if (i % w in 5..14 && i / w in 3..8) car else wall }
        val cut = BackgroundRemoval.cutOut(pixels, w, h)
        assertNotNull(cut)
        assertEquals(0, cut!![0])
        assertEquals(car, cut[5 * w + 10])
        // Nothing to cut: a photo of one flat colour.
        assertNull(BackgroundRemoval.cutOut(IntArray(w * h) { wall }, w, h))
    }

    @Test fun explainPromptSendsOnlyTheCodeAndCar() {
        val p = CodeExplainer.prompt(TroubleCode("P0420", setOf(DtcKind.STORED)), "2019 Mazda 3", checkEngineOn = true)
        assertTrue(p.contains("Code: P0420"))
        assertTrue(p.contains("Car: 2019 Mazda 3"))
        assertTrue(p.contains("Check engine light: on"))
        assertTrue(CodeExplainer.prompt(TroubleCode("P1234", emptySet()), "", false).contains("Car: not given"))
    }
}
