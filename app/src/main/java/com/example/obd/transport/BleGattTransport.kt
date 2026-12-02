package com.example.obd.transport

import android.annotation.SuppressLint
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.os.Build
import com.example.core.model.TransportEndpoint
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeout
import java.util.UUID

/**
 * Bluetooth Low Energy GATT transport supporting common ELM327/STN BLE profiles:
 * - Vgate/Veepeak/ELM BLE: Service FFF0, Notify FFF1, Write FFF2 (or bidirectional FFF1)
 * - Nordic UART (NUS): Service 6E400001-B5A3-F393-E0A9-E50E24DCCA9E
 * - HM-10 / Generic BLE: Service FFE0, Char FFE1
 * - ISSC Transparent UART: Service 49535343-FE7D-4AE5-8FA9-9FAFD205E455
 */
class BleGattTransport(
    private val context: Context,
    override val endpoint: TransportEndpoint
) : ObdTransport {

    companion object {
        private val CCCD_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
        private val CANDIDATE_SERVICES = listOf(
            UUID.fromString("0000fff0-0000-1000-8000-00805f9b34fb"),
            UUID.fromString("0000ffe0-0000-1000-8000-00805f9b34fb"),
            UUID.fromString("6e400001-b5a3-f393-e0a9-e50e24dcca9e"),
            UUID.fromString("49535343-fe7d-4ae5-8fa9-9fafd205e455"),
            UUID.fromString("e7810a71-73ae-499d-8c15-faa9aef0c3f2")
        )
    }

    private var gatt: BluetoothGatt? = null
    private var writeChar: BluetoothGattCharacteristic? = null
    private var notifyChar: BluetoothGattCharacteristic? = null
    @Volatile private var connected = false
    @Volatile private var latestRssi: Int? = endpoint.rssiDbm

    private var connectDeferred: CompletableDeferred<Unit>? = null
    private var responseDeferred: CompletableDeferred<String>? = null
    private val rxBuffer = StringBuilder()

    override val isConnected: Boolean get() = connected

    private val gattCallback = object : BluetoothGattCallback() {
        @SuppressLint("MissingPermission")
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                g.discoverServices()
            } else {
                connected = false
                val msg = "BLE connection closed/failed (status=$status, state=$newState)"
                connectDeferred?.completeExceptionally(IllegalStateException(msg))
                responseDeferred?.completeExceptionally(IllegalStateException(msg))
            }
        }

        @SuppressLint("MissingPermission")
        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                connectDeferred?.completeExceptionally(IllegalStateException("GATT service discovery failed ($status)"))
                return
            }
            val matched = selectGattCharacteristics(g)
            if (!matched) {
                connectDeferred?.completeExceptionally(
                    IllegalStateException("No compatible OBD-II BLE UART/FFF0/FFE0 GATT characteristics found")
                )
                return
            }
            val nChar = notifyChar
            if (nChar != null) {
                g.setCharacteristicNotification(nChar, true)
                val cccd = nChar.getDescriptor(CCCD_UUID)
                if (cccd != null) {
                    writeDescriptorCompat(g, cccd, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
                } else {
                    connected = true
                    connectDeferred?.complete(Unit)
                }
            }
        }

        override fun onDescriptorWrite(g: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS) {
                connected = true
                connectDeferred?.complete(Unit)
            } else {
                connectDeferred?.completeExceptionally(IllegalStateException("Failed to enable BLE notifications ($status)"))
            }
        }

        @Deprecated("Deprecated in API 33")
        override fun onCharacteristicChanged(g: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
            @Suppress("DEPRECATION")
            handleIncomingBytes(characteristic.value)
        }

        override fun onCharacteristicChanged(
            g: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray
        ) {
            handleIncomingBytes(value)
        }

        override fun onReadRemoteRssi(g: BluetoothGatt, rssi: Int, status: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS) {
                latestRssi = rssi
            }
        }
    }

    private fun handleIncomingBytes(bytes: ByteArray?) {
        if (bytes == null || bytes.isEmpty()) return
        val chunk = bytes.toString(Charsets.US_ASCII)
        synchronized(rxBuffer) {
            rxBuffer.append(chunk)
            if (rxBuffer.contains('>')) {
                val completed = rxBuffer.toString()
                rxBuffer.clear()
                responseDeferred?.complete(completed)
            }
        }
    }

    private fun selectGattCharacteristics(g: BluetoothGatt): Boolean {
        for (serviceUuid in CANDIDATE_SERVICES) {
            val svc = g.getService(serviceUuid) ?: continue
            val chars = svc.characteristics.orEmpty()
            val nChar = chars.firstOrNull {
                (it.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY) != 0 ||
                    (it.properties and BluetoothGattCharacteristic.PROPERTY_INDICATE) != 0
            }
            val wChar = chars.firstOrNull {
                (it.properties and BluetoothGattCharacteristic.PROPERTY_WRITE) != 0 ||
                    (it.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0
            }
            if (nChar != null && wChar != null) {
                notifyChar = nChar
                writeChar = wChar
                return true
            }
        }
        return false
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    private fun writeDescriptorCompat(g: BluetoothGatt, desc: BluetoothGattDescriptor, value: ByteArray) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            g.writeDescriptor(desc, value)
        } else {
            desc.value = value
            g.writeDescriptor(desc)
        }
    }

    @SuppressLint("MissingPermission")
    override suspend fun connect(timeoutMs: Long): Result<Unit> = runCatching {
        disconnect()
        val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
            ?: throw IllegalStateException("Bluetooth service unavailable")
        val adapter = manager.adapter ?: throw IllegalStateException("Bluetooth adapter missing")
        if (!adapter.isEnabled) throw IllegalStateException("Bluetooth is turned off")

        val device = adapter.getRemoteDevice(endpoint.address)
        val deferred = CompletableDeferred<Unit>()
        connectDeferred = deferred
        gatt = device.connectGatt(context, false, gattCallback, android.bluetooth.BluetoothDevice.TRANSPORT_LE)
        withTimeout(timeoutMs) {
            deferred.await()
        }
    }

    @SuppressLint("MissingPermission")
    override suspend fun disconnect() {
        connected = false
        runCatching { gatt?.disconnect() }
        runCatching { gatt?.close() }
        gatt = null
        writeChar = null
        notifyChar = null
    }

    @SuppressLint("MissingPermission")
    override suspend fun readSignalQualityLabel(): String {
        runCatching { gatt?.readRemoteRssi() }
        return latestRssi?.let { "$it dBm (BLE)" } ?: "BLE Connected"
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    override suspend fun exchangeCommand(command: String, timeoutMs: Long): Result<String> = runCatching {
        val g = gatt ?: throw IllegalStateException("BLE GATT not connected")
        val wChar = writeChar ?: throw IllegalStateException("BLE write characteristic missing")
        if (!connected) throw IllegalStateException("BLE GATT disconnected")

        synchronized(rxBuffer) { rxBuffer.clear() }
        val deferred = CompletableDeferred<String>()
        responseDeferred = deferred

        val bytes = "${command.trim()}\r".toByteArray(Charsets.US_ASCII)
        val chunks = bytes.toList().chunked(20).map { it.toByteArray() }
        for (chunk in chunks) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val writeType = if ((wChar.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0) {
                    BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
                } else {
                    BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                }
                g.writeCharacteristic(wChar, chunk, writeType)
            } else {
                wChar.value = chunk
                g.writeCharacteristic(wChar)
            }
        }

        withTimeout(timeoutMs) {
            deferred.await()
        }
    }
}
