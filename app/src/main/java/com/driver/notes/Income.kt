package com.driver.notes

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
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
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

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
    val entries by vm.incomeEntries.collectAsStateWithLifecycle()
    var mode by remember { mutableStateOf(0) }
    var offset by remember { mutableStateOf(0) }
    var editDay by remember { mutableStateOf<Long?>(null) }
    var showSettings by remember { mutableStateOf(false) }
    var dayCumulative by remember { mutableStateOf(true) }   // biểu đồ ngày: true = cộng dồn, false = từng lần
    val snack = remember { SnackbarHostState() }
    val uiScope = rememberCoroutineScope()
    var cumulative by remember { mutableStateOf(false) }   // biểu đồ tuần: false = theo ngày, true = cộng dồn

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
        snackbarHost = { SnackbarHost(snack) },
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
                        if (mode == 2 && past.isNotEmpty()) {
                            // Dự định cả tháng = trung bình mỗi ngày (từ đầu tháng đến hôm nay, ngày chưa nhập tính 0) × tổng số ngày của tháng (cả T7, CN)
                            val monthDays = end - start + 1
                            val avg = actual / past.size
                            val projected = (actual * monthDays + past.size / 2) / past.size
                            Text("Thu nhập dự định của tháng: ${money(projected)}",
                                style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 4.dp))
                            Text("= trung bình ${money(avg)}/ngày (${past.size} ngày từ đầu tháng đến hiện tại) × $monthDays ngày của tháng, tính cả thứ 7 và chủ nhật",
                                style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }

            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(top = 12.dp, bottom = 88.dp)) {
                if (mode == 0) {
                    val dayEntries = entries.filter { it.epochDay == start }
                    if (start == today) item {
                        QuickAddCard { v ->
                            vm.addIncome(v) { id ->
                                uiScope.launch {
                                    val r = snack.showSnackbar("Đã cộng ${money(v)}", actionLabel = "Hoàn tác", duration = SnackbarDuration.Long)
                                    if (r == SnackbarResult.ActionPerformed) vm.removeEntryById(id)
                                }
                            }
                        }
                    }
                    item { DayChart(dayEntries, dayCumulative) { dayCumulative = it } }
                    if (dayEntries.isNotEmpty()) item {
                        EntryList(dayEntries) { e ->
                            vm.removeEntry(e)
                            uiScope.launch {
                                val r = snack.showSnackbar("Đã xóa một lần ghi", actionLabel = "Hoàn tác", duration = SnackbarDuration.Long)
                                if (r == SnackbarResult.ActionPerformed) vm.restoreEntry(e)
                            }
                        }
                    }
                }
                if (mode == 1) item {
                    WeekChart(
                        start, today,
                        (0..6).map { targetOf(start + it) },
                        (0..6).map { i -> val d = start + i; if (d <= today) actualOf(d) else null },   // ngày chưa tới: chưa có số liệu
                        cumulative
                    ) { cumulative = it }
                }
                if (mode == 2) item {
                    MonthChart(buildWeeks(start, end, today, { targetOf(it) }, { actualOf(it) }), today)
                }
                item { Text("Chi tiết từng ngày (bấm để sửa)", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 4.dp)) }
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

/** Chia trục tung thành các mốc "đẹp" (10k, 20k, 50k, 100k, ...). */
private fun niceStep(raw: Double): Long =
    listOf(10_000L, 20_000L, 50_000L, 100_000L, 200_000L, 500_000L, 1_000_000L, 2_000_000L, 5_000_000L, 10_000_000L)
        .firstOrNull { it >= raw } ?: 10_000_000L

private fun shortMoney(v: Long): String = when {
    v == 0L -> "0"
    v >= 1_000_000L -> if (v % 1_000_000L == 0L) "${v / 1_000_000L}tr" else String.format(Locale("vi"), "%.1ftr", v / 1_000_000.0)
    else -> "${v / 1000}k"
}

/**
 * Biểu đồ đường cho 1 tuần (Thứ Hai → Chủ nhật): đỏ = kỳ vọng, xanh = thực tế.
 * expected: 7 giá trị; actual: 7 giá trị, null với ngày chưa tới (đường xanh dừng ở hôm nay).
 */
