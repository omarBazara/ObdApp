package com.example.obdapp.bt

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import com.example.obdapp.model.ReadingSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.UUID

class Elm327 {
    private var socket: BluetoothSocket? = null
    private val mutex = Mutex()
    private val spp = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
    private var isCan = true
    private var silent = 0

    @SuppressLint("MissingPermission")
    suspend fun connect(device: BluetoothDevice) = withContext(Dispatchers.IO) {
        close()
        socket = try {
            device.createRfcommSocketToServiceRecord(spp).also { it.connect() }
        } catch (e: IOException) {
            device.createInsecureRfcommSocketToServiceRecord(spp).also { it.connect() }
        }
        silent = 0
        for (c in listOf("ATZ", "ATE0", "ATL0", "ATS0", "ATH0", "ATSP0")) send(c, 3000)
        if (!send("0100", 10000).replace(" ", "").contains("4100"))
            throw IOException("السيارة ما ردت. شغّل السويتش")
        val proto = send("ATDPN").trim().removePrefix("A")
        isCan = proto in listOf("6", "7", "8", "9", "A", "B", "C")
    }

    suspend fun send(cmd: String, timeoutMs: Long = 2000): String = mutex.withLock {
        withContext(Dispatchers.IO) {
            val s = socket ?: throw IOException("غير متصل")
            val inp = s.inputStream
            while (inp.available() > 0) inp.read()
            s.outputStream.write((cmd + "\r").toByteArray())
            s.outputStream.flush()
            val sb = StringBuilder()
            val start = System.currentTimeMillis()
            while (System.currentTimeMillis() - start < timeoutMs) {
                if (inp.available() > 0) {
                    val c = inp.read().toChar()
                    if (c == '>') break
                    sb.append(c)
                } else delay(5)
            }
            silent = if (sb.isEmpty()) silent + 1 else 0
            if (silent >= 4) throw IOException("القطعة لا ترد")
            sb.toString().replace('\r', '\n').uppercase()
        }
    }

    private fun lines(raw: String) = raw.split('\n').map { it.replace(" ", "") }.filter { it.isNotEmpty() }

    suspend fun read(spec: ReadingSpec): Double? {
        val header = "41" + spec.pid.substring(2)
        val line = lines(send(spec.pid)).firstOrNull { it.startsWith(header) }
        if (line != null && line.length >= 4 + spec.bytes * 2) {
            val data = line.substring(4, 4 + spec.bytes * 2).chunked(2).mapNotNull { it.toIntOrNull(16) }
            return if (data.size == spec.bytes) spec.calc(data.toIntArray()) else null
        }
        // السيارات القديمة: الجهد من القطعة نفسها
        if (spec.pid == "0142") return send("ATRV").trim().removeSuffix("V").toDoubleOrNull()
        return null
    }

    suspend fun readVin(): String? {
        val all = lines(send("0902", 5000))
        val hex = if (all.any { ':' in it }) {
            all.filter { ':' in it }.joinToString("") { it.substringAfter(':') }
                .substringAfter("4902", "").drop(2)
        } else {
            all.filter { it.startsWith("4902") }.joinToString("") { it.drop(6) }
        }
        val vin = hex.chunked(2).mapNotNull { it.toIntOrNull(16) }
            .filter { it in 48..57 || it in 65..90 }
            .map { it.toChar() }.joinToString("").take(17)
        return vin.takeIf { it.length == 17 }
    }

    /** null = فشلت القراءة، قائمة فاضية = ما فيه أعطال */
    suspend fun readDtcs(): List<String>? {
        val all = lines(send("03", 8000))
        if (all.any { it.contains("NODATA") }) return emptyList()
        val multi = all.filter { ':' in it }.joinToString("") { it.substringAfter(':') }
        val messages = (all.filter { ':' !in it } + multi).filter { it.startsWith("43") }
        if (messages.isEmpty()) return null
        return messages.flatMap { m -> m.drop(if (isCan) 4 else 2).chunked(4) }
            .filter { it.length == 4 && it != "0000" }
            .mapNotNull { code ->
                val first = code[0].digitToIntOrNull(16) ?: return@mapNotNull null
                "PCBU"[first shr 2].toString() + (first and 3) + code.substring(1)
            }.distinct()
    }

    suspend fun clearDtcs(): Boolean = send("04", 8000).replace(" ", "").contains("44")

    fun close() {
        try { socket?.close() } catch (_: IOException) {}
        socket = null
    }
}
