package com.example.obdapp.model

enum class AlertLevel { NEUTRAL, NORMAL_COOL, NORMAL_OK, WARNING, CRITICAL }

/** حدود الوضع السليم للسيارة. null = بدون حد */
data class Limits(
    val warnLow: Double? = null, val critLow: Double? = null,
    val warnHigh: Double? = null, val critHigh: Double? = null
)

data class ReadingSpec(
    val pid: String, val nameAr: String, val unit: String, val bytes: Int,
    val limits: Limits? = null, val calc: (IntArray) -> Double
)

data class SuggestedGroup(val id: String, val titleAr: String, val pids: List<String>)

data class LiveReading(val pid: String, val value: Double, val unit: String)

object ObdCatalog {
    private val trim = Limits(-10.0, -20.0, 10.0, 20.0)
    private val pct = { b: IntArray -> b[0] * 100.0 / 255 }
    private val word = { b: IntArray -> b[0] * 256.0 + b[1] }
    private val temp = { b: IntArray -> b[0] - 40.0 }
    private val trimCalc = { b: IntArray -> (b[0] - 128) * 100.0 / 128 }

    val specs: Map<String, ReadingSpec> = listOf(
        ReadingSpec("0104", "حمل المحرك", "%", 1, calc = pct),
        ReadingSpec("0105", "حرارة المحرك", "°C", 1, Limits(warnHigh = 105.0, critHigh = 112.0), temp),
        ReadingSpec("0106", "تصحيح قصير بنك 1", "%", 1, trim, trimCalc),
        ReadingSpec("0107", "تصحيح طويل بنك 1", "%", 1, trim, trimCalc),
        ReadingSpec("0108", "تصحيح قصير بنك 2", "%", 1, trim, trimCalc),
        ReadingSpec("0109", "تصحيح طويل بنك 2", "%", 1, trim, trimCalc),
        ReadingSpec("010A", "ضغط الوقود", "kPa", 1) { it[0] * 3.0 },
        ReadingSpec("010B", "ضغط المشعب MAP", "kPa", 1) { it[0].toDouble() },
        ReadingSpec("010C", "سرعة المحرك", "RPM", 2) { word(it) / 4 },
        ReadingSpec("010D", "سرعة السيارة", "km/h", 1) { it[0].toDouble() },
        ReadingSpec("010E", "زاوية الإشعال", "°", 1) { it[0] / 2.0 - 64 },
        ReadingSpec("010F", "حرارة هواء السحب", "°C", 1, Limits(warnHigh = 60.0, critHigh = 75.0), temp),
        ReadingSpec("0110", "تدفق الهواء MAF", "g/s", 2) { word(it) / 100 },
        ReadingSpec("0111", "فتحة الخانق", "%", 1, calc = pct),
        ReadingSpec("0114", "أكسجين قبل الدبة", "V", 1) { it[0] / 200.0 },
        ReadingSpec("0115", "أكسجين بعد الدبة", "V", 1) { it[0] / 200.0 },
        ReadingSpec("011F", "مدة التشغيل", "ثانية", 2, calc = word),
        ReadingSpec("0121", "المسافة ولمبة المكينة شغالة", "km", 2, calc = word),
        ReadingSpec("0123", "ضغط المسطرة", "kPa", 2) { word(it) * 10 },
        ReadingSpec("012C", "صمام EGR", "%", 1, calc = pct),
        ReadingSpec("012E", "تنفيس الأبخرة", "%", 1, calc = pct),
        ReadingSpec("012F", "مستوى الوقود", "%", 1, Limits(warnLow = 10.0), pct),
        ReadingSpec("0131", "المسافة منذ مسح الأعطال", "km", 2, calc = word),
        ReadingSpec("0133", "الضغط الجوي", "kPa", 1) { it[0].toDouble() },
        ReadingSpec("013C", "حرارة دبة التلوث", "°C", 2) { word(it) / 10 - 40 },
        ReadingSpec("0142", "جهد الشحن", "V", 2, Limits(13.2, 12.2, 14.8, 15.2)) { word(it) / 1000 },
        ReadingSpec("0143", "الحمل المطلق", "%", 2) { word(it) * 100 / 255 },
        ReadingSpec("0146", "حرارة الجو", "°C", 1, calc = temp),
        ReadingSpec("0149", "دعسة البنزين", "%", 1, calc = pct),
        ReadingSpec("015C", "حرارة الزيت", "°C", 1, Limits(warnHigh = 120.0, critHigh = 130.0), temp),
        ReadingSpec("015E", "معدل استهلاك الوقود", "L/h", 2) { word(it) / 20 }
    ).associateBy { it.pid }

    private fun g(id: String, title: String, pids: String) = SuggestedGroup(id, title, pids.split(" "))

    val suggestedGroups = listOf(
        g("thermal", "الحرارة", "0105 015C 010F"),
        g("perf", "الأداء", "010C 0104 010D"),
        g("fuel", "خلط الوقود", "0106 0107"),
        g("air", "الهواء", "0110 010B 010C"),
        g("pedal", "استجابة الدعسة", "0149 0111 010C"),
        g("ignition", "الاحتراق", "010E 0104 010C"),
        g("charge", "الشحن", "0142 010C"),
        g("cooling", "التبريد", "0105 0146 010D"),
        g("warmup", "التسخين", "0105 011F"),
        g("o2", "حساسات الأكسجين", "0114 0115"),
        g("cat", "دبة التلوث", "013C 0104"),
        g("banks", "مقارنة البنكين", "0106 0108 0107 0109"),
        g("fpress", "ضغط الوقود", "010A 0123 0104"),
        g("consume", "الاستهلاك", "015E 010D"),
        g("tank", "الوقود", "012F 015E"),
        g("leak", "تسريب الهواء", "010B 0107 010C"),
        g("power", "القوة", "0143 0110 0111"),
        g("emission", "الانبعاثات", "012C 012E"),
        g("ambient", "الارتفاع والجو", "0133 0146"),
        g("mil", "الأعطال والمسافة", "0121 0131")
    )

    fun evaluateLevel(pid: String, v: Double, engineRunning: Boolean): AlertLevel {
        val l = specs[pid]?.limits ?: return AlertLevel.NEUTRAL
        if (pid == "0142" && !engineRunning) return AlertLevel.NEUTRAL
        return when {
            l.critHigh != null && v > l.critHigh -> AlertLevel.CRITICAL
            l.critLow != null && v < l.critLow -> AlertLevel.CRITICAL
            l.warnHigh != null && v > l.warnHigh -> AlertLevel.WARNING
            l.warnLow != null && v < l.warnLow -> AlertLevel.WARNING
            pid == "0105" && v < 80 -> AlertLevel.NORMAL_COOL
            else -> AlertLevel.NORMAL_OK
        }
    }
}