@Composable
private fun WeekChart(start: Long, today: Long, expected: List<Long>, actual: List<Long?>, cumulative: Boolean, onMode: (Boolean) -> Unit) {
    val exp: List<Long> = if (cumulative) expected.runningFold(0L) { a, b -> a + b }.drop(1) else expected
    val act: List<Long?> = if (cumulative) {
        var sum = 0L
        actual.map { v -> if (v == null) null else { sum += v; sum } }
    } else actual
    val maxV = maxOf(exp.max(), act.filterNotNull().maxOrNull() ?: 0L, 1L)
    val step = niceStep(maxV / 4.0)
    val top = step * 4
    val todayIdx = (today - start).toInt()
    val measurer = rememberTextMeasurer()
    val gridColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val bandColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)
    val leftPad = 44.dp

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Text("Biểu đồ tuần", style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 4.dp)) {
                FilterChip(!cumulative, { onMode(false) }, { Text("Theo ngày") })
                FilterChip(cumulative, { onMode(true) }, { Text("Cộng dồn") })
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).background(SHORT_COLOR, CircleShape))
                Spacer(Modifier.width(6.dp)); Text("Kỳ vọng", style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.width(16.dp))
                Box(Modifier.size(10.dp).background(OVER_COLOR, CircleShape))
                Spacer(Modifier.width(6.dp)); Text("Thực tế", style = MaterialTheme.typography.labelMedium)
            }
            Canvas(Modifier.fillMaxWidth().height(180.dp).padding(top = 8.dp)) {
                val lp = leftPad.toPx()
                val topPad = 8.dp.toPx()
                val plotH = size.height - topPad - 4.dp.toPx()
                val colW = (size.width - lp) / 7f
                fun yOf(v: Long) = topPad + plotH * (1f - v.toFloat() / top)
                fun xOf(i: Int) = lp + colW * (i + 0.5f)

                if (todayIdx in 0..6) drawRect(bandColor, Offset(lp + colW * todayIdx, topPad), Size(colW, plotH))
                for (k in 0..4) {
                    val v = step * k
                    val y = yOf(v)
                    drawLine(gridColor, Offset(lp, y), Offset(size.width, y), 1.dp.toPx())
                    val layout = measurer.measure(AnnotatedString(shortMoney(v)), TextStyle(fontSize = 10.sp, color = labelColor))
                    drawText(layout, topLeft = Offset(lp - layout.size.width - 6.dp.toPx(), y - layout.size.height / 2f))
                }
                fun series(values: List<Long?>, color: androidx.compose.ui.graphics.Color) {
                    val path = Path()
                    var started = false
                    values.forEachIndexed { i, v ->
                        if (v != null) {
                            if (!started) { path.moveTo(xOf(i), yOf(v)); started = true } else path.lineTo(xOf(i), yOf(v))
                        }
                    }
                    drawPath(path, color, style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                    values.forEachIndexed { i, v -> if (v != null) drawCircle(color, 4.5.dp.toPx(), Offset(xOf(i), yOf(v))) }
                }
                series(exp, SHORT_COLOR)
                series(act, OVER_COLOR)
            }
            Row(Modifier.padding(start = leftPad)) {
                for (i in 0..6) {
                    Text(
                        WEEKDAYS_SHORT[i] + "\n" + fmtDay(start + i, "dd/MM"),
                        Modifier.weight(1f), textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (i == todayIdx) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = if (i == todayIdx) FontWeight.Bold else FontWeight.Normal
                    )
                }
            }
        }
    }
}

/** Một tuần (T2–CN) nằm trong tháng; tuần đầu/cuối của tháng có thể ngắn hơn 7 ngày. */
private data class WeekStat(
    val no: Int, val s: Long, val e: Long,
    val expected: Long,          // kỳ vọng cả tuần (kể cả ngày chưa tới)
    val expectedToDate: Long,    // kỳ vọng các ngày đã qua đến hôm nay
    val actual: Long?            // thực tế; null nếu tuần chưa bắt đầu
)

