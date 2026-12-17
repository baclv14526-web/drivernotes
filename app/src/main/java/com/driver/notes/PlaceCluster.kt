package com.driver.notes

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.LocationOff
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Place
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * Thẻ có viền gom nhiều địa điểm:
 * - nhóm khu vực: các địa điểm nằm trong bán kính CLUSTER_RADIUS_M quanh địa điểm làm mốc;
 * - nhóm "Chưa có GPS": các địa điểm chưa có tọa độ.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ClusterCard(group: PlaceGroup, loc: Pair<Double, Double>?, onOpen: (Long) -> Unit, onDelete: (StreetWithImages) -> Unit) {
    val ctx = LocalContext.current
    val members = group.members
    val accent = if (group.noGps) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary
    val rowIconColor = MaterialTheme.colorScheme.primary
    val first = members.first().street
    val fla = first.lat
    val fln = first.lng
    val nearest = if (!group.noGps && loc != null && fla != null && fln != null) distanceMeters(loc.first, loc.second, fla, fln) else null

    OutlinedCard(Modifier.fillMaxWidth(), border = BorderStroke(2.dp, accent)) {
        Column {
            Row(Modifier.fillMaxWidth().background(accent.copy(alpha = 0.10f)).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(if (group.noGps) Icons.Default.LocationOff else Icons.Default.Place, null, tint = accent)
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    val title = if (group.noGps) "Chưa có tọa độ GPS · ${group.total} địa điểm" + (if (group.parts > 1) " (phần ${group.part}/${group.parts})" else "")
                    else "Khu vực gần nhau · ${members.size} địa điểm"
                    Text(title, style = MaterialTheme.typography.titleSmall, color = accent, fontWeight = FontWeight.Bold)
                    Text(
                        if (group.noGps) "Mở từng địa điểm và bấm biểu tượng định vị để bổ sung tọa độ"
                        else "Trong bán kính ${(CLUSTER_RADIUS_M / 1000).toInt()} km quanh địa điểm đầu tiên" +
                            (nearest?.let { " · địa điểm đó cách bạn ${formatDistance(it)}" } ?: ""),
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }
            members.forEachIndexed { i, w ->
                if (i > 0) HorizontalDivider()
                val st = w.street
                val pt = PlaceType.fromKey(st.type)
                val la = st.lat
                val ln = st.lng
                Row(
                    Modifier.fillMaxWidth().clickable { onOpen(st.id) }.padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(pt.icon, null, Modifier.size(20.dp), tint = rowIconColor)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(st.name, style = MaterialTheme.typography.titleSmall)
                        val sub = listOfNotNull(
                            pt.label,
                            st.houseNumber.takeIf { it.isNotBlank() }?.let { "Số nhà: $it" },
                            if (loc != null && la != null && ln != null) "cách bạn ${formatDistance(distanceMeters(loc.first, loc.second, la, ln))}" else null
                        ).joinToString(" · ")
                        Text(sub, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        val tags = st.tagList()
                        if (tags.isNotEmpty()) FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.padding(top = 4.dp)
                        ) {
                            tags.forEach { t ->
                                Box(Modifier.background(Color(0xFFC62828), RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 2.dp)) {
                                    Text("#$t", style = MaterialTheme.typography.labelSmall, color = Color.White)
                                }
                            }
                        }
                        if (w.images.isNotEmpty() || w.videos.isNotEmpty())
                            Text("${w.images.size} ảnh · ${w.videos.size} video", style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp))
                    }
                    if (la != null && ln != null) IconButton({ openMaps(ctx, la, ln, st.name) }) { Icon(Icons.Default.Map, "Mở Google Maps") }
                    IconButton({ onDelete(w) }) { Icon(Icons.Default.Delete, "Xóa") }
                }
            }
        }
    }
}
