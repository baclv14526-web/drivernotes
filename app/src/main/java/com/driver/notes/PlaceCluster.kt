package com.driver.notes

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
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

/** Một thẻ có viền gom nhiều địa điểm nằm gần nhau (trong bán kính CLUSTER_RADIUS_M). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ClusterCard(members: List<StreetWithImages>, loc: Pair<Double, Double>?, onOpen: (Long) -> Unit, onDelete: (StreetWithImages) -> Unit) {
    val ctx = LocalContext.current
    val primary = MaterialTheme.colorScheme.primary
    val first = members.first().street
    val fla = first.lat
    val fln = first.lng
    val nearest = if (loc != null && fla != null && fln != null) distanceMeters(loc.first, loc.second, fla, fln) else null

    OutlinedCard(Modifier.fillMaxWidth(), border = BorderStroke(2.dp, primary)) {
        Column {
            Row(Modifier.fillMaxWidth().background(primary.copy(alpha = 0.10f)).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Place, null, tint = primary)
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text("Khu vực gần nhau · ${members.size} địa điểm", style = MaterialTheme.typography.titleSmall, color = primary, fontWeight = FontWeight.Bold)
                    Text("Trong bán kính ${(CLUSTER_RADIUS_M / 1000).toInt()} km" + (nearest?.let { " · gần nhất cách bạn ${formatDistance(it)}" } ?: ""),
                        style = MaterialTheme.typography.labelSmall)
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
                    Icon(pt.icon, null, Modifier.size(20.dp), tint = primary)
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