private fun buildWeeks(start: Long, end: Long, today: Long, target: (Long) -> Long, actual: (Long) -> Long): List<WeekStat> {
    val out = mutableListOf<WeekStat>()
    var s = start
    var no = 1
    while (s <= end) {
        val e = minOf(s + (6 - mondayIndex(s)), end)   // đến Chủ nhật hoặc hết tháng
        val upTo = minOf(e, today)
        out += WeekStat(
            no++, s, e,
            (s..e).sumOf { target(it) },
            if (s <= today) (s..upTo).sumOf { target(it) } else 0L,
            if (s <= today) (s..upTo).sumOf { actual(it) } else null
        )
        s = e + 1
    }
    return out
}

private fun rangeLabel(s: Long, e: Long): String =
    if (s == e) "${fmtDay(s, "d")}/${fmtDay(s, "MM")}" else "${fmtDay(s, "d")}–${fmtDay(e, "d")}/${fmtDay(e, "MM")}"

/** Biểu đồ cột các tuần trong tháng: mỗi tuần 2 cột, đỏ = kỳ vọng cả tuần, xanh = thực tế. */
@Composable
private fun MonthChart(weeks: List<WeekStat>, today: Long) {
    val maxV = maxOf(weeks.maxOf { it.expected }, weeks.maxOf { it.actual ?: 0L }, 1L)
    val step = niceStep(maxV / 4.0)
    val top = step * 4
    val measurer = rememberTextMeasurer()
    val gridColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val bandColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)
    val leftPad = 44.dp

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Text("Biểu đồ các tuần trong tháng", style = MaterialTheme.typography.titleSmall)
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
                Box(Modifier.size(10.dp).background(SHORT_COLOR, CircleShape))
                Spacer(Modifier.width(6.dp)); Text("Kỳ vọng cả tuần", style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.width(16.dp))
                Box(Modifier.size(10.dp).background(OVER_COLOR, CircleShape))
                Spacer(Modifier.width(6.dp)); Text("Thực tế", style = MaterialTheme.typography.labelMedium)
            }
            Canvas(Modifier.fillMaxWidth().height(200.dp).padding(top = 4.dp)) {
                val lp = leftPad.toPx()
                val topPad = 16.dp.toPx()                       // chừa chỗ cho số trên đầu cột
                val plotH = size.height - topPad - 4.dp.toPx()
                val colW = (size.width - lp) / weeks.size
                fun yOf(v: Long) = topPad + plotH * (1f - v.toFloat() / top)

                for (k in 0..4) {
                    val v = step * k
                    val y = yOf(v)
                    drawLine(gridColor, Offset(lp, y), Offset(size.width, y), 1.dp.toPx())
                    val layout = measurer.measure(AnnotatedString(shortMoney(v)), TextStyle(fontSize = 10.sp, color = labelColor))
                    drawText(layout, topLeft = Offset(lp - layout.size.width - 6.dp.toPx(), y - layout.size.height / 2f))
                }
                weeks.forEachIndexed { i, w ->
                    if (today in w.s..w.e) drawRect(bandColor, Offset(lp + colW * i, topPad), Size(colW, plotH))
                    val cx = lp + colW * (i + 0.5f)
                    val bw = minOf(colW * 0.34f, 26.dp.toPx())
                    val gap = 1.dp.toPx()
                    fun bar(v: Long, left: Float, color: Color) {
                        val y = yOf(v)
                        drawRoundRect(color, Offset(left, y), Size(bw, topPad + plotH - y), CornerRadius(3.dp.toPx()))
                    }
                    bar(w.expected, cx - bw - gap, SHORT_COLOR)
                    val a = w.actual
                    if (a != null) {
                        bar(a, cx + gap, OVER_COLOR)
                        val layout = measurer.measure(AnnotatedString(shortMoney(a)), TextStyle(fontSize = 9.sp, color = labelColor))
                        drawText(layout, topLeft = Offset(cx + gap + bw / 2f - layout.size.width / 2f, (yOf(a) - layout.size.height - 2.dp.toPx()).coerceAtLeast(0f)))
                    }
                }
            }
            Row(Modifier.padding(start = leftPad)) {
                weeks.forEach { w ->
                    val current = today in w.s..w.e
                    Text(
                        "Tuần ${w.no}\n" + if (w.s == w.e) fmtDay(w.s, "d") else "${fmtDay(w.s, "d")}–${fmtDay(w.e, "d")}",
                        Modifier.weight(1f), textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = if (current) FontWeight.Bold else FontWeight.Normal
                    )
                }
            }

            Text("Thiếu / dư so với kỳ vọng, tính đến hôm nay", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
            weeks.forEach { w ->
                val a = w.actual
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Tuần ${w.no} · ${rangeLabel(w.s, w.e)}", style = MaterialTheme.typography.titleSmall)
                        Text(if (a == null) "Kỳ vọng ${money(w.expected)}" else "Thực tế ${money(a)} · Kỳ vọng tuần ${money(w.expected)}",
                            style = MaterialTheme.typography.labelSmall)
                    }
                    if (a == null) Text("Chưa tới", style = MaterialTheme.typography.labelMedium)
                    else {
                        val d = a - w.expectedToDate
                        when {
                            d < 0 -> Text("Thiếu ${money(-d)}", style = MaterialTheme.typography.labelMedium, color = SHORT_COLOR)
                            d > 0 -> Text("Dư ${money(d)}", style = MaterialTheme.typography.labelMedium, color = OVER_COLOR)
                            else -> Text("Đạt kỳ vọng", style = MaterialTheme.typography.labelMedium, color = OVER_COLOR)
                        }
                    }
                }
            }
        }
    }
}

