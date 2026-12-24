package com.driver.notes

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import org.json.JSONArray
import org.json.JSONObject
import java.text.Normalizer
import java.util.UUID

/** Một "thẻ" trong kiểu sắp xếp gom nhóm: ≥ 2 địa điểm gần nhau thì vẽ chung một thẻ có viền; noGps = chưa có tọa độ. */
data class PlaceGroup(
    val members: List<StreetWithImages>,
    val noGps: Boolean = false,        // true: nhóm "Chưa có GPS"
    val part: Int = 1, val parts: Int = 1,   // nhóm "Chưa có GPS" quá dài được chia nhiều phần, mỗi phần tối đa CLUSTER_PAGE_SIZE địa điểm
    val total: Int = members.size,
    val radiusM: Int = 0               // bán kính đã dùng để gom nhóm (mét)
)

/**
 * Gom các địa điểm có tọa độ nằm trong bán kính radiusM (mét) quanh một điểm "hạt giống" (mốc).
 * Hạt giống là điểm gần người dùng nhất (hoặc đứng đầu theo tên nếu chưa có GPS) nên các nhóm gần bạn nằm trên.
 * Địa điểm chưa có tọa độ được gom chung thành nhóm "Chưa có GPS" ở cuối.
 */
fun buildGroups(list: List<StreetWithImages>, loc: Pair<Double, Double>?, radiusM: Int): List<PlaceGroup> {
    val withGps = list.filter { it.street.lat != null && it.street.lng != null }
    val noGps = list.filter { it.street.lat == null || it.street.lng == null }.sortedBy { it.street.name.fold() }
    val order = if (loc != null)
        withGps.sortedBy { distanceMeters(loc.first, loc.second, it.street.lat!!, it.street.lng!!) }
    else withGps.sortedBy { it.street.name.fold() }
    val dLat = radiusM / 111_000.0   // lệch vĩ độ tối đa tương ứng bán kính, dùng để loại nhanh điểm quá xa
    val taken = HashSet<Long>()
    val out = mutableListOf<PlaceGroup>()
    for (seed in order) {
        if (!taken.add(seed.street.id)) continue
        val sLat = seed.street.lat!!
        val sLng = seed.street.lng!!
        val members = mutableListOf(seed)
        for (o in order) {
            if (o.street.id in taken) continue
            val la = o.street.lat!!
            if (kotlin.math.abs(la - sLat) > dLat) continue
            if (distanceMeters(sLat, sLng, la, o.street.lng!!) <= radiusM) { taken += o.street.id; members += o }
        }
        out += PlaceGroup(members, radiusM = radiusM)
    }
    // Các địa điểm chưa có GPS gom chung vào nhóm "Chưa có GPS" (xếp cuối)
    val chunks = noGps.chunked(CLUSTER_PAGE_SIZE)
    chunks.forEachIndexed { i, c -> out += PlaceGroup(c, noGps = true, part = i + 1, parts = chunks.size, total = noGps.size) }
    return out
}

/** Dữ liệu cho màn danh sách: kết quả đã lọc/sắp xếp kèm các số đếm. */
data class ListUi(
    val items: List<StreetWithImages> = emptyList(),
    val total: Int = 0,                                   // tổng số ghi chú (không tính thùng rác)
    val allInScope: Int = 0,                              // số ghi chú khớp tìm kiếm + hashtag (trước khi lọc loại)
    val typeCounts: Map<String, Int> = emptyMap(),        // đếm theo loại
    val tagCounts: List<Pair<String, Int>> = emptyList(), // đếm theo hashtag, nhiều nhất lên đầu
    val groups: List<PlaceGroup> = emptyList(),           // chỉ dùng khi sắp xếp "Nhóm theo khu vực"
    val sortKey: Pair<Sort, Pair<Double, Double>?> = Sort.NEWEST to null,   // kiểu sắp xếp (và vị trí GPS nếu "Gần tôi nhất") mà danh sách items đang áp dụng
    val filterKey: List<Any?> = emptyList()   // (sắp xếp, hashtag, loại, vị trí) mà danh sách đang áp dụng, để biết khi nào đã tính xong
)

