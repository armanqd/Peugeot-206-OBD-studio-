package com.example

import com.example.core.model.UnitSystem
import com.example.obd.dtc.DtcDecoder
import com.example.obd.dtc.DtcScope
import com.example.obd.dtc.DtcStatusCategory
import com.example.obd.pid.PidRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PidAndDtcDecoderTest {

    @Test
    fun `decodes standard Mode 01 PIDs with exact sample byte sequences`() {
        // RPM: 0x1A 0xF8 -> ((26*256)+248)/4 = 6904/4 = 1726.0 rpm
        assertEquals(1726.0, PidRegistry.decodePid(0x0C, listOf(0x1A, 0xF8)).getOrThrow(), 0.01)

        // Coolant: 0x82 (130) -> 130 - 40 = 90 °C -> 194 °F
        val coolantC = PidRegistry.decodePid(0x05, listOf(0x82)).getOrThrow()
        assertEquals(90.0, coolantC, 0.01)
        val coolantDef = PidRegistry.findByPid(0x05)!!
        assertEquals(194.0, coolantDef.convertValue(coolantC, UnitSystem.IMPERIAL), 0.01)

        // Speed: 0x64 (100 km/h) -> ~62.137 mph
        val speedKmh = PidRegistry.decodePid(0x0D, listOf(0x64)).getOrThrow()
        assertEquals(100.0, speedKmh, 0.01)
        assertEquals(62.137, PidRegistry.findByPid(0x0D)!!.convertValue(speedKmh, UnitSystem.IMPERIAL), 0.05)

        // STFT: 0x80 (128) -> 0.0%, 0x88 (136) -> +6.25%
        assertEquals(0.0, PidRegistry.decodePid(0x06, listOf(0x80)).getOrThrow(), 0.01)
        assertEquals(6.25, PidRegistry.decodePid(0x06, listOf(0x88)).getOrThrow(), 0.01)

        // Timing advance: 0xA0 (160) -> 160/2 - 64 = +16.0 deg
        assertEquals(16.0, PidRegistry.decodePid(0x0E, listOf(0xA0)).getOrThrow(), 0.01)

        // MAF: 0x05 0xDC (1500) -> 15.00 g/s
        assertEquals(15.0, PidRegistry.decodePid(0x10, listOf(0x05, 0xDC)).getOrThrow(), 0.01)

        // Control Module Voltage: 0x36 0xB0 (14000) -> 14.00 V
        assertEquals(14.0, PidRegistry.decodePid(0x42, listOf(0x36, 0xB0)).getOrThrow(), 0.01)
    }

    @Test
    fun `rejects insufficient byte count for 2-byte PIDs instead of returning zero`() {
        val rpmRes = PidRegistry.decodePid(0x0C, listOf(0x1A))
        assertTrue(rpmRes.isFailure)
        val unknownRes = PidRegistry.decodePid(0xFE, listOf(0x00))
        assertTrue(unknownRes.isFailure)
    }

    @Test
    fun `decodes P, C, B, U trouble codes and classifies generic vs manufacturer-specific`() {
        assertEquals("P0116", DtcDecoder.decodeTwoBytes(0x01, 0x16))
        assertEquals("P1336", DtcDecoder.decodeTwoBytes(0x13, 0x36))
        assertEquals("C0035", DtcDecoder.decodeTwoBytes(0x40, 0x35))
        assertEquals("B1001", DtcDecoder.decodeTwoBytes(0x90, 0x01))
        assertEquals("U0100", DtcDecoder.decodeTwoBytes(0xC1, 0x00))
        assertNull(DtcDecoder.decodeTwoBytes(0x00, 0x00))

        assertEquals(DtcScope.GENERIC_SAE, DtcDecoder.classifyScope("P0116"))
        assertEquals(DtcScope.MANUFACTURER_SPECIFIC, DtcDecoder.classifyScope("P1336"))
    }

    @Test
    fun `decodes CAN Mode 03 payload with leading count byte and skips padding`() {
        // Count = 2, DTC1 = P0116 (01 16), DTC2 = P0420 (04 20)
        val dtcs = DtcDecoder.decodeDtcList(
            dataBytes = listOf(0x02, 0x01, 0x16, 0x04, 0x20),
            status = DtcStatusCategory.STORED,
            sourceEcu = "7E8"
        )
        assertEquals(2, dtcs.size)
        assertEquals("P0116", dtcs[0].code)
        assertEquals("P0420", dtcs[1].code)
        assertEquals("7E8", dtcs[0].sourceEcu)
    }
}
