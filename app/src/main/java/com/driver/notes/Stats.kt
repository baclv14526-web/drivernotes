package com.driver.notes

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.util.Calendar

private val SLOTS = listOf("Sáng sớm (5–9h)", "Ban ngày (9–17h)", "Chiều tối (17–22h)", "Đêm khuya (22–5h)")

private fun slotOf(t: Long): Int {
    val h = Calendar.getInstance().apply { timeInMillis = t }.get(Calendar.HOUR_OF_DAY)
    return when (h) { in 5..8 -> 0; in 9..16 -> 1; in 17..21 -> 2; else -> 3 }
}

@Composable
private fun Section(title: String) =
    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 20.dp, bottom = 4.dp))

@Composable
private fun BarRow(label: String, value: Int, max: Int, color: Color, trailing: String) {
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.bodyMedium, maxLines = 1, modifier = Modifier.weight(1f))
            Text(trailing, style = MaterialTheme.typography.labelMedium)
        }
        Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(color.copy(alpha = 0.15f))) {
            Box(Modifier.fillMaxWidth(if (max > 0) value / max.toFloat() else 0f).fillMaxHeight().background(color))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun StatsScreen(vm: MainViewModel, close: () -> Unit) {
    val allLogs by vm.encounters.collectAsStateWithLifecycle()
    val types by vm.customerTypes.collectAsStateWithLifecycle()
    val places by vm.places.collectAsStateWithLifecycle()
    var period by remember { mutableStateOf(0) }   // 0 = tháng này, 1 = 30 ngày qua, 2 = tất cả
    BackHandler(onBack = close)

    val from = when (period) {
        0 -> Calendar.getInstance().apply {
            set(Calendar.DAY_OF_MONTH, 1); set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        1 -> System.currentTimeMillis() - 30 * DAY_MS
        else -> 0L
    }
    val logs = allLogs.filter { it.occurredAt >= from }
    val tm = types.associateBy { it.id }
    val pm = places.associateBy { it.id }
    val cautionLevel = AlertLevel.CAUTION.ordinal
    fun level(e: Encounter) = tm[e.customerTypeId]?.level ?: AlertLevel.NORMAL.ordinal

    Scaffold(topBar = {
        TopAppBar(title = { Text("Thống kê khách hàng") }, navigationIcon = { IconButton(close) { Icon(Icons.Default.ArrowBack, "Quay lại") } })
    }) { pad ->
        Column(Modifier.padding(pad).padding(horizontal = 12.dp).verticalScroll(rememberScrollState())) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Tháng này", "30 ngày qua", "Tất cả").forEachIndexed { i, t -> FilterChip(period == i, { period = i }, { Text(t) }) }
            }
            if (logs.isEmpty()) {
                Text("Chưa có lần gặp nào trong khoảng thời gian này.", modifier = Modifier.padding(top = 24.dp))
                return@Column
            }
            Text("${logs.size} lần gặp khách", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(top = 12.dp))
            if (logs.size < 10) Text("Số liệu còn ít, ghi thêm để thống kê đáng tin hơn.", style = MaterialTheme.typography.labelSmall)

            Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AlertLevel.values().forEach { l ->
                    Card(Modifier.weight(1f)) {
                        Column(Modifier.fillMaxWidth().padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("${logs.count { level(it) == l.ordinal }}", style = MaterialTheme.typography.titleLarge, color = l.color, fontWeight = FontWeight.Bold)
                            Text(l.label, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }

            Section("Theo loại khách")
            val byType = logs.groupingBy { it.customerTypeId }.eachCount().entries.sortedByDescending { it.value }
            byType.forEach { (tid, n) ->
                val t = tm[tid]
                BarRow(t?.name ?: "Loại đã xóa", n, byType.first().value, AlertLevel.fromInt(t?.level ?: 1).color, "$n lần (${n * 100 / logs.size}%)")
            }

            Section("Theo kết quả")
            val maxOut = Outcome.values().maxOf { o -> logs.count { it.outcome == o.ordinal } }
            Outcome.values().forEach { o ->
                val n = logs.count { it.outcome == o.ordinal }
                BarRow(o.label, n, maxOut, MaterialTheme.colorScheme.primary, "$n lần")
            }

            Section("Địa điểm hay gặp khách cần chú ý")
            val topPlaces = logs.filter { level(it) >= cautionLevel && it.streetId != null }
                .groupingBy { it.streetId!! }.eachCount().entries.sortedByDescending { it.value }.take(5)
            if (topPlaces.isEmpty()) Text("Chưa có địa điểm nào được gắn với khách cần chú ý.", style = MaterialTheme.typography.bodySmall)
            topPlaces.forEach { (sid, n) ->
                val p = pm[sid]
                BarRow(p?.name ?: "Địa điểm đã xóa", n, topPlaces.first().value, AlertLevel.CAUTION.color, "$n lần")
            }

            Section("Khung giờ")
            val total = IntArray(4); val bad = IntArray(4)
            logs.forEach { e -> val s = slotOf(e.occurredAt); total[s]++; if (level(e) >= cautionLevel) bad[s]++ }
            SLOTS.forEachIndexed { i, name ->
                BarRow(name, total[i], total.max(), MaterialTheme.colorScheme.primary, "${total[i]} lần · ${bad[i]} cần chú ý")
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}
