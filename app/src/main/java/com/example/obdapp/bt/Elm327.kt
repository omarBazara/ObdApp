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

    suspend fun read(spec: ReadingSpec): Double? {
        val value = ObdParser.value(spec, send(spec.pid))
        // السيارات القديمة: الجهد من القطعة نفسها
        if (value == null && spec.pid == "0142") return send("ATRV").trim().removeSuffix("V").toDoubleOrNull()
        return value
    }

    suspend fun readVin(): String? = ObdParser.vin(send("0902", 5000))

    /** null = فشلت القراءة، قائمة فاضية = ما فيه أعطال */
    suspend fun readDtcs(): List<String>? = ObdParser.dtcs(send("03", 8000), isCan)

    suspend fun clearDtcs(): Boolean = ObdParser.cleared(send("04", 8000))

    fun close() {
        try { socket?.close() } catch (_: IOException) {}
        socket = null
    }
}
