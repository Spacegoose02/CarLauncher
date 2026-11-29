package com.spacegoose.carlauncher

import com.spacegoose.carlauncher.headsup.HeadsUp
import com.spacegoose.carlauncher.vehicle.obd.ClearResult
import com.spacegoose.carlauncher.vehicle.obd.DtcDescriptions
import com.spacegoose.carlauncher.vehicle.obd.DtcKind
import com.spacegoose.carlauncher.vehicle.obd.MonitorStatus
import com.spacegoose.carlauncher.vehicle.obd.TroubleCode
import com.spacegoose.carlauncher.vehicle.obd.TroubleCodeProtocol
import com.spacegoose.carlauncher.vehicle.obd.TroubleCodeReport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TroubleCodesTest {
    @Test fun decodesEachLetter() {
        assertEquals("P0133", TroubleCodeProtocol.decode(0x01, 0x33))
        assertEquals("C0300", TroubleCodeProtocol.decode(0x43, 0x00))
        assertEquals("B1234", TroubleCodeProtocol.decode(0x92, 0x34))
        assertEquals("U0100", TroubleCodeProtocol.decode(0xC1, 0x00))
        assertEquals("P2A00", TroubleCodeProtocol.decode(0x2A, 0x00))
        assertNull(TroubleCodeProtocol.decode(0, 0))
    }

    @Test fun canSingleFrame() {
        // Count byte 2, then P0420 and P0171.
        assertEquals(listOf("P0420", "P0171"), TroubleCodeProtocol.parseCodes("43 02 04 20 01 71 \r\r>", DtcKind.STORED))
    }

    @Test fun canNoCodes() {
        assertEquals(emptyList<String>(), TroubleCodeProtocol.parseCodes("4300\r\r>", DtcKind.STORED))
        assertEquals(emptyList<String>(), TroubleCodeProtocol.parseCodes("NO DATA\r\r>", DtcKind.PENDING))
    }

    @Test fun canMultiFrame() {
        // Four codes: byte count line, then the first frame and a consecutive frame (padded with zeros).
        val answer = "00A\r0: 43 04 03 01 03 02\r1: 04 20 01 71 00 00 00\r\r>"
        assertEquals(listOf("P0301", "P0302", "P0420", "P0171"), TroubleCodeProtocol.parseCodes(answer, DtcKind.STORED))
    }

    @Test fun canTwoModulesAnswering() {
        val answer = "SEARCHING...\r43 01 03 00\r43 01 07 00\r\r>"
        assertEquals(listOf("P0300", "P0700"), TroubleCodeProtocol.parseCodes(answer, DtcKind.STORED, can = true))
    }

    @Test fun olderProtocolThreeCodesPerLine() {
        val answer = "43 01 33 00 00 00 00\r43 04 20 04 30 01 71\r>"
        assertEquals(listOf("P0133", "P0420", "P0430", "P0171"), TroubleCodeProtocol.parseCodes(answer, DtcKind.STORED))
        assertEquals(listOf("P0133"), TroubleCodeProtocol.parseCodes("43 01 33 00 00 00 00\r>", DtcKind.STORED, can = false))
    }

    @Test fun pendingAndPermanentAnswersAreTheirOwn() {
        assertEquals(listOf("P0442"), TroubleCodeProtocol.parseCodes("47 01 04 42\r>", DtcKind.PENDING))
        assertEquals(listOf("P0455"), TroubleCodeProtocol.parseCodes("4A 01 04 55\r>", DtcKind.PERMANENT))
        // An answer to the wrong mode is ignored.
        assertEquals(emptyList<String>(), TroubleCodeProtocol.parseCodes("47 01 04 42\r>", DtcKind.STORED))
    }

    @Test fun protocolNumber() {
        assertEquals(true, TroubleCodeProtocol.isCanProtocol("A6\r\r>"))
        assertEquals(true, TroubleCodeProtocol.isCanProtocol("7>"))
        assertEquals(false, TroubleCodeProtocol.isCanProtocol("A3\r>"))
        assertEquals(false, TroubleCodeProtocol.isCanProtocol("5\r>"))
        assertNull(TroubleCodeProtocol.isCanProtocol("?\r>"))
    }

    @Test fun monitorStatus() {
        // 0x83: light on, 3 codes.
        assertEquals(MonitorStatus(milOn = true, storedCount = 3), TroubleCodeProtocol.parseMonitorStatus("41 01 83 07 65 04\r>"))
        assertEquals(MonitorStatus(milOn = false, storedCount = 0), TroubleCodeProtocol.parseMonitorStatus("4101000765 04>"))
        assertNull(TroubleCodeProtocol.parseMonitorStatus("NO DATA\r>"))
    }

    @Test fun clearAnswers() {
        assertEquals(ClearResult.CLEARED, TroubleCodeProtocol.parseClear("44\r\r>"))
        assertEquals(ClearResult.REFUSED, TroubleCodeProtocol.parseClear("7F 04 22\r>"))
        assertEquals(ClearResult.NO_ANSWER, TroubleCodeProtocol.parseClear("NO DATA\r>"))
        assertEquals(ClearResult.NO_ANSWER, TroubleCodeProtocol.parseClear("?\r>"))
    }

    @Test fun mergeKeepsEveryListAndPutsStoredFirst() {
        val merged = TroubleCodeProtocol.merge(
            mapOf(
                DtcKind.PENDING to listOf("P0171", "P0442"),
                DtcKind.STORED to listOf("P0420"),
                DtcKind.PERMANENT to listOf("P0420"),
            )
        )
        assertEquals(listOf("P0420", "P0171", "P0442"), merged.map { it.code })
        assertEquals(setOf(DtcKind.STORED, DtcKind.PERMANENT), merged[0].kinds)
    }

    @Test fun descriptions() {
        assertEquals("Catalytic converter efficiency below threshold (bank 1)", DtcDescriptions.describe("P0420").title)
        assertEquals("Cylinder 3 misfire detected", DtcDescriptions.describe("P0303").title)
        assertEquals("Cylinder 12 misfire detected", DtcDescriptions.describe("P0312").title)
        assertTrue(DtcDescriptions.describe("P0303").urgent)
        assertTrue(DtcDescriptions.describe("P0524").urgent)
        assertFalse(DtcDescriptions.describe("P0420").urgent)
        assertEquals("Oxygen sensor heater circuit (bank 1, sensor 2)", DtcDescriptions.describe("P0141").title)
        assertEquals("Oxygen sensor slow response (bank 2, sensor 1)", DtcDescriptions.describe("P0153").title)
        assertEquals("Injector circuit, cylinder 4", DtcDescriptions.describe("P0204").title)
    }

    @Test fun unknownCodesStillSayWhatSystem() {
        val maker = DtcDescriptions.describe("P1456")
        assertNull(maker.title)
        assertEquals("Manufacturer-specific engine or transmission code", maker.summary)
        assertEquals("Ignition or misfire", DtcDescriptions.describe("P0399").summary)
        assertEquals("Transmission", DtcDescriptions.describe("P0799").summary)
        assertTrue(DtcDescriptions.describe("C0123").summary.startsWith("Chassis"))
        assertTrue(DtcDescriptions.describe("U1000").summary.startsWith("Manufacturer"))
    }

    @Test fun checkEngineChip() {
        assertNull(HeadsUp.checkEngine(TroubleCodeReport()))
        // Pending codes on their own don't light the dashboard.
        val pending = TroubleCodeReport(codes = listOf(TroubleCode("P0442", setOf(DtcKind.PENDING))), monitor = MonitorStatus(false, 0))
        assertNull(HeadsUp.checkEngine(pending))

        val one = TroubleCodeReport(codes = listOf(TroubleCode("P0420", setOf(DtcKind.STORED))), monitor = MonitorStatus(true, 1))
        val chip = assertNotNullAnd(HeadsUp.checkEngine(one))
        assertEquals("Check engine", chip.title)
        assertTrue(chip.detail.startsWith("P0420"))
        assertTrue(chip.urgent)

        val lightOnly = TroubleCodeReport(monitor = MonitorStatus(true, 2))
        assertEquals("2 codes", assertNotNullAnd(HeadsUp.checkEngine(lightOnly)).detail)

        // It goes first on the strip.
        assertEquals("Check engine", HeadsUp.pick(null, emptyList(), emptyList(), engine = one).first().title)
    }

    private fun <T : Any> assertNotNullAnd(value: T?): T {
        assertNotNull(value)
        return value!!
    }
}
