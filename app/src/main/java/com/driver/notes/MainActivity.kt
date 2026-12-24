package com.driver.notes

import android.Manifest
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.launch
import androidx.activity.enableEdgeToEdge
import android.annotation.SuppressLint
import android.os.Bundle
import android.widget.Toast
import androidx.compose.ui.platform.LocalContext
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import java.util.Locale
import java.text.SimpleDateFormat
import java.util.Date
import androidx.activity.ComponentActivity
import androidx.activity.compose.*
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            var mode by rememberSaveable { mutableStateOf(getSharedPreferences("settings", MODE_PRIVATE).getInt("theme", 0)) }
            AppTheme(mode) {
                var editId by rememberSaveable { mutableStateOf<Long?>(null) } // null = danh sách, 0 = thêm mới
                val cur = editId
                val onTheme = {
                    mode = (mode + 1) % 3
                    getSharedPreferences("settings", MODE_PRIVATE).edit().putInt("theme", mode).apply()
                    Toast.makeText(this@MainActivity, "Giao diện: " + listOf("Theo hệ thống", "Sáng", "Tối")[mode], Toast.LENGTH_SHORT).show()
                }
                var showTrash by rememberSaveable { mutableStateOf(false) }
                var tab by rememberSaveable { mutableStateOf(0) }
                var showStats by rememberSaveable { mutableStateOf(false) }
                var custEdit by rememberSaveable { mutableStateOf<Long?>(null) }
                val bar: @Composable () -> Unit = { MainBottomBar(tab) { tab = it } }
                var custSub by rememberSaveable { mutableStateOf(0) }
                var encEdit by rememberSaveable { mutableStateOf<Long?>(null) }
                val ce = custEdit
                val ee = encEdit
                if (showTrash) TrashScreen(vm) { showTrash = false }
                else if (showStats) StatsScreen(vm) { showStats = false }
                else if (ce != null) CustomerEditScreen(vm, ce) { custEdit = null }
                else if (ee != null) EncounterEditScreen(vm, ee) { encEdit = null }
                else if (cur != null) EditScreen(vm, cur) { editId = null }
                else if (tab == 2) IncomeScreen(vm, mode, onTheme, bar)
                else if (tab == 1) CustomerScreen(vm, mode, onTheme, bar, custSub, { custSub = it }, { custEdit = it }, { encEdit = it }, { showStats = true })
                else ListScreen(vm, mode, onTheme, { showTrash = true }, bar) { editId = it }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@SuppressLint("MissingPermission")
@Composable
fun ListScreen(vm: MainViewModel, themeMode: Int, onTheme: () -> Unit, onTrash: () -> Unit, bottomBar: @Composable () -> Unit, open: (Long) -> Unit) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val items = ui.items
    val q by vm.query.collectAsStateWithLifecycle()
    val sort by vm.sort.collectAsStateWithLifecycle()
    val tagSel by vm.tagFilter.collectAsStateWithLifecycle()
    val typeF by vm.typeFilter.collectAsStateWithLifecycle()
    val loc by vm.userLoc.collectAsStateWithLifecycle()
    val radius by vm.clusterRadius.collectAsStateWithLifecycle()
    val trashItems by vm.trash.collectAsStateWithLifecycle()
    val summary by vm.placeEncounterSummary.collectAsStateWithLifecycle()
    var menu by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    var viewer by remember { mutableStateOf<Pair<List<String>, Int>?>(null) }
    viewer?.let { ImageViewer(it.first, it.second) { viewer = null } }
    var player by remember { mutableStateOf<String?>(null) }
    player?.let { VideoPlayerDialog(it) { player = null } }
    var more by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    val listState = rememberLazyListState()
    // Phân trang kiểu "load more": ban đầu hiện PAGE_SIZE ghi chú, cuộn tới cuối thì tải thêm một trang.
    // Đổi tìm kiếm / bộ lọc / cách sắp xếp thì quay về trang đầu.
    val pageSize = if (ui.sortKey.first == Sort.CLUSTER) CLUSTER_PAGE_SIZE else PAGE_SIZE
    var visibleCount by remember(ui.sortKey, q, typeF, tagSel, radius) { mutableStateOf(pageSize) }
    // Quay spin khi đổi cách sắp xếp / bộ lọc: ẩn danh sách, chờ tính xong (và có vị trí GPS nếu cần),
    // rồi mới hiện lại danh sách từ kết quả đầu tiên.
    var spinning by remember { mutableStateOf(false) }
    var spinTick by remember { mutableStateOf(0) }
    var firstSpin by remember { mutableStateOf(true) }
    val locating by vm.locating.collectAsStateWithLifecycle()
    LaunchedEffect(sort, tagSel, typeF, spinTick, radius) {
        if (firstSpin) { firstSpin = false; return@LaunchedEffect }   // lần vào màn hình đầu tiên: không quay
        spinning = true
        delay(450)   // quay tối thiểu để người dùng kịp nhìn thấy
        withTimeoutOrNull(15_000) {
            snapshotFlow {
                val want = listOf(sort, tagSel, typeF, if (sort == Sort.NEAR || sort == Sort.CLUSTER) loc else null, if (sort == Sort.CLUSTER) radius else null)
                ui.filterKey == want && !locating
            }.first { it }
        }
        if (vm.locating.value) vm.locating.value = false   // phòng khi GPS không trả lời
        listState.requestScrollToItem(0)
        spinning = false
    }
    val snack = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var toDelete by remember { mutableStateOf<StreetWithImages?>(null) }
    toDelete?.let { d ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("Chuyển vào thùng rác?") },
            text = { Text("“${d.street.name}” sẽ được giữ trong thùng rác $TRASH_DAYS ngày, bạn có thể khôi phục.") },
            confirmButton = {
                TextButton({
                    toDelete = null
                    vm.moveToTrash(d)
                    scope.launch {
                        val r = snack.showSnackbar("Đã chuyển vào thùng rác", actionLabel = "Hoàn tác", duration = SnackbarDuration.Long)
                        if (r == SnackbarResult.ActionPerformed) vm.restore(d.street.id)
                    }
                }) { Text("Xóa") }
            },
            dismissButton = { TextButton({ toDelete = null }) { Text("Hủy") } }
        )
    }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        uri?.let { vm.exportData(it) { m -> Toast.makeText(ctx, m, Toast.LENGTH_LONG).show() } }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { vm.importData(it) { m -> Toast.makeText(ctx, m, Toast.LENGTH_LONG).show() } }
    }
    val fetchLoc = {
        LocationServices.getFusedLocationProviderClient(ctx).getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null)
            .addOnSuccessListener { l ->
                if (l != null) vm.userLoc.value = l.latitude to l.longitude
                else Toast.makeText(ctx, "Chưa lấy được vị trí, hãy bật GPS", Toast.LENGTH_SHORT).show()
                vm.locating.value = false
            }
            .addOnFailureListener { vm.locating.value = false; Toast.makeText(ctx, "Lỗi lấy vị trí", Toast.LENGTH_SHORT).show() }
        Unit
    }
    val locPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        if (!r.values.any { it }) vm.locating.value = false
        if (r.values.any { it }) fetchLoc()
        else if (vm.sort.value == Sort.CLUSTER) Toast.makeText(ctx, "Chưa có vị trí của bạn nên các khu vực được xếp theo tên", Toast.LENGTH_LONG).show()
        else { Toast.makeText(ctx, "Cần cấp quyền vị trí để sắp xếp theo khoảng cách", Toast.LENGTH_SHORT).show(); vm.sort.value = Sort.NEWEST }
    }
    Scaffold(
        snackbarHost = { SnackbarHost(snack) },
        bottomBar = bottomBar,
        topBar = { TopAppBar(title = { Text("Sổ tay tài xế") }, actions = {
            IconButton(onTheme) {
                Icon(when (themeMode) { 1 -> Icons.Default.LightMode; 2 -> Icons.Default.DarkMode; else -> Icons.Default.BrightnessAuto }, "Đổi giao diện")
            }
            Box {
                TextButton(onClick = { menu = true }) { Icon(Icons.Default.Sort, null); Spacer(Modifier.width(4.dp)); Text(sort.label) }
                DropdownMenu(menu, { menu = false }) {
                    Sort.values().forEach { s -> DropdownMenuItem(text = { Text(s.label) }, onClick = {
                        vm.sort.value = s; menu = false; spinTick++
                        if (s == Sort.NEAR || s == Sort.CLUSTER) {
                            vm.locating.value = true
                            locPerm.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                        }
                    }) }
                }
            }
            Box {
                IconButton({ more = true }) { Icon(Icons.Default.MoreVert, "Thêm") }
                DropdownMenu(more, { more = false }) {
                    DropdownMenuItem(text = { Text("Xuất dữ liệu (.zip)") }, leadingIcon = { Icon(Icons.Default.Upload, null) }, onClick = {
                        more = false
                        exportLauncher.launch("SoTayTaiXe-" + SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date()) + ".zip")
                    })
                    DropdownMenuItem(text = { Text("Nhập dữ liệu (.zip)") }, leadingIcon = { Icon(Icons.Default.Download, null) }, onClick = {
                        more = false
                        importLauncher.launch(arrayOf("*/*"))
                    })
                    DropdownMenuItem(text = { Text("Thùng rác (${trashItems.size})") }, leadingIcon = { Icon(Icons.Default.Delete, null) }, onClick = {
                        more = false; onTrash()
                    })
                }
            }
        }) },
        floatingActionButton = { FloatingActionButton({ open(0) }) { Icon(Icons.Default.Add, "Thêm") } }
    ) { pad ->
        Column(Modifier.padding(pad).padding(horizontal = 12.dp)) {
            OutlinedTextField(
                value = q,
                onValueChange = { vm.query.value = it },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp),
                singleLine = true,
                shape = RoundedCornerShape(28.dp),   // bo tròn dạng viên thuốc
                textStyle = MaterialTheme.typography.bodyLarge,
                placeholder = { Text("Tìm đường, địa điểm, hashtag…", maxLines = 1) },
                leadingIcon = { Icon(Icons.Default.Search, null, tint = MaterialTheme.colorScheme.primary) },
                trailingIcon = {
                    if (q.isNotEmpty()) IconButton({ vm.query.value = "" }) { Icon(Icons.Default.Close, "Xóa tìm kiếm") }
                },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    unfocusedBorderColor = androidx.compose.ui.graphics.Color.Transparent,   // không viền khi chưa chọn
                    focusedBorderColor = MaterialTheme.colorScheme.primary
                ),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() })   // bấm Tìm trên bàn phím: ẩn bàn phím
            )
            val filtering = q.isNotEmpty() || typeF != null || tagSel.isNotEmpty()
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Tổng cộng ${ui.total} ghi chú · đang hiển thị ${items.size}", style = MaterialTheme.typography.labelMedium)
                if (filtering) TextButton({ vm.query.value = ""; vm.typeFilter.value = null; vm.tagFilter.value = emptySet() }) { Text("Xóa bộ lọc") }
            }
            if (sort == Sort.CLUSTER) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                Text("Bán kính nhóm:", style = MaterialTheme.typography.labelMedium)
                CLUSTER_RADIUS_OPTIONS.forEach { m -> FilterChip(radius == m, { vm.setClusterRadius(m) }, { Text(radiusLabel(m)) }) }
            }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                item { FilterChip(typeF == null, { vm.typeFilter.value = null }, { Text("Tất cả (${ui.allInScope})") }) }
                items(PlaceType.values().toList()) { t ->
                    FilterChip(typeF == t.key, { vm.typeFilter.value = if (typeF == t.key) null else t.key }, { Text("${t.label} (${ui.typeCounts[t.key] ?: 0})") },
                        leadingIcon = { Icon(t.icon, null, Modifier.size(18.dp)) })
                }
            }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 8.dp)) {
                items(ui.tagCounts) { (t, n) ->
                    FilterChip(t in tagSel, { vm.tagFilter.value = if (t in tagSel) tagSel - t else tagSel + t }, { Text("#$t ($n)") })
                }
            }
            if (spinning) {
                Box(Modifier.fillMaxSize(), Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator()
                        Spacer(Modifier.height(12.dp))
                        Text(if (locating) "Đang lấy vị trí GPS…" else "Đang sắp xếp…", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            } else {
            if (items.isEmpty()) Box(Modifier.fillMaxSize(), Alignment.Center) { Text(if (filtering) "Không có kết quả phù hợp" else "Chưa có ghi chú nào") }
            // Kiểu "Nhóm theo khu vực": hiển thị theo thẻ, mỗi trang tính theo số con đường (không cắt đôi một thẻ)
            val cluster = ui.sortKey.first == Sort.CLUSTER
            val shownUnits = remember(ui.groups, visibleCount) {
                var c = 0
                ui.groups.takeWhile { g -> val keep = c < visibleCount; c += g.members.size; keep }
            }
            val shownCount = if (cluster) shownUnits.sumOf { it.members.size } else minOf(visibleCount, items.size)
            val placeCard: @Composable (StreetWithImages) -> Unit = { w ->
                    Card(Modifier.fillMaxWidth().clickable { open(w.street.id) }) {
                        Column(Modifier.padding(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    val pt = PlaceType.fromKey(w.street.type)
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(pt.icon, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                                        Spacer(Modifier.width(4.dp))
                                        Text(pt.label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                    }
                                    Text(w.street.name, style = MaterialTheme.typography.titleMedium)
                                    if (w.street.houseNumber.isNotBlank()) Text("Số nhà: ${w.street.houseNumber}", style = MaterialTheme.typography.bodySmall)
                                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
                                        Icon(Icons.Default.Schedule, null, Modifier.size(12.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Spacer(Modifier.width(4.dp))
                                        Text("Thêm " + fmtCreated(w.street.createdAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    if (sort == Sort.NEAR || sort == Sort.CLUSTER) {
                                        val sla = w.street.lat; val sln = w.street.lng
                                        if (sla != null && sln != null && loc != null)
                                            Text("Cách bạn " + formatDistance(distanceMeters(loc!!.first, loc!!.second, sla, sln)),
                                                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                                        else if (sla == null || sln == null)
                                            Text("Chưa có tọa độ GPS", style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                                val la = w.street.lat; val ln = w.street.lng
                                if (la != null && ln != null) IconButton({ openMaps(ctx, la, ln, w.street.name) }) { Icon(Icons.Default.Map, "Mở Google Maps") }
                                IconButton({ toDelete = w }) { Icon(Icons.Default.Delete, "Xóa") }
                            }
                            if (w.street.note.isNotBlank()) Text(w.street.note, maxLines = 2, style = MaterialTheme.typography.bodyMedium)
                            val seen = summary[w.street.id]
                            if (!seen.isNullOrEmpty()) {
                                val worst = AlertLevel.fromInt(seen.maxOf { it.first.level })
                                Text("Hay gặp: " + seen.take(2).joinToString(", ") { "${it.first.name} (${it.second})" } +
                                    (if (seen.size > 2) " +${seen.size - 2}" else ""),
                                    style = MaterialTheme.typography.labelMedium, color = worst.color, modifier = Modifier.padding(top = 4.dp))
                            }
                            if (w.images.isNotEmpty() || w.videos.isNotEmpty()) LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 8.dp)) {
                                itemsIndexed(w.images) { i, im ->
                                    AsyncImage(im.path, null, Modifier.size(72.dp).clip(RoundedCornerShape(8.dp)).clickable { viewer = w.images.map { it.path } to i }, contentScale = ContentScale.Crop)
                                }
                                items(w.videos) { v -> VideoThumb(v.path, 72.dp) { player = v.path } }
                            }
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                w.street.tagList().forEach {
                                    AssistChip(
                                        onClick = {},
                                        label = { Text("#$it") },
                                        colors = AssistChipDefaults.assistChipColors(
                                            containerColor = androidx.compose.ui.graphics.Color(0xFFC62828),   // nền đỏ cho hashtag
                                            labelColor = androidx.compose.ui.graphics.Color.White
                                        ),
                                        border = null
                                    )
                                }
                            }
                        }
                    }
            }
            LazyColumn(state = listState, verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 80.dp)) {
                if (cluster) {
                    items(shownUnits, key = { it.members.first().street.id }) { g ->
                        if (g.members.size >= 2 || g.noGps) ClusterCard(g, loc, { open(it) }, { toDelete = it })
                        else placeCard(g.members.first())
                    }
                } else {
                    items(items.take(visibleCount), key = { it.street.id }) { w -> placeCard(w) }
                }
                if (shownCount < items.size) item(key = "load-more") {
                    // Mục này chỉ được dựng khi người dùng cuộn gần tới cuối danh sách -> tải thêm một trang
                    LaunchedEffect(visibleCount) { delay(250); visibleCount += pageSize }
                    Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), Alignment.Center) {
                        CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                    }
                } else if (items.size > pageSize) item(key = "end-of-list") {
                    Text("Đã hiển thị hết ${items.size} ghi chú", style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@SuppressLint("MissingPermission")
@Composable
fun EditScreen(vm: MainViewModel, id: Long, close: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var house by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var custom by remember { mutableStateOf("") }
    var coord by remember { mutableStateOf("") }
    var type by remember { mutableStateOf(PlaceType.ROAD.key) }
    val summary by vm.placeEncounterSummary.collectAsStateWithLifecycle()
    var locating by remember { mutableStateOf(false) }
    var viewer by remember { mutableStateOf<Pair<List<String>, Int>?>(null) }
    val ctx = LocalContext.current
    val tags = remember { mutableStateListOf<String>() }
    val images = remember { mutableStateListOf<String>() }
    val videos = remember { mutableStateListOf<String>() }
    var player by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    var initial by remember { mutableStateOf<String?>(null) }   // trạng thái ban đầu của form, để biết có thay đổi hay chưa
    var askDiscard by remember { mutableStateOf(false) }
    var confirmGps by remember { mutableStateOf(false) }   // hỏi xác nhận trước khi ghi đè tọa độ GPS đã có
    val snapshot = { listOf(type, name, house, note, tags.toList(), coord, images.toList(), videos.toList()).toString() }
    LaunchedEffect(id) {
        if (id == 0L) initial = snapshot()
        if (id > 0) vm.load(id)?.let { w ->
            name = w.street.name; type = w.street.type; house = w.street.houseNumber; note = w.street.note
            val la = w.street.lat; val ln = w.street.lng
            if (la != null && ln != null) coord = String.format(Locale.US, "%.6f, %.6f", la, ln)
            tags.addAll(w.street.tagList()); images.addAll(w.images.map { it.path }); videos.addAll(w.videos.map { it.path })
        }
        initial = snapshot()
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { uris ->
        images.addAll(uris.map { it.toString() })
    }
    val videoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(MAX_VIDEOS)) { uris ->
        val room = MAX_VIDEOS - videos.size
        val ok = uris.filter { u -> val sz = videoSize(ctx, u); sz == null || sz <= MAX_VIDEO_BYTES }
        val msgs = mutableListOf<String>()
        if (ok.size < uris.size) msgs += "${uris.size - ok.size} video vượt quá $MAX_VIDEO_MB MB nên bị bỏ qua"
        if (ok.size > room) msgs += "Mỗi địa điểm tối đa $MAX_VIDEOS video, chỉ thêm $room video đầu"
        if (msgs.isNotEmpty()) Toast.makeText(ctx, msgs.joinToString(". "), Toast.LENGTH_LONG).show()
        videos.addAll(ok.take(room).map { it.toString() })
    }
    val locate = {
        locating = true
        LocationServices.getFusedLocationProviderClient(ctx)
            .getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null)
            .addOnSuccessListener { l ->
                locating = false
                if (l != null) coord = String.format(Locale.US, "%.6f, %.6f", l.latitude, l.longitude)
                else Toast.makeText(ctx, "Chưa lấy được vị trí, hãy bật GPS", Toast.LENGTH_SHORT).show()
            }
            .addOnFailureListener { locating = false; Toast.makeText(ctx, "Lỗi lấy vị trí", Toast.LENGTH_SHORT).show() }
    }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        if (r.values.any { it }) locate() else Toast.makeText(ctx, "Cần cấp quyền vị trí", Toast.LENGTH_SHORT).show()
    }
    val parsed = parseCoords(coord)
    val save: (Boolean) -> Unit = { auto ->
        saving = true
        vm.save(id, type, name, house, note, tags, parsed?.first, parsed?.second, images, videos) {
            if (auto) Toast.makeText(ctx, "Đã tự động lưu", Toast.LENGTH_SHORT).show()
            close()
        }
    }
    // Quay lại: không đổi gì -> thoát; có đổi và hợp lệ -> tự động lưu; chưa hợp lệ -> hỏi.
    val goBack: () -> Unit = {
        val init = initial
        when {
            saving -> {}
            init == null || snapshot() == init -> close()
            name.isNotBlank() && (coord.isBlank() || parsed != null) -> save(true)
            else -> askDiscard = true
        }
    }
    viewer?.let { ImageViewer(it.first, it.second) { viewer = null } }
    player?.let { VideoPlayerDialog(it) { player = null } }
    BackHandler(onBack = goBack)
    if (confirmGps) AlertDialog(
        onDismissRequest = { confirmGps = false },
        title = { Text("Cập nhật tọa độ GPS?") },
        text = { Text("Địa điểm này đã có tọa độ:\n$coord\n\nBạn có muốn thay bằng vị trí hiện tại của bạn không? Tọa độ cũ sẽ bị ghi đè.") },
        confirmButton = {
            TextButton({
                confirmGps = false
                permLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
            }) { Text("Có, cập nhật") }
        },
        dismissButton = { TextButton({ confirmGps = false }) { Text("Không") } }
    )
    if (askDiscard) AlertDialog(
        onDismissRequest = { askDiscard = false },
        title = { Text("Chưa thể tự động lưu") },
        text = { Text(if (name.isBlank()) "Bạn chưa nhập tên nên ghi chú chưa được lưu. Thoát và bỏ các thay đổi?"
                      else "Tọa độ GPS chưa hợp lệ nên ghi chú chưa được lưu. Thoát và bỏ các thay đổi?") },
        confirmButton = { TextButton({ askDiscard = false; close() }) { Text("Thoát không lưu") } },
        dismissButton = { TextButton({ askDiscard = false }) { Text("Ở lại sửa") } }
    )
    Scaffold(topBar = { TopAppBar(
        title = { Text(if (id > 0) "Sửa ghi chú" else "Thêm địa điểm") },
        navigationIcon = { IconButton(goBack) { Icon(Icons.Default.ArrowBack, null) } },
        actions = { IconButton({ if (!saving && name.isNotBlank() && (coord.isBlank() || parsed != null)) save(false) }) { Icon(Icons.Default.Check, "Lưu") } }
    ) }) { pad ->
        Column(Modifier.padding(pad).padding(12.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (saving) LinearProgressIndicator(Modifier.fillMaxWidth())
            Text("Loại", style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PlaceType.values().forEach { t ->
                    FilterChip(type == t.key, { type = t.key }, { Text(t.label) }, leadingIcon = { Icon(t.icon, null, Modifier.size(18.dp)) })
                }
            }
            OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text(if (type == "road") "Tên đường *" else "Tên địa điểm *") }, singleLine = true)
            OutlinedTextField(house, { house = it }, Modifier.fillMaxWidth(), label = { Text(if (type == "road") "Số nhà" else "Số nhà / địa chỉ") }, singleLine = true)
            OutlinedTextField(note, { note = it }, Modifier.fillMaxWidth().heightIn(min = 120.dp), label = { Text("Ghi chú") })

            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(coord, { coord = it }, Modifier.weight(1f), label = { Text("Tọa độ GPS (vĩ độ, kinh độ)") },
                    singleLine = true, isError = coord.isNotBlank() && parsed == null)
                if (locating) CircularProgressIndicator(Modifier.padding(12.dp).size(24.dp))
                else IconButton({
                    if (coord.isNotBlank()) confirmGps = true   // đã có tọa độ: hỏi trước, tránh bấm nhầm làm mất GPS cũ
                    else permLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                }) {
                    Icon(Icons.Default.MyLocation, "Lấy vị trí hiện tại")
                }
            }
            if (parsed != null) OutlinedButton({ openMaps(ctx, parsed.first, parsed.second, name.ifBlank { "Vị trí" }) }) {
                Icon(Icons.Default.Map, null); Spacer(Modifier.width(8.dp)); Text("Mở Google Maps")
            }

            val seen = summary[id]
            if (id > 0 && !seen.isNullOrEmpty()) {
                Text("Khách đã gặp ở đây", style = MaterialTheme.typography.titleSmall)
                seen.forEach { (t, n) ->
                    val lv = AlertLevel.fromInt(t.level)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(lv.icon, null, Modifier.size(18.dp), tint = lv.color)
                        Spacer(Modifier.width(8.dp))
                        Text("${t.name}: $n lần", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            Text("Hashtag", style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                (PRESET_TAGS + tags.filter { it !in PRESET_TAGS }).forEach { t ->
                    FilterChip(t in tags, { if (t in tags) tags.remove(t) else tags.add(t) }, { Text("#$t") })
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(custom, { custom = it.replace(",", "") }, Modifier.weight(1f), label = { Text("Hashtag tùy chọn") }, singleLine = true)
                IconButton({ custom.trim().removePrefix("#").takeIf { it.isNotBlank() && it !in tags }?.let(tags::add); custom = "" }) { Icon(Icons.Default.Add, "Thêm tag") }
            }

            Text("Hình ảnh (${images.size})", style = MaterialTheme.typography.titleSmall)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    OutlinedButton({ picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, Modifier.size(96.dp)) {
                        Icon(Icons.Default.AddPhotoAlternate, "Thêm ảnh")
                    }
                }
                itemsIndexed(images.toList()) { i, p ->
                    Box {
                        AsyncImage(p, null, Modifier.size(96.dp).clip(RoundedCornerShape(8.dp)).clickable { viewer = images.toList() to i }, contentScale = ContentScale.Crop)
                        IconButton({ images.remove(p) }, Modifier.align(Alignment.TopEnd).size(28.dp)) { Icon(Icons.Default.Cancel, "Bỏ ảnh") }
                    }
                }
            }

            Text("Video (${videos.size}/$MAX_VIDEOS) · tối đa $MAX_VIDEO_MB MB mỗi video", style = MaterialTheme.typography.titleSmall)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    OutlinedButton({
                        if (videos.size >= MAX_VIDEOS) Toast.makeText(ctx, "Tối đa $MAX_VIDEOS video", Toast.LENGTH_SHORT).show()
                        else videoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
                    }, Modifier.size(96.dp)) { Icon(Icons.Default.Videocam, "Thêm video") }
                }
                items(videos.toList()) { p ->
                    Box {
                        VideoThumb(p, 96.dp) { player = p }
                        IconButton({ videos.remove(p) }, Modifier.align(Alignment.TopEnd).size(28.dp)) { Icon(Icons.Default.Cancel, "Bỏ video", tint = androidx.compose.ui.graphics.Color.White) }
                    }
                }
            }
        }
    }
}

/** "Hôm nay 14:05", "Hôm qua 09:30", hoặc "12/12/2026 14:05". */
private fun fmtCreated(t: Long): String {
    val time = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(t))
    return when (dayOf(System.currentTimeMillis()) - dayOf(t)) {
        0L -> "Hôm nay $time"
        1L -> "Hôm qua $time"
        else -> SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(Date(t)) + " $time"
    }
}
