package com.example.obdapp.ui

import android.app.Application
import android.bluetooth.BluetoothDevice
import android.content.Intent
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.obdapp.bt.Elm327
import com.example.obdapp.data.*
import com.example.obdapp.model.*
import com.example.obdapp.worker.CleanupWorker
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

val FIXED_GAUGES = listOf("0105", "015C", "0142")

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val dao = ObdDatabase.get(app).dao()
    private val prefs = app.getSharedPreferences("cfg", 0)
    private val elm = Elm327()
    private val voice = VoiceAlertManager(app)
    private var poll: Job? = null

    val vehicles = dao.observeVehicles().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val groups = dao.observeTrackedGroups().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val active = MutableStateFlow<VehicleEntity?>(null)
    val live = MutableStateFlow<Map<String, LiveReading>>(emptyMap())
    val status = MutableStateFlow("غير متصل")
    val lost = MutableStateFlow(false)
    val connected = MutableStateFlow(false)
    val dtc = MutableStateFlow<List<String>>(emptyList())
    val retention = MutableStateFlow(prefs.getInt("days", 7))

    val pages = MutableStateFlow(CardPages.decode(prefs.getString("cards", null)))
    val selected = MutableStateFlow(prefs.getString("big", "010D") ?: "010D")

    fun savePages(new: List<List<String>>) {
        pages.value = new
        prefs.edit().putString("cards", CardPages.encode(new)).apply()
    }

    fun show(pid: String) {
        selected.value = pid
        prefs.edit().putString("big", pid).apply()
    }

    init {
        viewModelScope.launch {
            seedPresetsAndDtc(dao)
            prefs.getString("vin", null)?.let { active.value = dao.vehicle(it) }
        }
        CleanupWorker.schedule(app, retention.value)
    }

    fun select(v: VehicleEntity) {
        active.value = v
        live.value = emptyMap()
        dtc.value = emptyList()
        prefs.edit().putString("vin", v.vin).apply()
    }

    fun rename(vin: String, name: String) = viewModelScope.launch {
        dao.updateVehicleName(vin, name)
        if (active.value?.vin == vin) active.value = dao.vehicle(vin)
    }

    fun saveGroup(g: TrackedGroupEntity) = viewModelScope.launch { dao.saveGroup(g) }
    fun deleteGroup(g: TrackedGroupEntity) = viewModelScope.launch { dao.deleteGroup(g) }
    fun history(vin: String, pids: List<String>) = dao.observeHistory(vin, pids)

    fun setRetention(days: Int) {
        retention.value = days
        prefs.edit().putInt("days", days).apply()
        CleanupWorker.schedule(getApplication(), days)
    }

    fun connect(device: BluetoothDevice) {
        poll?.cancel()
        poll = viewModelScope.launch {
            status.value = "جاري الاتصال..."
            connected.value = false
            lost.value = false
            var wasConnected = false
            try {
                elm.connect(device)
                wasConnected = true
                connected.value = true
                val vin = elm.readVin()
                if (vin != null) {
                    dao.insertVehicleIfAbsent(VehicleEntity(vin, "سيارة ${vin.takeLast(6)}"))
                    dao.vehicle(vin)?.let { select(it) }
                    status.value = "متصل"
                } else {
                    status.value = "متصل. تعذرت قراءة VIN، تأكد من اختيار السيارة"
                }
                pollLoop()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                elm.close()
                connected.value = false
                live.value = emptyMap()
                if (wasConnected) {
                    lost.value = true
                    status.value = "انقطع الاتصال"
                    voice.speakIfReady("انقطع اتصال البلوتوث")
                } else status.value = "فشل الاتصال: ${e.message}"
            }
        }
    }

    private suspend fun pollLoop() {
        val misses = mutableMapOf<String, Int>()
        var lastSave = 0L
        var cycle = 0
        while (currentCoroutineContext().isActive) {
            // نقرأ فقط ما في قائمة المتابعة، ومعها الدورات
            val big = selected.value
            val wanted = (listOf(big, "010C") + FIXED_GAUGES + pages.value.flatten() +
                groups.value.flatMap { it.pidList() }).distinct()
            // قراءة العداد الكبير تتكرر أكثر من غيرها
            val order = wanted.filter { it != big }.chunked(3).flatMap { listOf(big) + it }
            for (pid in order) {
                val spec = ObdCatalog.specs[pid] ?: continue
                // غير المدعوم نعيد تجربته كل فترة
                if ((misses[pid] ?: 0) >= 3 && cycle % 50 != 0) continue
                val v = elm.read(spec)
                if (v == null) {
                    misses[pid] = (misses[pid] ?: 0) + 1
                    live.value = live.value - pid
                } else {
                    misses[pid] = 0
                    live.value = live.value + (pid to LiveReading(pid, v, spec.unit))
                }
            }
            live.value = live.value.filterKeys { it in wanted }
            cycle++
            val running = (live.value["010C"]?.value ?: 0.0) > 400
            live.value.values.firstOrNull {
                ObdCatalog.evaluateLevel(it.pid, it.value, running) == AlertLevel.CRITICAL
            }?.let { voice.speakIfReady("تحذير، ${ObdCatalog.specs[it.pid]?.nameAr} في وضع حرج", 30_000) }

            val vin = active.value?.vin
            val now = System.currentTimeMillis()
            if (vin != null && now - lastSave >= 5000 && live.value.isNotEmpty()) {
                dao.insertReadings(live.value.values.map {
                    ReadingHistoryEntity(vin = vin, pid = it.pid, value = it.value, timestamp = now)
                })
                lastSave = now
            }
            delay(200)
        }
    }

    fun readDtc() = viewModelScope.launch {
        if (!connected.value) { dtc.value = listOf("اتصل بالقطعة أولاً"); return@launch }
        dtc.value = try {
            val codes = elm.readDtcs()
            when {
                codes == null -> listOf("تعذرت قراءة الأعطال")
                codes.isEmpty() -> listOf("ما فيه أعطال مسجلة")
                else -> {
                    val desc = dao.findDtcDescriptions(codes).associate { it.code to it.descriptionAr }
                    codes.map { "$it: ${desc[it] ?: "غير موجود في القاموس"}" }
                }
            }
        } catch (e: Exception) { listOf("خطأ: ${e.message}") }
    }

    /** تُستدعى فقط بعد تأكيد المستخدم */
    fun clearDtc() = viewModelScope.launch {
        if (!connected.value) { dtc.value = listOf("اتصل بالقطعة أولاً"); return@launch }
        dtc.value = try {
            listOf(if (elm.clearDtcs()) "تم المسح" else "السيارة رفضت المسح. جرب والمحرك طافي والسويتش شغال")
        } catch (e: Exception) { listOf("خطأ: ${e.message}") }
    }

    fun export() = viewModelScope.launch {
        val car = active.value
        if (car == null) {
            status.value = "اختر سيارة قبل التصدير"
            return@launch
        }
        val app = getApplication<Application>()
        val rows = dao.allReadings(car.vin)
        val file = withContext(Dispatchers.IO) {
            val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
            File(app.cacheDir, "obd_export.csv").apply {
                bufferedWriter().use { w ->
                    w.write("\uFEFFtime,car,reading,value,unit\n")
                    rows.forEach {
                        val s = ObdCatalog.specs[it.pid]
                        w.write("${fmt.format(Date(it.timestamp))},${car.customName.replace(',', ' ')},${s?.nameAr ?: it.pid},${it.value},${s?.unit ?: ""}\n")
                    }
                }
            }
        }
        val uri = FileProvider.getUriForFile(app, "${app.packageName}.files", file)
        val send = Intent(Intent.ACTION_SEND).setType("text/csv")
            .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        app.startActivity(Intent.createChooser(send, "مشاركة السجل")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION))
    }

    override fun onCleared() {
        elm.close()
        voice.shutdown()
    }
}
