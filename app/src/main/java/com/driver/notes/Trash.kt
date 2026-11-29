package com.driver.notes

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrashScreen(vm: MainViewModel, close: () -> Unit) {
    val items by vm.trash.collectAsStateWithLifecycle()
    var confirmOne by remember { mutableStateOf<StreetWithImages?>(null) }
    var confirmAll by remember { mutableStateOf(false) }
    BackHandler(onBack = close)

    confirmOne?.let { w ->
        AlertDialog(
            onDismissRequest = { confirmOne = null },
            title = { Text("Xóa vĩnh viễn?") },
            text = { Text("“${w.street.name}” và các ảnh sẽ bị xóa hẳn, không thể khôi phục.") },
            confirmButton = { TextButton({ vm.deleteForever(w); confirmOne = null }) { Text("Xóa vĩnh viễn") } },
            dismissButton = { TextButton({ confirmOne = null }) { Text("Hủy") } }
        )
    }
    if (confirmAll) AlertDialog(
        onDismissRequest = { confirmAll = false },
        title = { Text("Xóa hết thùng rác?") },
        text = { Text("Toàn bộ ${items.size} ghi chú trong thùng rác sẽ bị xóa hẳn, không thể khôi phục.") },
        confirmButton = { TextButton({ vm.emptyTrash(); confirmAll = false }) { Text("Xóa hết") } },
        dismissButton = { TextButton({ confirmAll = false }) { Text("Hủy") } }
    )

    Scaffold(topBar = {
        TopAppBar(
            title = { Text("Thùng rác") },
            navigationIcon = { IconButton(close) { Icon(Icons.Default.ArrowBack, "Quay lại") } },
            actions = { if (items.isNotEmpty()) TextButton({ confirmAll = true }) { Text("Xóa hết") } }
        )
    }) { pad ->
        Column(Modifier.padding(pad).padding(horizontal = 12.dp)) {
            Text("Ghi chú trong thùng rác tự xóa vĩnh viễn sau $TRASH_DAYS ngày.",
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 8.dp))
            if (items.isEmpty()) Box(Modifier.fillMaxSize(), Alignment.Center) { Text("Thùng rác trống") }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(items, key = { it.street.id }) { w ->
                    val pt = PlaceType.fromKey(w.street.type)
                    val left = ((w.street.deletedAt ?: 0L) + TRASH_DAYS * DAY_MS - System.currentTimeMillis() + DAY_MS - 1)
                        .div(DAY_MS).coerceAtLeast(0L)
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp)) {
                            Text(pt.label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            Text(w.street.name, style = MaterialTheme.typography.titleMedium)
                            Text("Còn $left ngày trước khi xóa hẳn · ${w.images.size} ảnh", style = MaterialTheme.typography.labelSmall)
                            Row {
                                TextButton({ vm.restore(w.street.id) }) {
                                    Icon(Icons.Default.Restore, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("Khôi phục")
                                }
                                TextButton({ confirmOne = w }) { Text("Xóa vĩnh viễn") }
                            }
                        }
                    }
                }
            }
        }
    }
}
