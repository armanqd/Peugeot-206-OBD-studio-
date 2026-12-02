package com.example.obd.transport

import com.example.core.model.TransportEndpoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket

class WifiTcpTransport(
    override val endpoint: TransportEndpoint
) : ObdTransport {

    private var socket: Socket? = null
    private var input: BufferedInputStream? = null
    private var output: OutputStream? = null

    override val isConnected: Boolean
        get() = socket?.let { it.isConnected && !it.isClosed } == true

    override suspend fun connect(timeoutMs: Long): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            disconnect()
            val s = Socket()
            s.tcpNoDelay = true
            s.connect(InetSocketAddress(endpoint.hostIp, endpoint.port), timeoutMs.toInt())
            s.soTimeout = timeoutMs.toInt()
            socket = s
            input = BufferedInputStream(s.getInputStream())
            output = s.getOutputStream()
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

    override suspend fun readSignalQualityLabel(): String =
        "TCP ${endpoint.hostIp}:${endpoint.port}"

    override suspend fun exchangeCommand(command: String, timeoutMs: Long): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val s = socket ?: throw IllegalStateException("Wi-Fi TCP socket not connected")
                val out = output ?: throw IllegalStateException("Wi-Fi output stream unavailable")
                val inp = input ?: throw IllegalStateException("Wi-Fi input stream unavailable")

                s.soTimeout = timeoutMs.toInt().coerceAtLeast(500)
                // Drain stale bytes if any
                while (inp.available() > 0) {
                    inp.read()
                }
                val payload = "${command.trim()}\r".toByteArray(Charsets.US_ASCII)
                out.write(payload)
                out.flush()

                readUntilPrompt(inp, timeoutMs)
            }
        }

    private fun readUntilPrompt(inp: BufferedInputStream, timeoutMs: Long): String {
        val sb = StringBuilder()
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            val b = inp.read()
            if (b == -1) {
                throw IllegalStateException("Wi-Fi adapter closed connection")
            }
            val ch = b.toChar()
            sb.append(ch)
            if (ch == '>') {
                return sb.toString()
            }
        }
        throw IllegalStateException("Timed out waiting for '>' prompt from Wi-Fi adapter")
    }
}
