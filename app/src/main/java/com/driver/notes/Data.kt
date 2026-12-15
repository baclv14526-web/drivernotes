package com.driver.notes

import android.content.Context
import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

/** Loại khách hàng (chỉ mô tả hành vi, không lưu thông tin cá nhân). level: thứ tự của AlertLevel. */
@Entity
data class CustomerType(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val level: Int = 1,
    val signs: String = "",     // dấu hiệu nhận biết
    val advice: String = "",    // cách ứng xử
    val updatedAt: Long = System.currentTimeMillis()
)

/** Một lần gặp khách thuộc một loại nào đó, có thể gắn với một địa điểm. outcome: thứ tự của Outcome. */
@Entity(
    foreignKeys = [
        ForeignKey(CustomerType::class, ["id"], ["customerTypeId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(Street::class, ["id"], ["streetId"], onDelete = ForeignKey.SET_NULL)
    ],
    indices = [Index("customerTypeId"), Index("streetId")]
)
data class Encounter(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val customerTypeId: Long,
    val streetId: Long? = null,
    val note: String = "",
    val outcome: Int = 0,
    val occurredAt: Long = System.currentTimeMillis()
)

/** Thu nhập một ngày. epochDay = số ngày kể từ 1/1/1970 theo giờ địa phương. target: kỳ vọng của ngày đó (0 = ngày nghỉ). */
@Entity
data class IncomeDay(@PrimaryKey val epochDay: Long, val actual: Long, val target: Long? = null)

/** Mỗi lần thêm/bớt tiền trong ngày, dùng để vẽ đồ thị theo giờ. occurredAt = null: số tiền có từ trước, không rõ giờ. */
@Entity(indices = [Index("epochDay")])
data class IncomeEntry(@PrimaryKey(autoGenerate = true) val id: Long = 0, val epochDay: Long, val occurredAt: Long? = null, val amount: Long)

@Entity
data class Street(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val houseNumber: String = "",
    val note: String = "",
    val tags: String = "",              // các hashtag, ngăn cách bằng dấu phẩy
    val lat: Double? = null,
    val lng: Double? = null,
    val type: String = "road",          // khóa của PlaceType
    val deletedAt: Long? = null,        // != null: đang ở thùng rác
    val updatedAt: Long = System.currentTimeMillis(),
    val createdAt: Long = System.currentTimeMillis()   // thời điểm thêm mới ghi chú (không đổi khi sửa)
) { fun tagList() = tags.split(",").filter { it.isNotBlank() } }

@Entity(
    foreignKeys = [ForeignKey(Street::class, ["id"], ["streetId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("streetId")]
)
data class StreetImage(@PrimaryKey(autoGenerate = true) val id: Long = 0, val streetId: Long, val path: String)

@Entity(
    foreignKeys = [ForeignKey(Street::class, ["id"], ["streetId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("streetId")]
)
data class StreetVideo(@PrimaryKey(autoGenerate = true) val id: Long = 0, val streetId: Long, val path: String)

data class StreetWithImages(
    @Embedded val street: Street,
    @Relation(parentColumn = "id", entityColumn = "streetId") val images: List<StreetImage>,
    @Relation(parentColumn = "id", entityColumn = "streetId") val videos: List<StreetVideo>
)

@Dao
interface StreetDao {
    @Transaction @Query("SELECT * FROM Street") fun all(): Flow<List<StreetWithImages>>
    @Transaction @Query("SELECT * FROM Street WHERE id=:id") suspend fun get(id: Long): StreetWithImages?
    @Query("SELECT * FROM Street") suspend fun list(): List<Street>
    @Query("UPDATE Street SET deletedAt=:t WHERE id=:id") suspend fun setDeleted(id: Long, t: Long?)
    @Transaction @Query("SELECT * FROM Street WHERE deletedAt IS NOT NULL AND deletedAt < :before") suspend fun expired(before: Long): List<StreetWithImages>
    @Query("SELECT * FROM CustomerType ORDER BY level DESC, name") fun customerTypes(): Flow<List<CustomerType>>
    @Query("SELECT * FROM CustomerType WHERE id=:id") suspend fun customerType(id: Long): CustomerType?
    @Query("SELECT COUNT(*) FROM CustomerType") suspend fun customerTypeCount(): Int
    @Insert suspend fun insertCustomerType(c: CustomerType): Long
    @Update suspend fun updateCustomerType(c: CustomerType)
    @Delete suspend fun deleteCustomerType(c: CustomerType)
    @Query("SELECT * FROM CustomerType") suspend fun customerTypeList(): List<CustomerType>
    @Query("SELECT * FROM Encounter ORDER BY occurredAt DESC") fun encounters(): Flow<List<Encounter>>
    @Query("SELECT * FROM Encounter") suspend fun encounterList(): List<Encounter>
    @Query("SELECT * FROM Encounter WHERE id=:id") suspend fun encounter(id: Long): Encounter?
    @Query("DELETE FROM Encounter WHERE id=:id") suspend fun deleteEncounterById(id: Long)
    @Insert suspend fun insertEncounter(e: Encounter): Long
    @Update suspend fun updateEncounter(e: Encounter)
    @Delete suspend fun deleteEncounter(e: Encounter)
    @Query("SELECT * FROM IncomeDay") fun incomeDays(): Flow<List<IncomeDay>>
    @Query("SELECT * FROM IncomeDay WHERE epochDay=:d") suspend fun incomeDay(d: Long): IncomeDay?
    @Query("SELECT * FROM IncomeEntry") fun incomeEntries(): Flow<List<IncomeEntry>>
    @Query("SELECT * FROM IncomeEntry") suspend fun incomeEntryList(): List<IncomeEntry>
    @Query("SELECT * FROM IncomeEntry WHERE id=:id") suspend fun incomeEntry(id: Long): IncomeEntry?
    @Query("SELECT COUNT(*) FROM IncomeEntry WHERE epochDay=:d") suspend fun entryCount(d: Long): Int
    @Insert suspend fun insertEntry(e: IncomeEntry): Long
    @Delete suspend fun deleteEntry(e: IncomeEntry)
    @Query("DELETE FROM IncomeEntry WHERE epochDay=:d") suspend fun deleteEntriesOf(d: Long)
    @Query("SELECT * FROM IncomeDay") suspend fun incomeList(): List<IncomeDay>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsertIncome(d: IncomeDay)
    @Query("DELETE FROM IncomeDay WHERE epochDay=:day") suspend fun deleteIncome(day: Long)
    @Insert suspend fun insert(s: Street): Long
    @Update suspend fun update(s: Street)
    @Delete suspend fun delete(s: Street)
    @Insert suspend fun addImages(list: List<StreetImage>)
    @Insert suspend fun addVideos(list: List<StreetVideo>)
    @Query("DELETE FROM StreetVideo WHERE streetId=:id") suspend fun clearVideos(id: Long)
    @Query("DELETE FROM StreetImage WHERE streetId=:id") suspend fun clearImages(id: Long)
}

val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE Street ADD COLUMN lat REAL")
        db.execSQL("ALTER TABLE Street ADD COLUMN lng REAL")
    }
}

val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE Street ADD COLUMN type TEXT NOT NULL DEFAULT 'road'")
    }
}

val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE Street ADD COLUMN deletedAt INTEGER")
    }
}

val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS `CustomerType` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `level` INTEGER NOT NULL, `signs` TEXT NOT NULL, `advice` TEXT NOT NULL, `updatedAt` INTEGER NOT NULL)")
    }
}

