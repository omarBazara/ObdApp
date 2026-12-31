package com.example.obdapp.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.obdapp.model.*
import kotlinx.coroutines.launch

@Composable
fun AppScreens(
    vm: MainViewModel, screen: String, onConnect: () -> Unit,
    open: (String) -> Unit, home: () -> Unit
) {
    val groups by vm.groups.collectAsState()
    val pages by vm.pages.collectAsState()
    when {
        screen == "settings" -> SettingsScreen(vm, onConnect, home)
        screen == "faults" -> FaultsScreen(vm, home)
        screen == "history" -> HistoryMenu(groups.map { it.groupId to it.titleAr }, open, home)
        screen.startsWith("h:") -> {
            val id = screen.removePrefix("h:")
            val group = groups.firstOrNull { it.groupId == id }
            val pids = group?.pidList() ?: (pages.flatten() + FIXED_GAUGES).distinct()
            HistoryScreen(vm, group?.titleAr ?: "قراءات الشاشة الرئيسية", pids) { open("history") }
        }
        else -> HomeScreen(vm, onConnect, open)
    }
}

/** البطاقة اللي يتم تعديلها: index = null يعني إضافة */
private data class Slot(val page: Int, val index: Int?)

@Composable
private fun HomeScreen(vm: MainViewModel, onConnect: () -> Unit, open: (String) -> Unit) {
    val active by vm.active.collectAsState()
    val live by vm.live.collectAsState()
    val status by vm.status.collectAsState()
    val connected by vm.connected.collectAsState()
    val lost by vm.lost.collectAsState()
    val pages by vm.pages.collectAsState()
    val selected by vm.selected.collectAsState()
    val pager = rememberPagerState { pages.size }
    val scope = rememberCoroutineScope()
    var menu by remember { mutableStateOf<Slot?>(null) }
    var picking by remember { mutableStateOf<Slot?>(null) }
    val running = (live["010C"]?.value ?: 0.0) > 400

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (lost) Surface(color = Color(0xFFB71C1C), shape = RoundedCornerShape(12.dp)) {
            Text("تنبيه: انقطع اتصال البلوتوث", Modifier.fillMaxWidth().padding(12.dp), color = Color.White)
        }
        Text("${active?.customName ?: "لم تختر سيارة"} • $status", color = Muted, textAlign = TextAlign.Center)
        if (!connected) Button(onClick = onConnect) { Text("اتصال بالقطعة") }

        BigGauge(selected, live[selected]?.value, Modifier.fillMaxWidth().widthIn(max = 420.dp))

        HorizontalPager(pager, Modifier.fillMaxWidth(), pageSpacing = 12.dp, verticalAlignment = Alignment.Top) { page ->
            val cards = pages.getOrElse(page) { emptyList() }
            // خانة لكل بطاقة ومعها + إذا فيه مكان: ثلاث فوق وثنتين تحت
            val slots = cards.indices.map { it as Int? } + if (cards.size < CardPages.MAX) listOf(null) else emptyList()
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for (row in 0..1) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    val inRow = slots.drop(row * 3).take(3)
                    inRow.forEach { index ->
                        if (index == null) AddCard(Modifier.weight(1f)) { picking = Slot(page, null) }
                        else {
                            val pid = cards[index]
                            ReadingCard(
                                pid, live[pid]?.value, running, pid == selected, Modifier.weight(1f),
                                onClick = { vm.show(pid) }, onLongClick = { menu = Slot(page, index) }
                            )
                        }
                    }
                    repeat(3 - inRow.size) { Spacer(Modifier.weight(1f)) }
                }
                if (slots.size <= 3) Spacer(Modifier.height(72.dp))
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            repeat(pages.size) { i ->
                Box(
                    Modifier.size(9.dp).clip(CircleShape)
                        .background(if (i == pager.currentPage) Accent else Color.DarkGray)
                        .clickable { scope.launch { pager.animateScrollToPage(i) } }
                )
            }
            TextButton(enabled = pages.last().isNotEmpty(), onClick = {
                val new = CardPages.addPage(pages)
                vm.savePages(new)
                scope.launch { pager.animateScrollToPage(new.size - 1) }
            }) { Text("+ صفحة") }
        }
        Text("اسحب لصفحة ثانية، واضغط مطولاً على البطاقة للتغيير أو الحذف", color = Muted, fontSize = 11.sp, textAlign = TextAlign.Center)

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FIXED_GAUGES.forEach { NeedleGauge(it, live[it]?.value, running, Modifier.weight(1f)) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { open("history") }) { Text("التاريخ") }
            OutlinedButton(onClick = { open("faults") }) { Text("الأعطال") }
            OutlinedButton(onClick = { open("settings") }) { Text("الإعدادات") }
        }
    }

    menu?.let { slot ->
        AlertDialog(
            onDismissRequest = { menu = null },
            title = { Text("البطاقة") },
            confirmButton = { TextButton(onClick = { picking = slot; menu = null }) { Text("تغيير") } },
            dismissButton = {
                TextButton(onClick = {
                    slot.index?.let { vm.savePages(CardPages.remove(pages, slot.page, it)) }
                    menu = null
                }) { Text("حذف") }
            }
        )
    }

    picking?.let { slot ->
        val used = pages.getOrElse(slot.page) { emptyList() }
        AlertDialog(
            onDismissRequest = { picking = null },
            title = { Text("اختر القراءة") },
            text = {
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(ObdCatalog.specs.values.filter { it.pid !in used }, key = { it.pid }) { s ->
                        Text(s.nameAr, Modifier.fillMaxWidth().clickable {
                            vm.savePages(CardPages.set(pages, slot.page, slot.index, s.pid))
                            picking = null
                        }.padding(12.dp))
                    }
                }
            },
            confirmButton = { TextButton(onClick = { picking = null }) { Text("إلغاء") } }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ReadingCard(
    pid: String, value: Double?, running: Boolean, selected: Boolean, modifier: Modifier,
    onClick: () -> Unit, onLongClick: () -> Unit
) {
    val spec = ObdCatalog.specs[pid]
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier.height(72.dp).clip(shape).background(CardBack)
            .border(2.dp, if (selected) Accent else Color.Transparent, shape)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick).padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
    ) {
        Text(spec?.nameAr ?: pid, color = Muted, fontSize = 11.sp, maxLines = 1)
        Text(
            value?.let { shortValue(it) } ?: "--", fontSize = 22.sp, fontWeight = FontWeight.Bold,
            color = value?.let { alertColor(ObdCatalog.evaluateLevel(pid, it, running)) } ?: Color.Gray
        )
    }
}