const val MAX_VIDEOS = 5
const val DEFAULT_CLUSTER_RADIUS_M = 1000          // bán kính mặc định khi nhóm theo khu vực: 1 km
val CLUSTER_RADIUS_OPTIONS = listOf(500, 1000, 2000)   // các mức người dùng được chọn (mét)

/** 500 -> "500 m", 1000 -> "1 km", 2000 -> "2 km" */
fun radiusLabel(m: Int): String = if (m % 1000 == 0) "${m / 1000} km" else "$m m"
const val CLUSTER_PAGE_SIZE = 100     // kiểu "Nhóm theo khu vực": mỗi trang 100 con đường, trên 100 mới load more
const val PAGE_SIZE = 10   // số ghi chú hiển thị mỗi trang ở màn hình địa điểm (load more)
const val MAX_VIDEO_MB = 100L
const val MAX_VIDEO_BYTES = MAX_VIDEO_MB * 1024 * 1024
const val TRASH_DAYS = 30L
const val DAY_MS = 24L * 60 * 60 * 1000

enum class Sort(val label: String) { NEWEST("Mới nhất"), NAME("Tên A→Z"), TYPE("Loại"), MEDIA("Có ảnh/video"), NEAR("Gần tôi nhất"), CLUSTER("Nhóm theo khu vực") }

val PRESET_TAGS = listOf("Đang sửa chữa", "Hỏng đèn giao thông", "Tắc đường", "Ngập nước",
    "Cấm đường", "Đường một chiều", "Đường hẹp", "Cấm rẽ trái", "Cấm rẽ phải",
    "Đường 1km", "Đường 5km", "Đường 10km", "Đường 20km", "Dễ đón khách", "Camera phạt nguội",
    "Có chỗ đỗ xe", "Cấm dừng đỗ", "Cổng sau")

