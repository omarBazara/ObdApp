package com.example.obdapp.bt

import com.example.obdapp.model.ReadingSpec

/** تحليل ردود ELM327 (بدون أي اعتماد على أندرويد) */
object ObdParser {
    private fun lines(raw: String) =
        raw.uppercase().split('\r', '\n').map { it.replace(" ", "") }.filter { it.isNotEmpty() }

    fun value(spec: ReadingSpec, raw: String): Double? {
        val header = "41" + spec.pid.substring(2)
        val end = 4 + spec.bytes * 2
        val line = lines(raw).firstOrNull { it.startsWith(header) && it.length >= end } ?: return null
        val data = line.substring(4, end).chunked(2).mapNotNull { it.toIntOrNull(16) }
        return if (data.size == spec.bytes) spec.calc(data.toIntArray()) else null
    }

    fun vin(raw: String): String? {
        val all = lines(raw)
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

    fun dtcs(raw: String, isCan: Boolean): List<String>? {
        val all = lines(raw)
        if (all.any { it.contains("NODATA") }) return emptyList()
        val multi = all.filter { ':' in it }.joinToString("") { it.substringAfter(':') }
        val messages = (all.filter { ':' !in it } + multi).filter { it.startsWith("43") }
        if (messages.isEmpty()) return null
        return messages.flatMap { m ->
            if (isCan) {
                // البايت الثاني هو عدد الأكواد، وما بعدها حشو
                val count = m.drop(2).take(2).toIntOrNull(16) ?: 0
                m.drop(4).chunked(4).take(count)
            } else m.drop(2).chunked(4)
        }
            .filter { it.length == 4 && it != "0000" }
            .mapNotNull { code ->
                val first = code[0].digitToIntOrNull(16) ?: return@mapNotNull null
                "PCBU"[first shr 2].toString() + (first and 3) + code.substring(1)
            }.distinct()
    }

    fun cleared(raw: String): Boolean = lines(raw).any { it.startsWith("44") }
}
