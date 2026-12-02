package com.example

import com.example.core.model.AdapterType
import com.example.core.model.ConnectionStage
import com.example.core.model.DataQualityState
import com.example.core.model.PollingRateProfile
import com.example.core.model.TransportEndpoint
import com.example.obd.dtc.DtcStatusCategory
import com.example.obd.polling.PollingScheduler
import com.example.obd.protocol.ElmAdapterClient
import com.example.obd.protocol.ObdService
import com.example.obd.transport.DemoObdTransport
import com.example.obd.transport.ObdTransport
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private class ScriptedFakeTransport(
    private val responder: suspend (String) -> Result<String>
) : ObdTransport {
    override val endpoint = TransportEndpoint("fake", "Fake Adapter", "00:00", AdapterType.BLUETOOTH_CLASSIC)
    override var isConnected: Boolean = false

    override suspend fun connect(timeoutMs: Long): Result<Unit> {
        isConnected = true
        return Result.success(Unit)
    }

    override suspend fun disconnect() {
        isConnected = false
    }

    override suspend fun exchangeCommand(command: String, timeoutMs: Long): Result<String> =
        responder(command)
}

class ProtocolAndPollingReliabilityTest {

    @Test
    fun `distinguishes adapter connection from missing vehicle ECU response`() = runBlocking {
        val fake = ScriptedFakeTransport { cmd ->
            when {
                cmd.startsWith("AT") -> Result.success("OK\r>")
                cmd == "0100" -> Result.success("UNABLE TO CONNECT\r>")
                else -> Result.success("NO DATA\r>")
            }
        }
        val client = ElmAdapterClient()
        val initRes = client.connectAndInitialize(fake)
        assertTrue(initRes.isSuccess)
        assertEquals(ConnectionStage.ADAPTER_READY_NO_VEHICLE, client.connectionStage.value)

        val probeRes = client.probeVehicleConnection()
        assertTrue(probeRes.isFailure)
        assertEquals(ConnectionStage.ADAPTER_READY_NO_VEHICLE, client.connectionStage.value)
    }

    @Test
    fun `demo mode exercises supported PID discovery, DTC read, and confirmed Mode 04 clear`() = runBlocking {
        val demo = DemoObdTransport()
        val client = ElmAdapterClient()
        val service = ObdService(client)

        assertTrue(client.connectAndInitialize(demo).isSuccess)
        assertTrue(client.probeVehicleConnection().isSuccess)
        assertEquals(ConnectionStage.CONNECTED_VEHICLE, client.connectionStage.value)

        val supported = service.discoverSupportedMode01Pids(isDemo = true).getOrThrow()
        assertTrue(supported.contains(0x0C)) // RPM supported
        assertFalse(supported.contains(0x10)) // MAF intentionally unsupported like TU5JP4

        val storedBefore = service.readDtcs(DtcStatusCategory.STORED).getOrThrow()
        assertEquals(1, storedBefore.size)
        assertEquals("P0116", storedBefore.first().code)

        // Confirmed Mode 04 clear resets stored/pending DTCs and readiness
        assertTrue(service.clearEmissionDtcsConfirmed("USER_CONFIRMED_MODE_04").isSuccess)
        val storedAfter = service.readDtcs(DtcStatusCategory.STORED).getOrThrow()
        assertEquals(0, storedAfter.size)
    }

    @Test
    fun `polling marks unsupported PIDs explicitly and transitions valid readings to STALE on dropout`() = runBlocking {
        var failBus = false
        val fake = ScriptedFakeTransport { cmd ->
            if (failBus && cmd == "010C") {
                return@ScriptedFakeTransport Result.failure(IllegalStateException("Timed out waiting for '>' prompt"))
            }
            when (cmd) {
                "ATZ" -> Result.success("ELM327 v1.5\r>")
                "ATI", "ATE0", "ATL0", "ATS0", "ATH1", "ATAL", "ATSP0", "ATDP" -> Result.success("OK\r>")
                "ATRV" -> Result.success("13.8V\r>")
                "0100" -> Result.success("41 00 00 10 00 00\r>") // Only PID 0x0C (RPM) supported
                "010C" -> Result.success("41 0C 0C 80\r>") // 800 rpm
                else -> Result.success("NO DATA\r>")
            }
        }
        val client = ElmAdapterClient().apply {
            commandTimeoutMs = 400L
            maxRetries = 0
        }
        val service = ObdService(client)
        val scheduler = PollingScheduler(client, service)

        client.connectAndInitialize(fake)
        client.probeVehicleConnection()
        val supported = service.discoverSupportedMode01Pids(isDemo = false).getOrThrow()

        scheduler.updateConfiguration(PollingRateProfile.HIGH, staleMs = 1000L, smoothing = false, alpha = 0.5)
        scheduler.updateSupportedAndSelectedPids(supported, setOf(0x0C, 0x10), isDemo = false)

        // Unsupported PID 0x10 must be explicitly marked UNSUPPORTED (never 0)
        assertEquals(DataQualityState.UNSUPPORTED, scheduler.readings.value[0x10]?.qualityState)

        var interruptions = 0
        scheduler.start(
            scope = this,
            onNewValidReading = {},
            onConnectionInterrupted = { interruptions++ }
        )

        delay(250L)
        val liveRpm = scheduler.readings.value[0x0C]
        assertEquals(DataQualityState.SUPPORTED_VALID, liveRpm?.qualityState)
        assertEquals(800.0, liveRpm?.metricValue ?: 0.0, 0.1)

        // Simulate bus dropout -> watchdog marks reading STALE
        failBus = true
        delay(1850L)
        assertEquals(DataQualityState.STALE, scheduler.readings.value[0x0C]?.qualityState)
        assertTrue(interruptions >= 1)
        scheduler.stop()
    }
}
