package com.example

import com.example.obd.protocol.ElmErrorType
import com.example.obd.protocol.ElmParseResult
import com.example.obd.protocol.ElmResponseParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ElmResponseParserTest {

    @Test
    fun `parses headerless compact and spaced Mode 01 RPM reply with echo`() {
        val raw = "010C\r41 0C 1A F8 \r\r>"
        val res = ElmResponseParser.parseObdResponse(raw, "010C")
        assertTrue(res is ElmParseResult.ObdFrames)
        val frame = (res as ElmParseResult.ObdFrames).frames.first()
        assertEquals(0x41, frame.serviceByte)
        assertEquals(0x0C, frame.pidByte)
        assertEquals(listOf(0x1A, 0xF8), frame.dataBytes)
    }

    @Test
    fun `parses CAN 11-bit header with PCI length byte (ATH1)`() {
        val raw = "7E8 04 41 05 7B 00\r\r>"
        val res = ElmResponseParser.parseObdResponse(raw, "0105")
        assertTrue(res is ElmParseResult.ObdFrames)
        val frame = (res as ElmParseResult.ObdFrames).frames.first()
        assertEquals("7E8", frame.sourceHeader)
        assertEquals(0x41, frame.serviceByte)
        assertEquals(0x05, frame.pidByte)
        assertEquals(0x7B, frame.dataBytes.first())
    }

    @Test
    fun `parses ISO-9141 3-byte header and verifies checksum stripping`() {
        // Header: 48 6B 10, Payload: 41 0C 0D 40, Checksum: (0x48+0x6B+0x10+0x41+0x0C+0x0D+0x40) & 0xFF = 0x5D
        val sum = (0x48 + 0x6B + 0x10 + 0x41 + 0x0C + 0x0D + 0x40) and 0xFF
        val raw = "48 6B 10 41 0C 0D 40 %02X\r>".format(sum)
        val res = ElmResponseParser.parseObdResponse(raw, "010C")
        assertTrue(res is ElmParseResult.ObdFrames)
        val frame = (res as ElmParseResult.ObdFrames).frames.first()
        assertEquals("48 6B 10", frame.sourceHeader)
        assertEquals(listOf(0x0D, 0x40), frame.dataBytes)
    }

    @Test
    fun `assembles multi-line ISO-TP VIN response`() {
        val raw = "SEARCHING...\r7E8 0: 49 02 01 56 46 33\r7E8 1: 32 41 4E 46 55 44 45\r7E8 2: 4D 4F 30 30 32 30 36\r>"
        val res = ElmResponseParser.parseObdResponse(raw, "0902")
        assertTrue(res is ElmParseResult.ObdFrames)
        val frame = (res as ElmParseResult.ObdFrames).frames.first()
        assertEquals("7E8", frame.sourceHeader)
        assertEquals(0x49, frame.serviceByte)
        assertEquals(0x02, frame.pidByte)
        val vin = ElmResponseParser.decodeVinFromDataBytes(frame.dataBytes)
        assertEquals("VF32ANFUDEMO00206", vin)
    }

    @Test
    fun `decodes supported PID bitmap accurately`() {
        // 0xBE 0x3E 0xA8 0x11 -> bit31(01)=1, bit30(02)=0, bit29(03)=1, bit28(04)=1, bit27(05)=1, bit26(06)=1, bit25(07)=1, bit24(08)=0 ... bit0(20)=1
        val set = ElmResponseParser.decodeSupportedPidBitmap(0x00, listOf(0xBE, 0x3E, 0xA8, 0x11))
        assertNotNull(set)
        assertTrue(set!!.contains(0x01))
        assertTrue(set.contains(0x05))
        assertTrue(set.contains(0x0C))
        assertTrue(set.contains(0x20))
        assertTrue(!set.contains(0x10)) // MAF unsupported
    }

    @Test
    fun `detects NO DATA, UNABLE TO CONNECT, CAN ERROR, and malformed hex`() {
        val noData = ElmResponseParser.parseObdResponse("NO DATA\r>", "0110") as ElmParseResult.Error
        assertEquals(ElmErrorType.NO_DATA, noData.errorType)

        val utc = ElmResponseParser.parseObdResponse("BUS INIT: ERROR\rUNABLE TO CONNECT\r>", "0100") as ElmParseResult.Error
        assertEquals(ElmErrorType.UNABLE_TO_CONNECT, utc.errorType)

        val canErr = ElmResponseParser.parseObdResponse("CAN ERROR\r>", "010C") as ElmParseResult.Error
        assertEquals(ElmErrorType.CAN_ERROR, canErr.errorType)

        val malformed = ElmResponseParser.parseObdResponse("41 0C ZZ XX\r>", "010C") as ElmParseResult.Error
        assertEquals(ElmErrorType.MALFORMED_FRAME, malformed.errorType)
    }

    @Test
    fun `decodes readiness monitors for spark ignition petrol ECU`() {
        // MIL ON + 2 DTCs (0x82), spark ignition + misfire/fuel/components complete (0x07), cat/evap/o2/heater supported (0x65), cat incomplete (0x01)
        val status = ElmResponseParser.decodeReadinessStatus(listOf(0x82, 0x07, 0x65, 0x01))
        assertNotNull(status)
        assertEquals(true, status!!.milOn)
        assertEquals(2, status.dtcCount)
        assertEquals(false, status.isCompressionIgnition)
        val cat = status.monitors.first { it.id == "catalyst" }
        assertEquals(true, cat.supported)
        assertEquals(false, cat.ready)
        val misfire = status.monitors.first { it.id == "misfire" }
        assertEquals(true, misfire.supported)
        assertEquals(true, misfire.ready)
        val secAir = status.monitors.first { it.id == "secondary_air" }
        assertEquals(false, secAir.supported)
    }

    @Test
    fun `rejects truncated readiness bytes instead of defaulting to zero`() {
        assertNull(ElmResponseParser.decodeReadinessStatus(listOf(0x82, 0x07)))
    }
}