val MIGRATION_5_6 = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS `Encounter` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `customerTypeId` INTEGER NOT NULL, `streetId` INTEGER, `note` TEXT NOT NULL, `outcome` INTEGER NOT NULL, `occurredAt` INTEGER NOT NULL, FOREIGN KEY(`customerTypeId`) REFERENCES `CustomerType`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE, FOREIGN KEY(`streetId`) REFERENCES `Street`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_Encounter_customerTypeId` ON `Encounter` (`customerTypeId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_Encounter_streetId` ON `Encounter` (`streetId`)")
    }
}

val MIGRATION_6_7 = object : Migration(6, 7) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS `StreetVideo` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `streetId` INTEGER NOT NULL, `path` TEXT NOT NULL, FOREIGN KEY(`streetId`) REFERENCES `Street`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_StreetVideo_streetId` ON `StreetVideo` (`streetId`)")
    }
}

val MIGRATION_7_8 = object : Migration(7, 8) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS `IncomeDay` (`epochDay` INTEGER NOT NULL, `actual` INTEGER NOT NULL, `target` INTEGER, PRIMARY KEY(`epochDay`))")
    }
}

val MIGRATION_8_9 = object : Migration(8, 9) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS `IncomeEntry` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `epochDay` INTEGER NOT NULL, `occurredAt` INTEGER, `amount` INTEGER NOT NULL)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_IncomeEntry_epochDay` ON `IncomeEntry` (`epochDay`)")
    }
}

val MIGRATION_9_10 = object : Migration(9, 10) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE Street ADD COLUMN createdAt INTEGER NOT NULL DEFAULT 0")
        db.execSQL("UPDATE Street SET createdAt = updatedAt")   // ghi chú cũ chưa có thời điểm thêm: lấy tạm thời điểm cập nhật gần nhất
    }
}

@Database(entities = [Street::class, StreetImage::class, CustomerType::class, Encounter::class, StreetVideo::class, IncomeDay::class, IncomeEntry::class], version = 10, exportSchema = false)
abstract class AppDb : RoomDatabase() {
    abstract fun dao(): StreetDao
    companion object {
        @Volatile private var inst: AppDb? = null
        fun get(c: Context) = inst ?: synchronized(this) {
            inst ?: Room.databaseBuilder(c.applicationContext, AppDb::class.java, "notes.db").addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10).build().also { inst = it }
        }
    }
}
