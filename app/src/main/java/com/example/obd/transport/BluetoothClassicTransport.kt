package com.example.obd.transport

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.Context
import com.example.core.model.AdapterType
import com.example.core.model.TransportEndpoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.OutputStream
import java.util.UUID

class BluetoothClassicTransport(
    private val context: Context,
    override val endpoint: TransportEndpoint
) : ObdTransport {

    companion object {
        val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

        @SuppressLint("MissingPermission")
        fun getBondedDevices(context: Context): List<TransportEndpoint> {
            val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
            val adapter: BluetoothAdapter = manager?.adapter ?: return emptyList()
            if (!adapter.isEnabled) return emptyList()
            return runCatching {
                adapter.bondedDevices.orEmpty()
                    .filter { it.type != BluetoothDevice.DEVICE_TYPE_LE }
                    .map { dev ->
                        TransportEndpoint(
                            id = "bt_${dev.address}",
                            name = dev.name ?: "Bluetooth Device (${dev.address})",
                            address = dev.address,
                            adapterType = AdapterType.BLUETOOTH_CLASSIC
                        )
                    }
            }.getOrDefault(emptyList())
        }
    }

    private var socket: BluetoothSocket? = null
    private var input: BufferedInputStream? = null
    private var output: OutputStream? = null

    override val isConnected: Boolean
        get() = socket?.isConnected == true

    @SuppressLint("MissingPermission")
    override suspend fun connect(timeoutMs: Long): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            disconnect()
            val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
                ?: throw IllegalStateException("Bluetooth service unavailable")
            val adapter = manager.adapter ?: throw IllegalStateException("Bluetooth adapter missing")
            if (!adapter.isEnabled) throw IllegalStateException("Bluetooth is turned off")

            runCatching { adapter.cancelDiscovery() }
            val device = adapter.getRemoteDevice(endpoint.address)

            val rfcomm = try {
                device.createRfcommSocketToServiceRecord(SPP_UUID).also { it.connect() }
            } catch (primary: Exception) {
                // Fallback for certain ELM327 clones that misadvertise SDP channel
                val fallback = device.createInsecureRfcommSocketToServiceRecord(SPP_UUID)
                fallback.connect()
                fallback
            }

            socket = rfcomm
            input = BufferedInputStream(rfcomm.inputStream)
            output = rfcomm.outputStream
        }
    }

    override suspend fun disconnect() = withContext(Dispatchers.IO) {
        runCatching { input?.close() }
        runCatching { output?.close() }
        runCatching { socket?.close() }
        input = null
        output = null
        socket = null
    }

    override suspend fun exchangeCommand(command: String, timeoutMs: Long): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val sock = socket ?: throw IllegalStateException("Bluetooth SPP not connected")
                if (!sock.isConnected) throw IllegalStateException("Bluetooth SPP socket disconnected")
                val out = output ?: throw IllegalStateException("Bluetooth output stream null")
                val inp = input ?: throw IllegalStateException("Bluetooth input stream null")

                while (inp.available() > 0) {
                    inp.read()
                }
                out.write("${command.trim()}\r".toByteArray(Charsets.US_ASCII))
                out.flush()

                val sb = StringBuilder()
                val deadline = System.currentTimeMillis() + timeoutMs
                while (System.currentTimeMillis() < deadline) {
                    if (inp.available() > 0) {
                        val b = inp.read()
                        if (b == -1) throw IllegalStateException("Bluetooth stream closed")
                        val ch = b.toChar()
                        sb.append(ch)
                        if (ch == '>') return@runCatching sb.toString()
                    } else {
                        Thread.sleep(8)
                    }
                }
                throw IllegalStateException("Timed out waiting for '>' prompt over Bluetooth SPP")
            }
        }
}