/** Bỏ dấu tiếng Việt để tìm kiếm không cần gõ dấu. */
fun String.fold(): String = Normalizer.normalize(lowercase(), Normalizer.Form.NFD)
    .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "").replace('đ', 'd')

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val dao = AppDb.get(app).dao()
    private val settings = app.getSharedPreferences("settings", Context.MODE_PRIVATE)

    // ----- Thu nhập -----
    /** Kỳ vọng mặc định mỗi ngày (đ). */
    val dailyTarget = MutableStateFlow(settings.getLong("daily_target", 500_000L))
    fun setDailyTarget(v: Long) { settings.edit().putLong("daily_target", v).apply(); dailyTarget.value = v }

    /** Bán kính nhóm theo khu vực (mét), được ghi nhớ giữa các lần mở app. */
    val clusterRadius = MutableStateFlow(settings.getInt("cluster_radius_m", DEFAULT_CLUSTER_RADIUS_M))
    fun setClusterRadius(m: Int) { settings.edit().putInt("cluster_radius_m", m).apply(); clusterRadius.value = m }

    val incomeDays: StateFlow<List<IncomeDay>> =
        dao.incomeDays().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val incomeEntries: StateFlow<List<IncomeEntry>> =
        dao.incomeEntries().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** Đặt tổng thu nhập của một ngày; phần chênh lệch được ghi thành một lần (kèm giờ nếu là hôm nay) để vẽ đồ thị. Trả về id lần ghi vừa tạo. */
    private suspend fun applyIncome(day: Long, newActual: Long, target: Long?): Long? {
        val cur = dao.incomeDay(day)
        val old = cur?.actual ?: 0L
        val delta = newActual - old
        var entryId: Long? = null
        if (delta != 0L) {
            // số tiền có từ trước khi có tính năng đồ thị: giữ lại làm mức xuất phát, không rõ giờ
            if (old > 0 && dao.entryCount(day) == 0) dao.insertEntry(IncomeEntry(epochDay = day, occurredAt = null, amount = old))
            val now = System.currentTimeMillis()
            entryId = dao.insertEntry(IncomeEntry(epochDay = day, occurredAt = if (day == dayOf(now)) now else null, amount = delta))
        }
        dao.upsertIncome(IncomeDay(day, newActual, target ?: cur?.target ?: dailyTarget.value))
        return entryId
    }

    fun saveIncome(day: Long, actual: Long, target: Long) = viewModelScope.launch { applyIncome(day, actual, target) }

    /** Cộng nhanh vào hôm nay và ghi lại giờ; trả về id lần ghi để hoàn tác. */
    fun addIncome(amount: Long, onDone: (Long) -> Unit) = viewModelScope.launch {
        val day = dayOf(System.currentTimeMillis())
        applyIncome(day, (dao.incomeDay(day)?.actual ?: 0L) + amount, null)?.let(onDone)
    }

    fun removeEntry(e: IncomeEntry) = viewModelScope.launch { adjustEntry(e, -e.amount, delete = true) }
    fun restoreEntry(e: IncomeEntry) = viewModelScope.launch { adjustEntry(e, e.amount, delete = false) }
    fun removeEntryById(id: Long) = viewModelScope.launch { dao.incomeEntry(id)?.let { adjustEntry(it, -it.amount, delete = true) } }
    private suspend fun adjustEntry(e: IncomeEntry, change: Long, delete: Boolean) {
        if (delete) dao.deleteEntry(e) else dao.insertEntry(e)
        val cur = dao.incomeDay(e.epochDay)
        dao.upsertIncome(IncomeDay(e.epochDay, (cur?.actual ?: 0L) + change, cur?.target ?: dailyTarget.value))
    }

    fun deleteIncome(day: Long) = viewModelScope.launch { dao.deleteIncome(day); dao.deleteEntriesOf(day) }
    val query = MutableStateFlow("")
    val sort = MutableStateFlow(Sort.NEWEST)
    val tagFilter = MutableStateFlow<Set<String>>(emptySet())
    val typeFilter = MutableStateFlow<String?>(null)

    /** Vị trí GPS hiện tại của người dùng (vĩ độ, kinh độ), dùng cho sắp xếp "Gần tôi nhất". */
    val userLoc = MutableStateFlow<Pair<Double, Double>?>(null)
    /** true trong lúc đang xin quyền / lấy vị trí GPS (màn danh sách dùng để quay spin cho tới khi có vị trí). */
    val locating = MutableStateFlow(false)

    private data class Filters(val q: String, val sort: Sort, val tags: Set<String>, val type: String?, val loc: Pair<Double, Double>?)

    val ui: StateFlow<ListUi> =
        combine(dao.all(), combine(query, sort, tagFilter, typeFilter, userLoc) { q, s, t, ty, l -> Filters(q, s, t, ty, l) }, clusterRadius) { all, f, radius ->
            val k = f.q.fold().trim()
            val cmp: Comparator<StreetWithImages> = when (f.sort) {
                Sort.NEWEST -> compareByDescending { it.street.updatedAt }
                Sort.NAME -> compareBy { it.street.name.fold() }
                Sort.TYPE -> compareBy<StreetWithImages>({ PlaceType.fromKey(it.street.type).ordinal }, { it.street.name.fold() })
                // Có ảnh hoặc video lên trước, chưa có thì xếp sau; trong mỗi nhóm thì ghi chú mới nhất trước
                Sort.MEDIA -> compareByDescending<StreetWithImages> { it.images.isNotEmpty() || it.videos.isNotEmpty() }
                    .thenByDescending { it.street.updatedAt }
                Sort.CLUSTER -> compareBy { it.street.name.fold() }   // thứ tự thật được tính ở buildGroups
                Sort.NEAR -> {
                    val l = f.loc
                    if (l == null) compareBy { it.street.name.fold() }
                    else compareBy<StreetWithImages> { w ->
                        val la = w.street.lat; val ln = w.street.lng
                        if (la == null || ln == null) Double.MAX_VALUE else distanceMeters(l.first, l.second, la, ln)
                    }.thenBy { it.street.name.fold() }
                }
            }
            val live = all.filter { it.street.deletedAt == null }
            val base = live.filter { w ->
                val st = w.street
                k.isEmpty() || listOf(st.name, st.houseNumber, st.note, st.tags, PlaceType.fromKey(st.type).label).any { it.fold().contains(k) }
            }
            val byTags = base.filter { w -> f.tags.all { t -> t in w.street.tagList() } }          // chọn nhiều hashtag = phải có đủ
            val byType = base.filter { f.type == null || it.street.type == f.type }
            val counts = byType.flatMap { it.street.tagList().distinct() }.groupingBy { it }.eachCount()
            val tagCounts = (counts.toList() + f.tags.filter { it !in counts }.map { it to 0 })
                .sortedWith(compareByDescending<Pair<String, Int>> { it.second }.thenBy { it.first })
            val sorted0 = byTags.filter { f.type == null || it.street.type == f.type }.sortedWith(cmp)
            val groups = if (f.sort == Sort.CLUSTER) buildGroups(sorted0, f.loc, radius) else emptyList()
            ListUi(
                items = if (f.sort == Sort.CLUSTER) groups.flatMap { it.members } else sorted0,
                groups = groups,
                total = live.size,
                allInScope = byTags.size,
                typeCounts = byTags.groupingBy { it.street.type }.eachCount(),
                tagCounts = tagCounts,
                sortKey = f.sort to (if (f.sort == Sort.NEAR || f.sort == Sort.CLUSTER) f.loc else null),
                filterKey = listOf(f.sort, f.tags, f.type, if (f.sort == Sort.NEAR || f.sort == Sort.CLUSTER) f.loc else null, if (f.sort == Sort.CLUSTER) radius else null)
            )
        }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ListUi())

    suspend fun load(id: Long) = dao.get(id)

    /** images: đường dẫn file cũ hoặc content:// uri mới; ảnh mới được copy vào bộ nhớ app. */
    fun save(id: Long, type: String, name: String, house: String, note: String, tags: List<String>, lat: Double?, lng: Double?, images: List<String>, videos: List<String>, done: () -> Unit) =
        viewModelScope.launch {
            val paths = withContext(Dispatchers.IO) { images.map { if (it.startsWith("content://")) copyIn(Uri.parse(it)) else it } }
            val vpaths = withContext(Dispatchers.IO) { videos.take(MAX_VIDEOS).mapNotNull { runCatching { if (it.startsWith("content://")) copyVideoIn(Uri.parse(it)) else it }.getOrNull() } }
            val created = (if (id > 0) dao.get(id)?.street?.createdAt else null) ?: System.currentTimeMillis()   // giữ nguyên thời điểm thêm khi sửa
            val s = Street(if (id > 0) id else 0, name.trim(), house.trim(), note.trim(), tags.joinToString(","), lat = lat, lng = lng, type = type, createdAt = created)
            if (id > 0) {   // xóa file ảnh/video đã bị gỡ khỏi ghi chú
                val old = dao.get(id)
                withContext(Dispatchers.IO) {
                    ((old?.images?.map { it.path }.orEmpty() - paths.toSet()) + (old?.videos?.map { it.path }.orEmpty() - vpaths.toSet()))
                        .forEach { File(it).delete() }
                }
            }
            val sid = if (id > 0) { dao.update(s); dao.clearImages(id); dao.clearVideos(id); id } else dao.insert(s)
            dao.addImages(paths.map { StreetImage(streetId = sid, path = it) })
            dao.addVideos(vpaths.map { StreetVideo(streetId = sid, path = it) })
            done()
        }

    /** Thùng rác: các ghi chú đã xóa mềm, mới xóa nhất lên đầu. */
    val trash: StateFlow<List<StreetWithImages>> =
        dao.all().map { l -> l.filter { it.street.deletedAt != null }.sortedByDescending { it.street.deletedAt } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init { purgeExpired(); seedCustomerTypes() }

    val customerTypes: StateFlow<List<CustomerType>> =
        dao.customerTypes().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    suspend fun loadCustomerType(id: Long) = dao.customerType(id)

    fun saveCustomerType(id: Long, name: String, level: Int, signs: String, advice: String, done: () -> Unit) = viewModelScope.launch {
        val c = CustomerType(if (id > 0) id else 0, name.trim(), level, signs.trim(), advice.trim())
        if (id > 0) dao.updateCustomerType(c) else dao.insertCustomerType(c)
        done()
    }

    fun deleteCustomerType(c: CustomerType) = viewModelScope.launch { dao.deleteCustomerType(c) }

    // ----- Nhật ký gặp khách -----
    val encounters: StateFlow<List<Encounter>> =
        dao.encounters().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** Danh sách địa điểm (không tính thùng rác) để chọn khi ghi nhật ký. */
    val places: StateFlow<List<Street>> =
        dao.all().map { l -> l.map { it.street }.filter { it.deletedAt == null }.sortedBy { it.name.fold() } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** Mỗi địa điểm: các loại khách đã gặp và số lần (nhiều nhất lên đầu). */
    val placeEncounterSummary: StateFlow<Map<Long, List<Pair<CustomerType, Int>>>> =
        combine(dao.encounters(), dao.customerTypes()) { logs, types ->
            val tm = types.associateBy { it.id }
            logs.filter { it.streetId != null }.groupBy { it.streetId!! }.mapValues { (_, l) ->
                l.groupingBy { it.customerTypeId }.eachCount().entries
                    .mapNotNull { (tid, n) -> tm[tid]?.let { t -> t to n } }
                    .sortedWith(compareByDescending<Pair<CustomerType, Int>> { it.second }.thenByDescending { it.first.level })
            }
        }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    suspend fun loadEncounter(id: Long) = dao.encounter(id)

    /** Ghi nhanh: lưu ngay một lần gặp với thời gian hiện tại, trả về id để có thể hoàn tác. */
    fun quickLog(typeId: Long, onDone: (Long) -> Unit) = viewModelScope.launch {
        onDone(dao.insertEncounter(Encounter(customerTypeId = typeId)))
    }
    fun saveEncounter(e: Encounter, done: () -> Unit) = viewModelScope.launch {
        if (e.id > 0) dao.updateEncounter(e) else dao.insertEncounter(e)
        done()
    }
    fun deleteEncounter(e: Encounter) = viewModelScope.launch { dao.deleteEncounter(e) }
    fun restoreEncounter(e: Encounter) = viewModelScope.launch { dao.insertEncounter(e) }
    fun deleteEncounterById(id: Long) = viewModelScope.launch { dao.deleteEncounterById(id) }

    /** Gợi ý sẵn các loại khách ở lần đầu mở app (chỉ một lần, xóa hết rồi cũng không tự thêm lại). */
    private fun seedCustomerTypes() = viewModelScope.launch(Dispatchers.IO) {
        val prefs = getApplication<Application>().getSharedPreferences("settings", Context.MODE_PRIVATE)
        if (!prefs.getBoolean("customer_types_seeded", false)) {
            if (dao.customerTypeCount() == 0) DEFAULT_CUSTOMER_TYPES.forEach { dao.insertCustomerType(it) }
            prefs.edit().putBoolean("customer_types_seeded", true).apply()
        }
    }

    fun moveToTrash(w: StreetWithImages) = viewModelScope.launch { dao.setDeleted(w.street.id, System.currentTimeMillis()) }
    fun restore(id: Long) = viewModelScope.launch { dao.setDeleted(id, null) }
    fun deleteForever(w: StreetWithImages) = viewModelScope.launch { removeForever(w) }
    fun emptyTrash() = viewModelScope.launch { dao.expired(Long.MAX_VALUE).forEach { removeForever(it) } }
    /** Tự xóa hẳn các ghi chú nằm trong thùng rác quá $TRASH_DAYS ngày. */
    private fun purgeExpired() = viewModelScope.launch {
        dao.expired(System.currentTimeMillis() - TRASH_DAYS * DAY_MS).forEach { removeForever(it) }
    }
    private suspend fun removeForever(w: StreetWithImages) {
        dao.delete(w.street)
        withContext(Dispatchers.IO) { w.images.forEach { File(it.path).delete() }; w.videos.forEach { File(it.path).delete() } }
    }

    private fun copyIn(uri: Uri): String =
        getApplication<Application>().contentResolver.openInputStream(uri)!!.use { saveStream(it) }

    private fun saveStream(i: InputStream): String {
        val dir = File(getApplication<Application>().filesDir, "img").apply { mkdirs() }
        val f = File(dir, "${UUID.randomUUID()}.jpg")
        f.outputStream().use { i.copyTo(it) }
        return f.absolutePath
    }

    private fun saveVideoStream(i: InputStream): String {
        val dir = File(getApplication<Application>().filesDir, "video").apply { mkdirs() }
        val f = File(dir, "${UUID.randomUUID()}.mp4")
        try {
            f.outputStream().use { out ->
                val buf = ByteArray(64 * 1024)
                var total = 0L
                while (true) {
                    val n = i.read(buf)
                    if (n < 0) break
                    total += n
                    if (total > MAX_VIDEO_BYTES) error("Video vượt quá $MAX_VIDEO_MB MB")   // chốt chặn cuối, phòng khi không đọc được kích thước trước
                    out.write(buf, 0, n)
                }
            }
        } catch (e: Exception) { f.delete(); throw e }
        return f.absolutePath
    }

    private fun copyVideoIn(uri: Uri): String =
        getApplication<Application>().contentResolver.openInputStream(uri)!!.use { saveVideoStream(it) }

    /** Xuất toàn bộ ghi chú + ảnh ra 1 file .zip (data.json + thư mục images/). */
    fun exportData(uri: Uri, done: (String) -> Unit) = viewModelScope.launch {
        val msg = withContext(Dispatchers.IO) {
            runCatching {
                val all = dao.all().first().filter { it.street.deletedAt == null }
                val arr = JSONArray()
                getApplication<Application>().contentResolver.openOutputStream(uri)!!.use { os ->
                    ZipOutputStream(os.buffered()).use { zip ->
                        all.forEach { w ->
                            val imgs = JSONArray()
                            w.images.forEach { im ->
                                val f = File(im.path)
                                if (f.exists()) {
                                    val n = "images/${w.street.id}_${im.id}.jpg"
                                    zip.putNextEntry(ZipEntry(n)); f.inputStream().use { it.copyTo(zip) }; zip.closeEntry()
                                    imgs.put(n)
                                }
                            }
                            val vids = JSONArray()
                            zip.setLevel(0)   // video đã nén sẵn, lưu thẳng cho nhanh
                            w.videos.forEach { v ->
                                val f = File(v.path)
                                if (f.exists()) {
                                    val n = "videos/${w.street.id}_${v.id}.mp4"
                                    zip.putNextEntry(ZipEntry(n)); f.inputStream().use { it.copyTo(zip) }; zip.closeEntry()
                                    vids.put(n)
                                }
                            }
                            zip.setLevel(java.util.zip.Deflater.DEFAULT_COMPRESSION)
                            val s = w.street
                            arr.put(JSONObject().put("id", s.id).put("name", s.name).put("houseNumber", s.houseNumber).put("note", s.note)
                                .put("tags", s.tags).put("lat", s.lat ?: JSONObject.NULL).put("lng", s.lng ?: JSONObject.NULL)
                                .put("type", s.type).put("updatedAt", s.updatedAt).put("createdAt", s.createdAt).put("images", imgs).put("videos", vids))
                        }
                        zip.putNextEntry(ZipEntry("data.json"))
                        val ctArr = JSONArray()
                        dao.customerTypeList().forEach {
                            ctArr.put(JSONObject().put("id", it.id).put("name", it.name).put("level", it.level)
                                .put("signs", it.signs).put("advice", it.advice).put("updatedAt", it.updatedAt))
                        }
                        val enArr = JSONArray()
                        dao.encounterList().forEach { e ->
                            enArr.put(JSONObject().put("typeId", e.customerTypeId).put("streetId", e.streetId ?: JSONObject.NULL)
                                .put("note", e.note).put("outcome", e.outcome).put("occurredAt", e.occurredAt))
                        }
                        val inArr = JSONArray()
                        dao.incomeList().forEach {
                            inArr.put(JSONObject().put("day", it.epochDay).put("actual", it.actual).put("target", it.target ?: JSONObject.NULL))
                        }
                        val ieArr = JSONArray()
                        dao.incomeEntryList().forEach {
                            ieArr.put(JSONObject().put("day", it.epochDay).put("at", it.occurredAt ?: JSONObject.NULL).put("amount", it.amount))
                        }
                        zip.write(JSONObject().put("version", 2).put("streets", arr)
                            .put("customerTypes", ctArr).put("encounters", enArr)
                            .put("income", inArr).put("incomeEntries", ieArr).put("dailyTarget", dailyTarget.value).toString().toByteArray())
                        zip.closeEntry()
                    }
                }
                "Đã xuất ${all.size} ghi chú địa điểm và dữ liệu khách hàng"
            }.getOrElse { "Lỗi xuất dữ liệu: ${it.message}" }
        }
        done(msg)
    }

    /** Nhập từ file .zip đã xuất. Ghi chú trùng (cùng tên, số nhà, thời gian) sẽ được bỏ qua. */
    fun importData(uri: Uri, done: (String) -> Unit) = viewModelScope.launch {
        val msg = withContext(Dispatchers.IO) {
            runCatching {
                val app = getApplication<Application>()
                val tmp = File(app.cacheDir, "import.zip")
                app.contentResolver.openInputStream(uri)!!.use { i -> tmp.outputStream().use { i.copyTo(it) } }
                try {
                    ZipFile(tmp).use { zip ->
                        val entry = zip.getEntry("data.json") ?: error("Không phải file sao lưu hợp lệ")
                        val json = JSONObject(zip.getInputStream(entry).readBytes().toString(Charsets.UTF_8))
                        val arr = json.getJSONArray("streets")
                        val existing = dao.list().filter { it.deletedAt == null }.associate { Triple(it.name, it.houseNumber, it.updatedAt) to it.id }.toMutableMap()
                        val streetIds = mutableMapOf<Long, Long>()   // id cũ trong file -> id mới trong máy
                        var added = 0; var skipped = 0; var videosSkipped = 0
                        for (i in 0 until arr.length()) {
                            val o = arr.getJSONObject(i)
                            val key = Triple(o.getString("name"), o.optString("houseNumber"), o.optLong("updatedAt"))
                            val oldId = o.optLong("id", -1)
                            val dup = existing[key]
                            if (dup != null) { streetIds[oldId] = dup; skipped++; continue }
                            val paths = mutableListOf<String>()
                            o.optJSONArray("images")?.let { imgs ->
                                for (j in 0 until imgs.length()) {
                                    val e = zip.getEntry(imgs.getString(j)) ?: continue
                                    paths += saveStream(zip.getInputStream(e))
                                }
                            }
                            val vpaths = mutableListOf<String>()
                            o.optJSONArray("videos")?.let { vids ->
                                for (j in 0 until minOf(vids.length(), MAX_VIDEOS)) {
                                    val e = zip.getEntry(vids.getString(j)) ?: continue
                                    if (e.size > MAX_VIDEO_BYTES) { videosSkipped++; continue }
                                    vpaths += saveVideoStream(zip.getInputStream(e))
                                }
                            }
                            val sid = dao.insert(Street(
                                name = key.first, houseNumber = key.second, note = o.optString("note"), tags = o.optString("tags"),
                                lat = if (o.isNull("lat")) null else o.getDouble("lat"),
                                lng = if (o.isNull("lng")) null else o.getDouble("lng"),
                                type = o.optString("type").ifBlank { "road" }, updatedAt = key.third, createdAt = o.optLong("createdAt", key.third)))
                            dao.addImages(paths.map { StreetImage(streetId = sid, path = it) })
                            dao.addVideos(vpaths.map { StreetVideo(streetId = sid, path = it) })
                            existing[key] = sid; streetIds[oldId] = sid; added++
                        }
                        // Loại khách: trùng tên + mức độ thì dùng lại loại có sẵn
                        val typeIds = mutableMapOf<Long, Long>()
                        val curTypes = dao.customerTypeList()
                        val ta = json.optJSONArray("customerTypes")
                        if (ta != null) for (i in 0 until ta.length()) {
                            val o = ta.getJSONObject(i)
                            val name = o.getString("name"); val level = o.optInt("level", 1)
                            val same = curTypes.firstOrNull { it.name == name && it.level == level }
                            typeIds[o.optLong("id", -1)] = same?.id ?: dao.insertCustomerType(CustomerType(
                                name = name, level = level, signs = o.optString("signs"), advice = o.optString("advice"),
                                updatedAt = o.optLong("updatedAt", System.currentTimeMillis())))
                        }
                        // Nhật ký gặp khách: bỏ qua bản ghi trùng (cùng loại, thời gian, ghi chú)
                        var encAdded = 0
                        val curEnc = dao.encounterList().map { Triple(it.customerTypeId, it.occurredAt, it.note) }.toMutableSet()
                        val ea = json.optJSONArray("encounters")
                        if (ea != null) for (i in 0 until ea.length()) {
                            val o = ea.getJSONObject(i)
                            val tid = typeIds[o.optLong("typeId", -1)] ?: continue
                            val at = o.optLong("occurredAt"); val note = o.optString("note")
                            if (!curEnc.add(Triple(tid, at, note))) continue
                            val sid = if (o.isNull("streetId")) null else streetIds[o.optLong("streetId")]
                            dao.insertEncounter(Encounter(customerTypeId = tid, streetId = sid, note = note, outcome = o.optInt("outcome"), occurredAt = at))
                            encAdded++
                        }
                        // Thu nhập: ngày đã có dữ liệu trong máy thì giữ nguyên, chỉ thêm các ngày còn thiếu
                        var incAdded = 0
                        val ia = json.optJSONArray("income")
                        if (ia != null) {
                            val have = dao.incomeList().map { it.epochDay }.toSet()
                            val ieArr = json.optJSONArray("incomeEntries")
                            val byDay = mutableMapOf<Long, MutableList<JSONObject>>()
                            if (ieArr != null) for (k in 0 until ieArr.length()) {
                                val eo = ieArr.getJSONObject(k)
                                byDay.getOrPut(eo.getLong("day")) { mutableListOf() }.add(eo)
                            }
                            for (i in 0 until ia.length()) {
                                val o = ia.getJSONObject(i)
                                val d = o.getLong("day")
                                if (d in have) continue
                                dao.upsertIncome(IncomeDay(d, o.getLong("actual"), if (o.isNull("target")) null else o.getLong("target")))
                                byDay[d]?.forEach { eo ->
                                    dao.insertEntry(IncomeEntry(epochDay = d, occurredAt = if (eo.isNull("at")) null else eo.getLong("at"), amount = eo.getLong("amount")))
                                }
                                incAdded++
                            }
                        }
                        if (json.has("dailyTarget")) setDailyTarget(json.getLong("dailyTarget"))
                        "Đã nhập $added ghi chú" + (if (skipped > 0) ", bỏ qua $skipped ghi chú trùng" else "") +
                            (if (encAdded > 0) ", $encAdded lần gặp khách" else "") +
                            (if (incAdded > 0) ", $incAdded ngày thu nhập" else "") +
                            (if (videosSkipped > 0) ", bỏ qua $videosSkipped video quá $MAX_VIDEO_MB MB" else "")
                    }
                } finally { tmp.delete() }
            }.getOrElse { "Lỗi nhập dữ liệu: ${it.message}" }
        }
        done(msg)
    }
}
