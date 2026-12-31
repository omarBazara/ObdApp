package com.example.obdapp.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.obdapp.data.*
import com.example.obdapp.model.*
import java.util.Locale

private val panel = Color(0xFF181D26)

fun alertColor(level: AlertLevel): Color = when (level) {
    AlertLevel.NEUTRAL -> Color.White
    AlertLevel.NORMAL_COOL -> Color(0xFF42A5F5)
    AlertLevel.NORMAL_OK -> Color(0xFF66BB6A)
    AlertLevel.WARNING -> Color(0xFFF9A825)
    AlertLevel.CRITICAL -> Color(0xFFEF5350)
}

private fun fmt(v: Double) = String.format(Locale.US, "%.1f", v)

@Composable
private fun Panel(content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = panel)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

@Composable
fun SettingsScreen(vm: MainViewModel, onConnect: () -> Unit, onBack: () -> Unit) {
    val vehicles by vm.vehicles.collectAsState()
    val active by vm.active.collectAsState()
    val groups by vm.groups.collectAsState()
    val status by vm.status.collectAsState()
    val days by vm.retention.collectAsState()
    var renaming by remember { mutableStateOf<VehicleEntity?>(null) }
    var editing by remember { mutableStateOf<TrackedGroupEntity?>(null) }

    LazyColumn(
        Modifier.fillMaxSize().padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { Button(onClick = onBack) { Text("رجوع") } }
        item {
            Panel {
                Text(status)
                Button(onClick = onConnect) { Text("اتصال بالقطعة") }
                Text("السيارة: ${active?.customName ?: "اختر سيارة حتى يُحفظ السجل"}")
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(vehicles, key = { it.vin }) { v ->
                        FilterChip(selected = v.vin == active?.vin, onClick = { vm.select(v) },
                            label = { Text(v.customName) })
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    active?.let { v -> OutlinedButton(onClick = { renaming = v }) { Text("تعديل الاسم") } }
                    OutlinedButton(onClick = { vm.export() }) { Text("تصدير السجل") }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("حفظ السجل:")
                    listOf(7, 30).forEach {
                        FilterChip(selected = days == it, onClick = { vm.setRetention(it) }, label = { Text("$it يوم") })
                    }
                }
            }
        }
        item {
            Text("مجموعات مقترحة")
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(ObdCatalog.suggestedGroups.filter { s -> groups.none { it.groupId == s.id } }, key = { it.id }) { s ->
                    Button(onClick = { vm.saveGroup(TrackedGroupEntity(s.id, s.titleAr, s.pids.joinToString(" "))) }) {
                        Text("+ ${s.titleAr}")
                    }
                }
            }
            OutlinedButton(onClick = {
                editing = TrackedGroupEntity("custom_${System.currentTimeMillis()}", "", "")
            }) { Text("+ مجموعة خاصة") }
        }
        items(groups, key = { it.groupId }) { group ->
            Panel {
                Text(group.titleAr, style = MaterialTheme.typography.titleMedium)
                TextButton(onClick = { editing = group }) { Text("تعديل") }
            }
        }
    }

    renaming?.let { v ->
        var name by remember(v.vin) { mutableStateOf(v.customName) }
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text("تعديل اسم السيارة") },
            text = { OutlinedTextField(name, { name = it }) },
            confirmButton = {
                TextButton(onClick = {
                    if (name.isNotBlank()) vm.rename(v.vin, name.trim())
                    renaming = null
                }) { Text("حفظ") }
            }
        )
    }

    editing?.let { g ->
        var title by remember(g.groupId) { mutableStateOf(g.titleAr) }
        var picked by remember(g.groupId) { mutableStateOf(g.pidList().toSet()) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text("المجموعة") },
            text = {
                Column {
                    OutlinedTextField(title, { title = it }, label = { Text("الاسم") })
                    LazyColumn(Modifier.heightIn(max = 300.dp)) {
                        items(ObdCatalog.specs.values.toList(), key = { it.pid }) { s ->
                            val toggle = { picked = if (s.pid in picked) picked - s.pid else picked + s.pid }
                            Row(Modifier.fillMaxWidth().clickable { toggle() }, verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = s.pid in picked, onCheckedChange = { toggle() })
                                Text(s.nameAr)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = title.isNotBlank() && picked.isNotEmpty(), onClick = {
                    vm.saveGroup(g.copy(titleAr = title.trim(), pids = picked.joinToString(" ")))
                    editing = null
                }) { Text("حفظ") }
            },
            dismissButton = { TextButton(onClick = { vm.deleteGroup(g); editing = null }) { Text("حذف") } }
        )
    }
}

@Composable
fun HistoryScreen(vm: MainViewModel, title: String, pids: List<String>, onBack: () -> Unit) {
    val active by vm.active.collectAsState()
    val vin = active?.vin ?: ""
    val flow = remember(vin, pids) { vm.history(vin, pids) }
    val rows by flow.collectAsState(initial = emptyList())

    LazyColumn(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Button(onClick = onBack) { Text("رجوع") }
            Text("$title (الأقدم يسار)", style = MaterialTheme.typography.titleLarge)
        }
        items(pids) { pid ->
            val spec = ObdCatalog.specs[pid] ?: return@items
            val values = rows.filter { it.pid == pid }.map { it.value }.reversed()
            Panel {
                Text(spec.nameAr)
                if (values.size < 2) Text("ما فيه بيانات كافية", color = Color.Gray)
                else {
                    val min = values.min()
                    val max = values.max()
                    Text("أدنى ${fmt(min)}، أعلى ${fmt(max)} ${spec.unit}", color = Color.LightGray)
                    Canvas(Modifier.fillMaxWidth().height(120.dp).background(Color(0xFF0E1116))) {
                        val range = (max - min).coerceAtLeast(1.0)
                        val step = size.width / (values.size - 1)
                        fun y(v: Double) = size.height - ((v - min) / range * size.height).toFloat()
                        for (i in 0 until values.size - 1) drawLine(
                            Color(0xFF4FC3F7), Offset(i * step, y(values[i])),
                            Offset((i + 1) * step, y(values[i + 1])), strokeWidth = 4f
                        )
                    }
                }
            }
        }
    }
}
