package com.driver.notes

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

private val UTC: TimeZone = TimeZone.getTimeZone("UTC")
private val WEEKDAYS = listOf("Thứ Hai", "Thứ Ba", "Thứ Tư", "Thứ Năm", "Thứ Sáu", "Thứ Bảy", "Chủ nhật")
private val WEEKDAYS_SHORT = listOf("T2", "T3", "T4", "T5", "T6", "T7", "CN")
private val SHORT_COLOR = Color(0xFFC62828)   // thiếu
private val OVER_COLOR = Color(0xFF2E7D32)    // dư

/** Số ngày kể từ 1/1/1970 theo giờ địa phương. */
fun dayOf(ms: Long): Long = Math.floorDiv(ms + TimeZone.getDefault().getOffset(ms), DAY_MS)
private fun mondayIndex(day: Long): Int = Math.floorMod(day + 3, 7L).toInt()   // 0 = Thứ Hai
private fun fmtDay(day: Long, pattern: String): String =
    SimpleDateFormat(pattern, Locale.US).apply { timeZone = UTC }.format(Date(day * DAY_MS))
private fun money(v: Long): String = NumberFormat.getIntegerInstance(Locale("vi", "VN")).format(v) + " đ"

/** Khoảng [đầu, cuối] của kỳ. mode: 0 = ngày, 1 = tuần (T2–CN), 2 = tháng; offset ≤ 0: số kỳ lùi lại. */
private fun periodRange(mode: Int, offset: Int, today: Long): Pair<Long, Long> = when (mode) {
    0 -> (today + offset) to (today + offset)
    1 -> { val s = today - mondayIndex(today) + 7L * offset; s to s + 6 }
    else -> {
        val c = Calendar.getInstance(UTC).apply {
            timeInMillis = today * DAY_MS; set(Calendar.DAY_OF_MONTH, 1); add(Calendar.MONTH, offset)
        }
        val s = c.timeInMillis / DAY_MS
        s to s + c.getActualMaximum(Calendar.DAY_OF_MONTH) - 1
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IncomeScreen(vm: MainViewModel, themeMode: Int, onTheme: () -> Unit, bottomBar: @Composable () -> Unit) {
    val days by vm.incomeDays.collectAsStateWithLifecycle()
    val default by vm.dailyTarget.collectAsStateWithLifecycle()
    var mode by remember { mutableStateOf(0) }
    var offset by remember { mutableStateOf(0) }
    var editDay by remember { mutableStateOf<Long?>(null) }
    var showSettings by remember { mutableStateOf(false) }

    val today = dayOf(System.currentTimeMillis())
    val (start, end) = periodRange(mode, offset, today)
    val map = remember(days) { days.associateBy { it.epochDay } }
    fun targetOf(d: Long): Long = map[d]?.target ?: default
    fun actualOf(d: Long): Long = map[d]?.actual ?: 0L

    val upTo = minOf(end, today)
    val past = (start..upTo).toList()                 // chỉ tính các ngày đã qua, đến hết hôm nay
    val expected = past.sumOf { targetOf(it) }
    val actual = past.sumOf { actualOf(it) }
    val diff = actual - expected
    val fullTarget = (start..end).sumOf { targetOf(it) }
    val remainingDays = (end - upTo).toInt()

    editDay?.let { d ->
        IncomeDialog(d, map[d], default, { a, t -> vm.saveIncome(d, a, t); editDay = null }, { vm.deleteIncome(d); editDay = null }) { editDay = null }
    }
    if (showSettings) TargetDialog(default, { vm.setDailyTarget(it); showSettings = false }) { showSettings = false }

    val label = when (mode) {
        0 -> (if (offset == 0) "Hôm nay · " else if (offset == -1) "Hôm qua · " else "") +
            "${WEEKDAYS[mondayIndex(start)]}, ${fmtDay(start, "dd/MM/yyyy")}"
        1 -> "Tuần ${fmtDay(start, "dd/MM")} – ${fmtDay(end, "dd/MM")}" + if (offset == 0) " (tuần này)" else ""
        else -> "Tháng ${fmtDay(start, "MM/yyyy")}" + if (offset == 0) " (tháng này)" else ""
    }
    val scope = listOf("ngày", "tuần", "tháng")[mode]

    Scaffold(
        topBar = {
            Column {
                TopAppBar(title = { Text("Thu nhập") }, actions = {
                    IconButton({ showSettings = true }) { Icon(Icons.Default.Settings, "Kỳ vọng mặc định") }
                    IconButton(onTheme) {
                        Icon(when (themeMode) { 1 -> Icons.Default.LightMode; 2 -> Icons.Default.DarkMode; else -> Icons.Default.BrightnessAuto }, "Đổi giao diện")
                    }
                })
                TabRow(selectedTabIndex = mode) {
                    listOf("Ngày", "Tuần", "Tháng").forEachIndexed { i, t -> Tab(mode == i, { mode = i; offset = 0 }, text = { Text(t) }) }
                }
            }
        },
        bottomBar = bottomBar,
        floatingActionButton = {
            // Ở chế độ ngày đang xem ngày nào thì nhập cho ngày đó, còn lại nhập cho hôm nay
            ExtendedFloatingActionButton(
                onClick = { editDay = if (mode == 0) start else today },
                icon = { Icon(Icons.Default.Add, null) }, text = { Text("Nhập thu nhập") })
        }
    ) { pad ->
        Column(Modifier.padding(pad).padding(horizontal = 12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton({ offset-- }) { Icon(Icons.Default.ChevronLeft, "Kỳ trước") }
                Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, maxLines = 2)
                IconButton({ offset++ }, enabled = offset < 0) { Icon(Icons.Default.ChevronRight, "Kỳ sau") }
            }

            val (headline, hc) = when {
                diff < 0 -> "Còn thiếu ${money(-diff)}" to SHORT_COLOR
                diff > 0 -> "Dư ${money(diff)}" to OVER_COLOR
                else -> "Đạt đúng kỳ vọng" to MaterialTheme.colorScheme.primary
            }
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = hc.copy(alpha = 0.12f).compositeOver(MaterialTheme.colorScheme.surface))) {
                Column(Modifier.padding(16.dp)) {
                    Text("So với kỳ vọng $scope", style = MaterialTheme.typography.labelMedium)
                    Text(headline, style = MaterialTheme.typography.headlineSmall, color = hc, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column { Text("Thực tế", style = MaterialTheme.typography.labelSmall); Text(money(actual), style = MaterialTheme.typography.titleMedium) }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(if (mode == 0) "Kỳ vọng" else "Kỳ vọng đến hôm nay", style = MaterialTheme.typography.labelSmall)
                            Text(money(expected), style = MaterialTheme.typography.titleMedium)
                        }
                    }
                    if (mode != 0 || offset == 0) {
                        Spacer(Modifier.height(10.dp))
                        LinearProgressIndicator(progress = { if (fullTarget > 0) (actual.toFloat() / fullTarget).coerceIn(0f, 1f) else 0f }, modifier = Modifier.fillMaxWidth())
                        Text("Mục tiêu cả $scope: ${money(fullTarget)} · đã đạt ${if (fullTarget > 0) actual * 100 / fullTarget else 0}%",
                            style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 4.dp))
                        if (remainingDays > 0 && fullTarget > actual)
                            Text("Cần thêm ${money((fullTarget - actual + remainingDays - 1) / remainingDays)}/ngày trong $remainingDays ngày còn lại để đạt mục tiêu.",
                                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }

            Text("Chi tiết từng ngày (bấm để sửa)", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 88.dp)) {
                items(past.reversed(), key = { it }) { d ->
                    val entry = map[d]
                    val t = targetOf(d); val a = actualOf(d); val df = a - t
                    Card(Modifier.fillMaxWidth().clickable { editDay = d }) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("${WEEKDAYS_SHORT[mondayIndex(d)]} · ${fmtDay(d, "dd/MM")}" + if (d == today) " · Hôm nay" else "", style = MaterialTheme.typography.titleSmall)
                                Text("Kỳ vọng ${money(t)}", style = MaterialTheme.typography.labelSmall)
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(if (entry == null) "Chưa nhập" else money(a), style = MaterialTheme.typography.titleSmall)
                                when {
                                    t == 0L && a == 0L -> Text("Ngày nghỉ", style = MaterialTheme.typography.labelMedium)
                                    df < 0 -> Text("Thiếu ${money(-df)}", style = MaterialTheme.typography.labelMedium, color = SHORT_COLOR)
                                    df > 0 -> Text("Dư ${money(df)}", style = MaterialTheme.typography.labelMedium, color = OVER_COLOR)
                                    else -> Text("Đạt kỳ vọng", style = MaterialTheme.typography.labelMedium, color = OVER_COLOR)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun IncomeDialog(day: Long, existing: IncomeDay?, default: Long, onSave: (Long, Long) -> Unit, onDelete: () -> Unit, onDismiss: () -> Unit) {
    var actual by remember { mutableStateOf((existing?.actual ?: 0L).let { if (it == 0L) "" else it.toString() }) }
    var target by remember { mutableStateOf((existing?.target ?: default).toString()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Thu nhập ngày ${fmtDay(day, "dd/MM/yyyy")}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(actual, { actual = it.filter(Char::isDigit).take(12) }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("Thu nhập thực tế (đ)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    supportingText = { Text(money(actual.toLongOrNull() ?: 0L)) })
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(10_000L, 20_000L, 30_000L, 50_000L, 100_000L).forEach { v ->
                        AssistChip({ actual = ((actual.toLongOrNull() ?: 0L) + v).toString() }, { Text("+${v / 1000}k") })
                    }
                }
                OutlinedTextField(target, { target = it.filter(Char::isDigit).take(12) }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("Kỳ vọng ngày này (đ)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    supportingText = { Text("Nhập 0 nếu hôm đó nghỉ") })
            }
        },
        confirmButton = { TextButton({ onSave(actual.toLongOrNull() ?: 0L, target.toLongOrNull() ?: default) }) { Text("Lưu") } },
        dismissButton = {
            Row {
                if (existing != null) TextButton(onDelete) { Text("Xóa") }
                TextButton(onDismiss) { Text("Hủy") }
            }
        }
    )
}

@Composable
private fun TargetDialog(current: Long, onSave: (Long) -> Unit, onDismiss: () -> Unit) {
    var v by remember { mutableStateOf(current.toString()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Kỳ vọng mặc định mỗi ngày") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(v, { v = it.filter(Char::isDigit).take(12) }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("Số tiền (đ)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    supportingText = { Text(money(v.toLongOrNull() ?: 0L)) })
                Text("Áp dụng cho các ngày chưa nhập thu nhập. Ngày đã nhập giữ nguyên kỳ vọng đã lưu.", style = MaterialTheme.typography.labelSmall)
            }
        },
        confirmButton = { TextButton({ onSave(v.toLongOrNull() ?: current) }) { Text("Lưu") } },
        dismissButton = { TextButton(onDismiss) { Text("Hủy") } }
    )
}
