package com.example.obd.transport

import android.content.Context
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import com.example.core.model.AdapterType
import com.example.core.model.TransportEndpoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Native Android USB Host serial transport for ELM327/STN USB adapters
 * (CDC-ACM, FTDI FT232, Silicon Labs CP210x, QinHeng CH340).
 */
class UsbSerialTransport(
    private val context: Context,
    override val endpoint: TransportEndpoint
) : ObdTransport {

    companion object {
        private const val VID_FTDI = 0x0403
        private const val VID_CP210X = 0x10C4
        private const val VID_CH340 = 0x1A86

        fun listAttachedUsbAdapters(context: Context): List<TransportEndpoint> {
            val usbManager = context.getSystemService(Context.USB_SERVICE) as? UsbManager ?: return emptyList()
            return usbManager.deviceList.values.mapNotNull { dev ->
                if (!looksLikeSerialUsbDevice(dev)) return@mapNotNull null
                val title = dev.productName?.takeIf { it.isNotBlank() }
                    ?: "USB OBD Serial (${"%04X:%04X".format(dev.vendorId, dev.productId)})"
                TransportEndpoint(
                    id = "usb_${dev.deviceName}",
                    name = title,
                    address = dev.deviceName,
                    adapterType = AdapterType.USB_SERIAL,
                    usbVendorId = dev.vendorId,
                    usbProductId = dev.productId
                )
            }
        }

        fun findUsbDevice(context: Context, deviceName: String): UsbDevice? {
            val usbManager = context.getSystemService(Context.USB_SERVICE) as? UsbManager ?: return null
            return usbManager.deviceList[deviceName]
        }

        private fun looksLikeSerialUsbDevice(device: UsbDevice): Boolean {
            if (device.vendorId in setOf(VID_FTDI, VID_CP210X, VID_CH340)) return true
            for (i in 0 until device.interfaceCount) {
                val iface = device.getInterface(i)
                if (iface.interfaceClass == UsbConstants.USB_CLASS_COMM ||
                    iface.interfaceClass == UsbConstants.USB_CLASS_CDC_DATA ||
                    iface.interfaceClass == UsbConstants.USB_CLASS_VENDOR_SPEC
                ) {
                    return true
                }
            }
            return false
        }
    }

    private var connection: UsbDeviceConnection? = null
    private var claimedInterface: UsbInterface? = null
    private var inEndpoint: UsbEndpoint? = null
    private var outEndpoint: UsbEndpoint? = null

    override val isConnected: Boolean
        get() = connection != null && inEndpoint != null && outEndpoint != null

    override suspend fun connect(timeoutMs: Long): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            disconnect()
            val usbManager = context.getSystemService(Context.USB_SERVICE) as? UsbManager
                ?: throw IllegalStateException("USB Host service unavailable on this device")
            val device = usbManager.deviceList[endpoint.address]
                ?: throw IllegalStateException("USB device not attached: ${endpoint.address}")
            if (!usbManager.hasPermission(device)) {
                throw IllegalStateException("USB host permission not granted for ${endpoint.effectiveName}")
            }

            val conn = usbManager.openDevice(device)
                ?: throw IllegalStateException("Unable to open USB device connection")

            var dataIface: UsbInterface? = null
            var epIn: UsbEndpoint? = null
            var epOut: UsbEndpoint? = null

            for (i in 0 until device.interfaceCount) {
                val iface = device.getInterface(i)
                var candidateIn: UsbEndpoint? = null
                var candidateOut: UsbEndpoint? = null
                for (e in 0 until iface.endpointCount) {
                    val ep = iface.getEndpoint(e)
                    if (ep.type == UsbConstants.USB_ENDPOINT_XFER_BULK) {
                        if (ep.direction == UsbConstants.USB_DIR_IN) candidateIn = ep
                        if (ep.direction == UsbConstants.USB_DIR_OUT) candidateOut = ep
                    }
                }
                if (candidateIn != null && candidateOut != null) {
                    dataIface = iface
                    epIn = candidateIn
                    epOut = candidateOut
                    break
                }
            }

            if (dataIface == null || epIn == null || epOut == null) {
                conn.close()
                throw IllegalStateException("No USB bulk serial IN/OUT endpoints found")
            }

            if (!conn.claimInterface(dataIface, true)) {
                conn.close()
                throw IllegalStateException("Failed to claim USB serial interface")
            }

            configureSerialChip(conn, device.vendorId, 38400)
            connection = conn
            claimedInterface = dataIface
            inEndpoint = epIn
            outEndpoint = epOut
        }
    }

    private fun configureSerialChip(conn: UsbDeviceConnection, vendorId: Int, baudRate: Int) {
        when (vendorId) {
            VID_FTDI -> {
                // FTDI reset + 38400 8N1
                conn.controlTransfer(0x40, 0x00, 0x0000, 0, null, 0, 500)
                val divisor = 3000000 / baudRate
                conn.controlTransfer(0x40, 0x03, divisor, 0, null, 0, 500)
            }
            VID_CP210X -> {
                // CP210x enable UART + set baud
                conn.controlTransfer(0x41, 0x00, 0x0001, 0, null, 0, 500)
                val baudBytes = byteArrayOf(
                    (baudRate and 0xFF).toByte(),
                    ((baudRate shr 8) and 0xFF).toByte(),
                    ((baudRate shr 16) and 0xFF).toByte(),
                    ((baudRate shr 24) and 0xFF).toByte()
                )
                conn.controlTransfer(0x41, 0x1E, 0, 0, baudBytes, 4, 500)
            }
            else -> {
                // CDC-ACM SET_LINE_CODING (38400 8N1) + SET_CONTROL_LINE_STATE (DTR/RTS)
                val lineCoding = byteArrayOf(
                    (baudRate and 0xFF).toByte(),
                    ((baudRate shr 8) and 0xFF).toByte(),
                    ((baudRate shr 16) and 0xFF).toByte(),
                    ((baudRate shr 24) and 0xFF).toByte(),
                    0x00, 0x00, 0x08
                )
                conn.controlTransfer(0x21, 0x20, 0, 0, lineCoding, lineCoding.size, 500)
                conn.controlTransfer(0x21, 0x22, 0x03, 0, null, 0, 500)
            }
        }
    }

    override suspend fun disconnect() = withContext(Dispatchers.IO) {
        runCatching { claimedInterface?.let { connection?.releaseInterface(it) } }
        runCatching { connection?.close() }
        connection = null
        claimedInterface = null
        inEndpoint = null
        outEndpoint = null
    }

    override suspend fun readSignalQualityLabel(): String =
        "USB Host (${endpoint.usbVendorId?.let { "0x%04X".format(it) } ?: "Serial"})"

    override suspend fun exchangeCommand(command: String, timeoutMs: Long): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val conn = connection ?: throw IllegalStateException("USB serial not connected")
                val epIn = inEndpoint ?: throw IllegalStateException("USB IN endpoint missing")
                val epOut = outEndpoint ?: throw IllegalStateException("USB OUT endpoint missing")

                val outBytes = "${command.trim()}\r".toByteArray(Charsets.US_ASCII)
                val written = conn.bulkTransfer(epOut, outBytes, outBytes.size, timeoutMs.toInt())
                if (written < 0) throw IllegalStateException("USB bulk write failed ($written)")

                val buf = ByteArray(epIn.maxPacketSize.coerceAtLeast(64))
                val sb = StringBuilder()
                val deadline = System.currentTimeMillis() + timeoutMs
                while (System.currentTimeMillis() < deadline) {
                    val read = conn.bulkTransfer(epIn, buf, buf.size, 150)
                    if (read > 0) {
                        // FTDI prepends 2 modem status bytes per packet
                        val offset = if (endpoint.usbVendorId == VID_FTDI && read >= 2) 2 else 0
                        if (read > offset) {
                            sb.append(String(buf, offset, read - offset, Charsets.US_ASCII))
                            if (sb.contains('>')) return@runCatching sb.toString()
                        }
                    }
                }
                throw IllegalStateException("Timed out waiting for '>' prompt over USB serial")
            }
        }
}