/** Đổi số giờ (ví dụ 8.5) thành "08:30". */
private fun clock(h: Float): String {
    val m = (h * 60).roundToInt() % (24 * 60)
    return String.format(Locale.US, "%02d:%02d", m / 60, m % 60)
}

private fun minutesOfDay(ms: Long): Int {
    val c = Calendar.getInstance().apply { timeInMillis = ms }
    return c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE)
}

/** Các nút cộng nhanh cho hôm nay: bấm một lần là ghi tiền kèm giờ hiện tại. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuickAddCard(onAdd: (Long) -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Text("Thêm nhanh (app tự ghi lại giờ)", style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(10_000L, 20_000L, 30_000L, 50_000L, 100_000L).forEach { v ->
                    AssistChip({ onAdd(v) }, { Text("+${v / 1000}k") })
                }
            }
        }
    }
}

/**
 * Đồ thị thu nhập trong ngày: trục ngang là giờ, trục dọc là số tiền, chỉ một đường xanh.
 * cumulative = true: tổng tiền tại từng thời điểm; false: số tiền của từng lần ghi.
 */
@Composable
private fun DayChart(entries: List<IncomeEntry>, cumulative: Boolean, onMode: (Boolean) -> Unit) {
    val timed = entries.filter { it.occurredAt != null }.sortedBy { it.occurredAt }
    val baseline = entries.filter { it.occurredAt == null }.sumOf { it.amount }   // số tiền có từ trước, không rõ giờ
    val measurer = rememberTextMeasurer()
    val gridColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val leftPad = 44.dp

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Text("Biểu đồ thu nhập trong ngày", style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 4.dp)) {
                FilterChip(cumulative, { onMode(true) }, { Text("Cộng dồn") })
                FilterChip(!cumulative, { onMode(false) }, { Text("Từng lần") })
            }
            if (timed.isEmpty()) {
                Text("Chưa có giờ ghi cho ngày này. Từ nay, mỗi lần bạn thêm tiền (nút +10k… hoặc “Nhập thu nhập”), app sẽ ghi lại giờ để vẽ đồ thị.",
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 8.dp))
                return@Column
            }
            var cum = baseline
            val pts: List<Pair<Float, Long>> = timed.map { e -> cum += e.amount; (minutesOfDay(e.occurredAt!!) / 60f) to (if (cumulative) cum else e.amount) }
            // Trục giờ bắt đầu đúng từ lần ghi đầu tiên và kết thúc ở lần ghi cuối (tối thiểu 1 giờ để đồ thị không bị dồn một điểm)
            val xMin = pts.first().first
            val span = maxOf(pts.last().first - xMin, 1f)
            val xMax = xMin + span
            val line = pts
            val lo = minOf(0L, line.minOf { it.second })
            val hi = maxOf(1L, line.maxOf { it.second })
            val step = niceStep((hi - lo) / 4.0)
            val loT = Math.floorDiv(lo, step) * step
            val n = maxOf(1, ceil((hi - loT).toDouble() / step).toInt())
            val topT = loT + n * step
            val tick = listOf(0.25f, 0.5f, 1f, 2f, 3f, 4f, 6f).first { span / it <= 5f }   // khoảng chia nhãn giờ, tối đa ~5 nhãn

            Text("Từ ${clock(xMin)} đến ${clock(pts.last().first)} · ${timed.size} lần ghi",
                style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 4.dp))
            Canvas(Modifier.fillMaxWidth().height(220.dp).padding(top = 4.dp)) {
                val lp = leftPad.toPx()
                val rp = 20.dp.toPx()
                val topPad = 16.dp.toPx()
                val botPad = 20.dp.toPx()
                val plotW = size.width - lp - rp
                val plotH = size.height - topPad - botPad
                fun xOf(h: Float) = lp + plotW * (h - xMin) / (xMax - xMin)
                fun yOf(v: Long) = topPad + plotH * (1f - (v - loT).toFloat() / (topT - loT))

                for (k in 0..n) {
                    val v = loT + step * k
                    val y = yOf(v)
                    drawLine(if (v == 0L) labelColor.copy(alpha = 0.5f) else gridColor, Offset(lp, y), Offset(size.width - rp, y), 1.dp.toPx())
                    val layout = measurer.measure(AnnotatedString(shortMoney(v)), TextStyle(fontSize = 10.sp, color = labelColor))
                    drawText(layout, topLeft = Offset(lp - layout.size.width - 6.dp.toPx(), y - layout.size.height / 2f))
                }
                fun xLabel(hr: Float) {
                    val layout = measurer.measure(AnnotatedString(clock(hr)), TextStyle(fontSize = 10.sp, color = labelColor))
                    drawText(layout, topLeft = Offset(xOf(hr) - layout.size.width / 2f, topPad + plotH + 3.dp.toPx()))
                }
                val minGap = plotW * 0.14f   // không vẽ nhãn giờ trung gian quá sát nhãn đầu/cuối
                var h = ceil(xMin / tick) * tick
                while (h <= xMax) {
                    val x = xOf(h)
                    drawLine(gridColor, Offset(x, topPad), Offset(x, topPad + plotH), 1.dp.toPx())
                    if (x - xOf(xMin) > minGap && xOf(xMax) - x > minGap) xLabel(h)
                    h += tick
                }
                xLabel(xMin)
                xLabel(xMax)
                val path = Path()
                line.forEachIndexed { i, (hx, v) -> if (i == 0) path.moveTo(xOf(hx), yOf(v)) else path.lineTo(xOf(hx), yOf(v)) }
                drawPath(path, OVER_COLOR, style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                pts.forEach { (hx, v) -> drawCircle(OVER_COLOR, 4.5.dp.toPx(), Offset(xOf(hx), yOf(v))) }

                val (lx, lv) = pts.last()
                val lay = measurer.measure(AnnotatedString(shortMoney(lv)), TextStyle(fontSize = 10.sp, color = labelColor))
                drawText(lay, topLeft = Offset(
                    (xOf(lx) - lay.size.width / 2f).coerceIn(lp, size.width - rp - lay.size.width),
                    (yOf(lv) - lay.size.height - 6.dp.toPx()).coerceAtLeast(0f)))
            }
        }
    }
}

/** Danh sách các lần ghi trong ngày; xóa một lần sẽ trừ lại khỏi tổng. */
@Composable
private fun EntryList(entries: List<IncomeEntry>, onDelete: (IncomeEntry) -> Unit) {
    val sorted = entries.sortedWith(compareBy<IncomeEntry>({ it.occurredAt ?: Long.MIN_VALUE }, { it.id }))
    val fmt = remember { SimpleDateFormat("HH:mm", Locale.US) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Text("Các lần ghi trong ngày (${sorted.size})", style = MaterialTheme.typography.titleSmall)
            sorted.forEach { e ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(e.occurredAt?.let { fmt.format(Date(it)) } ?: "Trước đó", Modifier.width(72.dp), style = MaterialTheme.typography.labelMedium)
                    Text((if (e.amount > 0) "+" else "") + money(e.amount), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
                        color = if (e.amount < 0) SHORT_COLOR else OVER_COLOR)
                    IconButton({ onDelete(e) }) { Icon(Icons.Default.Delete, "Xóa lần ghi này") }
                }
            }
        }
    }
}
