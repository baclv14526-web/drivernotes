package com.driver.notes

import android.content.Intent
import android.net.Uri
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
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/** Thanh điều hướng dưới: 0 = Địa điểm, 1 = Khách hàng. */
@Composable
fun MainBottomBar(tab: Int, onTab: (Int) -> Unit) {
    NavigationBar {
        NavigationBarItem(tab == 0, { onTab(0) }, { Icon(Icons.Default.Place, null) }, label = { Text("Địa điểm") })
        NavigationBarItem(tab == 1, { onTab(1) }, { Icon(Icons.Default.People, null) }, label = { Text("Khách hàng") })
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CustomerScreen(vm: MainViewModel, themeMode: Int, onTheme: () -> Unit, bottomBar: @Composable () -> Unit, onEdit: (Long) -> Unit) {
    val all by vm.customerTypes.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    var levelF by remember { mutableStateOf<Int?>(null) }
    var open by remember { mutableStateOf<Long?>(null) }
    var toDelete by remember { mutableStateOf<CustomerType?>(null) }
    val shown = all.filter { levelF == null || it.level == levelF }

    toDelete?.let { c ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("Xóa loại khách này?") },
            text = { Text("“${c.name}” sẽ bị xóa, không thể khôi phục.") },
            confirmButton = { TextButton({ vm.deleteCustomerType(c); toDelete = null }) { Text("Xóa") } },
            dismissButton = { TextButton({ toDelete = null }) { Text("Hủy") } }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(title = { Text("Loại khách hàng") }, actions = {
                IconButton(onTheme) {
                    Icon(when (themeMode) { 1 -> Icons.Default.LightMode; 2 -> Icons.Default.DarkMode; else -> Icons.Default.BrightnessAuto }, "Đổi giao diện")
                }
            })
        },
        bottomBar = bottomBar,
        floatingActionButton = { FloatingActionButton({ onEdit(0) }) { Icon(Icons.Default.Add, "Thêm") } }
    ) { pad ->
        Column(Modifier.padding(pad).padding(horizontal = 12.dp)) {
            Text("Chỉ ghi hành vi, không lưu tên, số điện thoại hay biển số của khách.", style = MaterialTheme.typography.labelSmall)
            Text("Tổng cộng ${all.size} loại · đang hiển thị ${shown.size}", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 4.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 8.dp)) {
                item { FilterChip(levelF == null, { levelF = null }, { Text("Tất cả (${all.size})") }) }
                items(AlertLevel.values().toList()) { l ->
                    FilterChip(levelF == l.ordinal, { levelF = if (levelF == l.ordinal) null else l.ordinal },
                        { Text("${l.label} (${all.count { it.level == l.ordinal }})") },
                        leadingIcon = { Icon(l.icon, null, Modifier.size(18.dp), tint = l.color) })
                }
            }
            if (shown.isEmpty()) Box(Modifier.fillMaxSize(), Alignment.Center) {
                Text(if (all.isEmpty()) "Chưa có loại khách nào" else "Không có loại khách phù hợp")
            }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 80.dp)) {
                items(shown, key = { it.id }) { c ->
                    val lv = AlertLevel.fromInt(c.level)
                    val expanded = open == c.id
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
                                    Text(lv.label, style = MaterialTheme.typography.labelSmall, color = lv.color)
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
                                    TextButton({ toDelete = c }) { Text("Xóa") }
                                    if (lv == AlertLevel.DANGER) Button(
                                        { runCatching { ctx.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:113"))) } },
                                        colors = ButtonDefaults.buttonColors(containerColor = lv.color, contentColor = androidx.compose.ui.graphics.Color.White)
                                    ) { Icon(Icons.Default.Phone, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("Gọi 113") }
                                }
                            }
                        }
                    }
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
    LaunchedEffect(id) {
        if (id > 0) vm.loadCustomerType(id)?.let { name = it.name; level = it.level; signs = it.signs; advice = it.advice }
    }
    BackHandler(onBack = close)
    Scaffold(topBar = {
        TopAppBar(
            title = { Text(if (id > 0) "Sửa loại khách" else "Thêm loại khách") },
            navigationIcon = { IconButton(close) { Icon(Icons.Default.ArrowBack, null) } },
            actions = { IconButton({ if (name.isNotBlank()) vm.saveCustomerType(id, name, level, signs, advice, close) }) { Icon(Icons.Default.Check, "Lưu") } }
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
