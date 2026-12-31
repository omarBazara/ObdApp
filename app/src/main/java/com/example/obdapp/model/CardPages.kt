package com.example.obdapp.model

/** صفحات البطاقات: كل صفحة لين 5 قراءات. كل العمليات ترجع نسخة جديدة */
object CardPages {
    const val MAX = 5
    val default = listOf(listOf("010D", "010C", "0104", "010F"))

    fun encode(pages: List<List<String>>) = pages.joinToString("|") { it.joinToString(",") }

    fun decode(text: String?): List<List<String>> =
        text?.split("|")?.map { p -> p.split(",").filter { it.isNotBlank() }.take(MAX) } ?: default

    /** index = مكان البطاقة اللي تتغير، أو null لإضافة جديدة */
    fun set(pages: List<List<String>>, page: Int, index: Int?, pid: String) = pages.mapIndexed { i, cards ->
        when {
            i != page || pid in cards -> cards
            index == null -> if (cards.size < MAX) cards + pid else cards
            else -> cards.mapIndexed { j, old -> if (j == index) pid else old }
        }
    }

    /** الصفحة اللي تفضى تنحذف، إلا إذا كانت الوحيدة */
    fun remove(pages: List<List<String>>, page: Int, index: Int): List<List<String>> {
        val result = pages.mapIndexed { i, cards ->
            if (i == page) cards.filterIndexed { j, _ -> j != index } else cards
        }
        return if (result.size > 1 && result.getOrNull(page)?.isEmpty() == true)
            result.filterIndexed { i, _ -> i != page } else result
    }

    fun addPage(pages: List<List<String>>) = if (pages.last().isEmpty()) pages else pages + listOf(emptyList<String>())
}

/** مدى العداد لكل قراءة */
fun gaugeRange(pid: String): Pair<Double, Double> = when (pid) {
    "010D" -> 0.0 to 240.0
    "010C" -> 0.0 to 8000.0
    "0105" -> 40.0 to 130.0
    "015C" -> 30.0 to 150.0
    "010F", "0146" -> -20.0 to 100.0
    "0142" -> 10.0 to 16.0
    "0106", "0107", "0108", "0109" -> -30.0 to 30.0
    "010E" -> -20.0 to 60.0
    "010B", "0133", "010A" -> 0.0 to 300.0
    "0114", "0115" -> 0.0 to 1.2
    "0110" -> 0.0 to 200.0
    "013C" -> 0.0 to 1000.0
    "0123" -> 0.0 to 25000.0
    "011F", "0121", "0131" -> 0.0 to 65535.0
    "015E" -> 0.0 to 40.0
    else -> 0.0 to 100.0
}
