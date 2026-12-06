package com.driver.notes

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private fun fmtDateTime(t: Long) = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(Date(t))
private fun fmtDate(t: Long) = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(Date(t))
private fun fmtTime(t: Long) = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(t))

/** Thanh điều hướng dưới: 0 = Địa điểm, 1 = Khách hàng, 2 = Thu nhập. */
@Composable
fun MainBottomBar(tab: Int, onTab: (Int) -> Unit) {
    NavigationBar {
        NavigationBarItem(tab == 0, { onTab(0) }, { Icon(Icons.Default.Place, null) }, label = { Text("Địa điểm") })
        NavigationBarItem(tab == 1, { onTab(1) }, { Icon(Icons.Default.People, null) }, label = { Text("Khách hàng") })
        NavigationBarItem(tab == 2, { onTab(2) }, { Icon(Icons.Default.AccountBalanceWallet, null) }, label = { Text("Thu nhập") })
    }
}

/** sub: 0 = danh mục loại khách, 1 = nhật ký gặp khách. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomerScreen(
    vm: MainViewModel, themeMode: Int, onTheme: () -> Unit, bottomBar: @Composable () -> Unit,
    sub: Int, onSub: (Int) -> Unit, onEditType: (Long) -> Unit, onEditEncounter: (Long) -> Unit, onStats: () -> Unit
) {
    val types by vm.customerTypes.collectAsStateWithLifecycle()
    val logs by vm.encounters.collectAsStateWithLifecycle()
    val places by vm.places.collectAsStateWithLifecycle()
    val snack = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var quick by remember { mutableStateOf(false) }
    var toDelete by remember { mutableStateOf<CustomerType?>(null) }
    val counts = remember(logs) { logs.groupingBy { it.customerTypeId }.eachCount() }

    toDelete?.let { c ->
        val n = counts[c.id] ?: 0
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("Xóa loại khách này?") },
            text = { Text("“${c.name}” sẽ bị xóa" + (if (n > 0) " cùng $n lần gặp đã ghi" else "") + ", không thể khôi phục.") },
            confirmButton = { TextButton({ vm.deleteCustomerType(c); toDelete = null }) { Text("Xóa") } },
            dismissButton = { TextButton({ toDelete = null }) { Text("Hủy") } }
        )
    }
    if (quick) AlertDialog(
        onDismissRequest = { quick = false },
        title = { Text("Ghi nhanh: khách thuộc loại nào?") },
        text = {
            if (types.isEmpty()) Text("Chưa có loại khách. Hãy thêm ở tab Loại khách.")
            else Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                types.forEach { t ->
                    val lv = AlertLevel.fromInt(t.level)
                    Button(
                        {
                            quick = false
                            vm.quickLog(t.id) { id ->
                                scope.launch {
                                    val r = snack.showSnackbar("Đã ghi: ${t.name}", actionLabel = "Hoàn tác", duration = SnackbarDuration.Long)
                                    if (r == SnackbarResult.ActionPerformed) vm.deleteEncounterById(id)
                                }
                            }
                        },
                        Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = lv.color, contentColor = Color.White)
                    ) { Icon(lv.icon, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text(t.name) }
                }
            }
        },
        confirmButton = { TextButton({ quick = false; onEditEncounter(0) }) { Text("Ghi chi tiết…") } },
        dismissButton = { TextButton({ quick = false }) { Text("Hủy") } }
    )
    val onDeleteLog: (Encounter) -> Unit = { e ->
        vm.deleteEncounter(e)
        scope.launch {
            val r = snack.showSnackbar("Đã xóa một lần gặp", actionLabel = "Hoàn tác", duration = SnackbarDuration.Long)
            if (r == SnackbarResult.ActionPerformed) vm.restoreEncounter(e)
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snack) },
        topBar = {
            Column {
                TopAppBar(title = { Text("Khách hàng") }, actions = {
                    IconButton(onStats) { Icon(Icons.Default.BarChart, "Thống kê") }
                    IconButton(onTheme) {
                        Icon(when (themeMode) { 1 -> Icons.Default.LightMode; 2 -> Icons.Default.DarkMode; else -> Icons.Default.BrightnessAuto }, "Đổi giao diện")
                    }
                })
                TabRow(selectedTabIndex = sub) {
                    Tab(sub == 0, { onSub(0) }, text = { Text("Loại khách (${types.size})") })
                    Tab(sub == 1, { onSub(1) }, text = { Text("Nhật ký (${logs.size})") })
                }
            }
        },
        bottomBar = bottomBar,
        floatingActionButton = {
            if (sub == 0) FloatingActionButton({ onEditType(0) }) { Icon(Icons.Default.Add, "Thêm") }
            else ExtendedFloatingActionButton(onClick = { quick = true }, icon = { Icon(Icons.Default.FlashOn, null) }, text = { Text("Ghi nhanh") })
        }
    ) { pad ->
        Column(Modifier.padding(pad).padding(horizontal = 12.dp)) {
            if (sub == 0) TypesTab(types, counts, onEditType) { toDelete = it }
            else LogTab(types, logs, places.associateBy { it.id }, onEditEncounter, onDeleteLog)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColumnScope.TypesTab(types: List<CustomerType>, counts: Map<Long, Int>, onEdit: (Long) -> Unit, onDelete: (CustomerType) -> Unit) {
    val ctx = LocalContext.current
    var levelF by remember { mutableStateOf<Int?>(null) }
    var open by remember { mutableStateOf<Long?>(null) }
    val shown = types.filter { levelF == null || it.level == levelF }
    Text("Chỉ ghi hành vi, không lưu tên, số điện thoại hay biển số của khách.", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 8.dp))
    Text("Tổng cộng ${types.size} loại · đang hiển thị ${shown.size}", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 4.dp))
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 8.dp)) {
        item { FilterChip(levelF == null, { levelF = null }, { Text("Tất cả (${types.size})") }) }
        items(AlertLevel.values().toList()) { l ->
            FilterChip(levelF == l.ordinal, { levelF = if (levelF == l.ordinal) null else l.ordinal },
                { Text("${l.label} (${types.count { it.level == l.ordinal }})") },
                leadingIcon = { Icon(l.icon, null, Modifier.size(18.dp), tint = l.color) })
        }
    }
    if (shown.isEmpty()) Box(Modifier.fillMaxSize(), Alignment.Center) {
        Text(if (types.isEmpty()) "Chưa có loại khách nào" else "Không có loại khách phù hợp")
    }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 88.dp)) {
        items(shown, key = { it.id }) { c ->
            val lv = AlertLevel.fromInt(c.level)
            val expanded = open == c.id
            val n = counts[c.id] ?: 0
            Card(
                Modifier.fillMaxWidth().clickable { open = if (expanded) null else c.id },
                colors = CardDefaults.cardColors(containerColor = lv.color.copy(alpha = 0.12f).compositeOver(MaterialTheme.colorScheme.surface))
            ) {
                Column(Modifier.padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(lv.icon, null, tint = lv.color)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(c.name, style = MaterialTheme.typography.titleMedium)
                            Text(lv.label + if (n > 0) " · đã gặp $n lần" else "", style = MaterialTheme.typography.labelSmall, color = lv.color)
                        }
                        Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null)
                    }
                    if (expanded) {
                        Spacer(Modifier.height(8.dp))
                        if (c.signs.isNotBlank()) {
                            Text("Dấu hiệu nhận biết", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text(c.signs, style = MaterialTheme.typography.bodyMedium)
                            Spacer(Modifier.height(8.dp))
                        }
                        if (c.advice.isNotBlank()) {
                            Text("Cách ứng xử", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text(c.advice, style = MaterialTheme.typography.bodyMedium)
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.Center) {
                            TextButton({ onEdit(c.id) }) { Icon(Icons.Default.Edit, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("Sửa") }
                            TextButton({ onDelete(c) }) { Text("Xóa") }
                            if (lv == AlertLevel.DANGER) Button(
                                { runCatching { ctx.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:113"))) } },
                                colors = ButtonDefaults.buttonColors(containerColor = lv.color, contentColor = Color.White)
                            ) { Icon(Icons.Default.Phone, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("Gọi 113") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.LogTab(
    types: List<CustomerType>, logs: List<Encounter>, places: Map<Long, Street>,
    onEdit: (Long) -> Unit, onDelete: (Encounter) -> Unit
) {
    val typeMap = remember(types) { types.associateBy { it.id } }
    var levelF by remember { mutableStateOf<Int?>(null) }
    val shown = logs.filter { levelF == null || typeMap[it.customerTypeId]?.level == levelF }
    Text("Tổng cộng ${logs.size} lần gặp · đang hiển thị ${shown.size}", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 8.dp))
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 8.dp)) {
        item { FilterChip(levelF == null, { levelF = null }, { Text("Tất cả (${logs.size})") }) }
        items(AlertLevel.values().toList()) { l ->
            FilterChip(levelF == l.ordinal, { levelF = if (levelF == l.ordinal) null else l.ordinal },
                { Text("${l.label} (${logs.count { typeMap[it.customerTypeId]?.level == l.ordinal }})") },
                leadingIcon = { Icon(l.icon, null, Modifier.size(18.dp), tint = l.color) })
        }
    }
    if (shown.isEmpty()) Box(Modifier.fillMaxSize(), Alignment.Center) {
        Text(if (logs.isEmpty()) "Chưa có lần gặp nào.\nBấm “Ghi nhanh” để thêm." else "Không có kết quả phù hợp")
    }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 88.dp)) {
        items(shown, key = { it.id }) { e ->
            val t = typeMap[e.customerTypeId]
            val lv = AlertLevel.fromInt(t?.level ?: 1)
            val place = e.streetId?.let { places[it] }
            Card(Modifier.fillMaxWidth().clickable { onEdit(e.id) }) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(lv.icon, null, tint = lv.color)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(t?.name ?: "Loại khách đã xóa", style = MaterialTheme.typography.titleSmall)
                        Text(fmtDateTime(e.occurredAt) + " · " + Outcome.fromInt(e.outcome).label, style = MaterialTheme.typography.labelSmall)
                        if (place != null) Text("Tại: ${place.name}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                        if (e.note.isNotBlank()) Text(e.note, style = MaterialTheme.typography.bodySmall, maxLines = 2)
                    }
                    IconButton({ onDelete(e) }) { Icon(Icons.Default.Delete, "Xóa") }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CustomerEditScreen(vm: MainViewModel, id: Long, close: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var level by remember { mutableStateOf(AlertLevel.CAUTION.ordinal) }
    var signs by remember { mutableStateOf("") }
    var advice by remember { mutableStateOf("") }
    val ctx = LocalContext.current
    var initial by remember { mutableStateOf<String?>(null) }
    var askDiscard by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    val snapshot = { listOf(name, level, signs, advice).toString() }
    LaunchedEffect(id) {
        if (id > 0) vm.loadCustomerType(id)?.let { name = it.name; level = it.level; signs = it.signs; advice = it.advice }
        initial = snapshot()
    }
    val save: (Boolean) -> Unit = { auto ->
        saving = true
        vm.saveCustomerType(id, name, level, signs, advice) {
            if (auto) Toast.makeText(ctx, "Đã tự động lưu", Toast.LENGTH_SHORT).show()
            close()
        }
    }
    val goBack: () -> Unit = {
        val init = initial
        when {
            saving -> {}
            init == null || snapshot() == init -> close()
            name.isNotBlank() -> save(true)
            else -> askDiscard = true
        }
    }
    BackHandler(onBack = goBack)
    if (askDiscard) AlertDialog(
        onDismissRequest = { askDiscard = false },
        title = { Text("Chưa thể tự động lưu") },
        text = { Text("Bạn chưa nhập tên loại khách nên chưa được lưu. Thoát và bỏ các thay đổi?") },
        confirmButton = { TextButton({ askDiscard = false; close() }) { Text("Thoát không lưu") } },
        dismissButton = { TextButton({ askDiscard = false }) { Text("Ở lại sửa") } }
    )
    Scaffold(topBar = {
        TopAppBar(
            title = { Text(if (id > 0) "Sửa loại khách" else "Thêm loại khách") },
            navigationIcon = { IconButton(goBack) { Icon(Icons.Default.ArrowBack, null) } },
            actions = { IconButton({ if (!saving && name.isNotBlank()) save(false) }) { Icon(Icons.Default.Check, "Lưu") } }
        )
    }) { pad ->
        Column(Modifier.padding(pad).padding(12.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("Tên loại khách *") }, singleLine = true)
            Text("Mức độ lưu ý", style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AlertLevel.values().forEach { l ->
                    FilterChip(level == l.ordinal, { level = l.ordinal }, { Text(l.label) },
                        leadingIcon = { Icon(l.icon, null, Modifier.size(18.dp), tint = l.color) })
                }
            }
            OutlinedTextField(signs, { signs = it }, Modifier.fillMaxWidth().heightIn(min = 100.dp), label = { Text("Dấu hiệu nhận biết") })
            OutlinedTextField(advice, { advice = it }, Modifier.fillMaxWidth().heightIn(min = 100.dp), label = { Text("Cách ứng xử") })
            Text("Chỉ mô tả hành vi chung, không ghi tên, số điện thoại hay biển số của khách.", style = MaterialTheme.typography.labelSmall)
        }
    }
}

/** Thêm hoặc sửa một lần gặp khách (id = 0: thêm mới). */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun EncounterEditScreen(vm: MainViewModel, id: Long, close: () -> Unit) {
    val ctx = LocalContext.current
    val types by vm.customerTypes.collectAsStateWithLifecycle()
    val places by vm.places.collectAsStateWithLifecycle()
    var typeId by remember { mutableStateOf<Long?>(null) }
    var placeId by remember { mutableStateOf<Long?>(null) }
    var outcome by remember { mutableStateOf(0) }
    var note by remember { mutableStateOf("") }
    var time by remember { mutableStateOf(System.currentTimeMillis()) }
    var pickPlace by remember { mutableStateOf(false) }
    var initial by remember { mutableStateOf<String?>(null) }
    var askDiscard by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    val snapshot = { listOf(typeId, placeId, outcome, note, time).toString() }
    LaunchedEffect(id) {
        if (id > 0) vm.loadEncounter(id)?.let { typeId = it.customerTypeId; placeId = it.streetId; outcome = it.outcome; note = it.note; time = it.occurredAt }
        initial = snapshot()
    }
    val save: (Boolean) -> Unit = { auto ->
        val t = typeId
        if (t != null) {
            saving = true
            vm.saveEncounter(Encounter(if (id > 0) id else 0, t, placeId, note.trim(), outcome, time)) {
                if (auto) Toast.makeText(ctx, "Đã tự động lưu", Toast.LENGTH_SHORT).show()
                close()
            }
        }
    }
    val goBack: () -> Unit = {
        val init = initial
        when {
            saving -> {}
            init == null || snapshot() == init -> close()
            typeId != null -> save(true)
            else -> askDiscard = true
        }
    }
    BackHandler(onBack = goBack)
    if (askDiscard) AlertDialog(
        onDismissRequest = { askDiscard = false },
        title = { Text("Chưa thể tự động lưu") },
        text = { Text("Bạn chưa chọn loại khách nên lần gặp chưa được lưu. Thoát và bỏ các thay đổi?") },
        confirmButton = { TextButton({ askDiscard = false; close() }) { Text("Thoát không lưu") } },
        dismissButton = { TextButton({ askDiscard = false }) { Text("Ở lại sửa") } }
    )
    if (pickPlace) PlacePickerDialog(places, { placeId = it; pickPlace = false }) { pickPlace = false }
    val placeName = places.firstOrNull { it.id == placeId }?.name

    Scaffold(topBar = {
        TopAppBar(
            title = { Text(if (id > 0) "Sửa lần gặp" else "Ghi lần gặp khách") },
            navigationIcon = { IconButton(goBack) { Icon(Icons.Default.ArrowBack, null) } },
            actions = {
                IconButton({
                    if (!saving && typeId != null) save(false)
                }) { Icon(Icons.Default.Check, "Lưu") }
            }
        )
    }) { pad ->
        Column(Modifier.padding(pad).padding(12.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Loại khách *", style = MaterialTheme.typography.titleSmall)
            if (types.isEmpty()) Text("Chưa có loại khách nào, hãy thêm ở tab Loại khách.")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                types.forEach { t ->
                    val lv = AlertLevel.fromInt(t.level)
                    FilterChip(typeId == t.id, { typeId = t.id }, { Text(t.name) }, leadingIcon = { Icon(lv.icon, null, Modifier.size(18.dp), tint = lv.color) })
                }
            }
            Text("Kết quả", style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Outcome.values().forEach { o -> FilterChip(outcome == o.ordinal, { outcome = o.ordinal }, { Text(o.label) }) }
            }
            Text("Thời gian", style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton({
                    val c = Calendar.getInstance().apply { timeInMillis = time }
                    DatePickerDialog(ctx, { _, y, m, d -> c.set(y, m, d); time = c.timeInMillis },
                        c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show()
                }) { Icon(Icons.Default.CalendarMonth, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text(fmtDate(time)) }
                OutlinedButton({
                    val c = Calendar.getInstance().apply { timeInMillis = time }
                    TimePickerDialog(ctx, { _, h, mi -> c.set(Calendar.HOUR_OF_DAY, h); c.set(Calendar.MINUTE, mi); time = c.timeInMillis },
                        c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), true).show()
                }) { Icon(Icons.Default.Schedule, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text(fmtTime(time)) }
            }
            Text("Địa điểm liên quan (tùy chọn)", style = MaterialTheme.typography.titleSmall)
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton({ pickPlace = true }, Modifier.weight(1f)) {
                    Icon(Icons.Default.Place, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text(placeName ?: "Chưa chọn địa điểm", maxLines = 1)
                }
                if (placeId != null) IconButton({ placeId = null }) { Icon(Icons.Default.Close, "Bỏ địa điểm") }
            }
            OutlinedTextField(note, { note = it }, Modifier.fillMaxWidth().heightIn(min = 100.dp), label = { Text("Ghi chú ngắn") })
            Text("Chỉ mô tả hành vi, không ghi tên, số điện thoại hay biển số của khách.", style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun PlacePickerDialog(places: List<Street>, onPick: (Long?) -> Unit, onDismiss: () -> Unit) {
    var q by remember { mutableStateOf("") }
    val k = q.fold().trim()
    val shown = places.filter { k.isEmpty() || it.name.fold().contains(k) || it.houseNumber.fold().contains(k) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Chọn địa điểm") },
        text = {
            Column {
                OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth(), singleLine = true, placeholder = { Text("Tìm tên đường, tòa nhà…") })
                LazyColumn(Modifier.heightIn(max = 320.dp).padding(top = 8.dp)) {
                    item { TextButton({ onPick(null) }, Modifier.fillMaxWidth()) { Text("Không gắn địa điểm") } }
                    items(shown, key = { it.id }) { s ->
                        val pt = PlaceType.fromKey(s.type)
                        Row(Modifier.fillMaxWidth().clickable { onPick(s.id) }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(pt.icon, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text(s.name, style = MaterialTheme.typography.bodyMedium)
                                if (s.houseNumber.isNotBlank()) Text(s.houseNumber, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onDismiss) { Text("Đóng") } }
    )
}