@Composable
private fun AddCard(modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier.height(72.dp).clip(shape).border(1.dp, Color.DarkGray, shape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Text("+", color = Accent, fontSize = 28.sp) }
}

@Composable
private fun FaultsScreen(vm: MainViewModel, onBack: () -> Unit) {
    val dtc by vm.dtc.collectAsState()
    var confirmClear by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Button(onClick = onBack) { Text("رجوع") }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { vm.readDtc() }) { Text("قراءة الأعطال") }
            OutlinedButton(onClick = { confirmClear = true }) { Text("مسح الأعطال") }
        }
        dtc.forEach { Text(it, color = Color(0xFFFFB74D)) }
    }
    if (confirmClear) AlertDialog(
        onDismissRequest = { confirmClear = false },
        title = { Text("تحذير قبل المسح") },
        text = { Text("مسح الأعطال يحذف بياناتها المحفوظة ويصفّر اختبارات الجاهزية، ولا يصلح سببها. اقرأ الأعطال وسجّلها أولاً. تبغى تمسح؟") },
        confirmButton = { TextButton(onClick = { confirmClear = false; vm.clearDtc() }) { Text("نعم، امسح") } },
        dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("إلغاء") } }
    )
}

@Composable
private fun HistoryMenu(groups: List<Pair<String, String>>, open: (String) -> Unit, onBack: () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Button(onClick = onBack) { Text("رجوع") }
        Button(onClick = { open("h:") }, Modifier.fillMaxWidth()) { Text("قراءات الشاشة الرئيسية") }
        groups.forEach { (id, title) ->
            OutlinedButton(onClick = { open("h:$id") }, Modifier.fillMaxWidth()) { Text(title) }
        }
    }
}
