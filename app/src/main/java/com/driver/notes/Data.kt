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
    val updatedAt: Long = System.currentTimeMillis()
) { fun tagList() = tags.split(",").filter { it.isNotBlank() } }

@Entity(
    foreignKeys = [ForeignKey(Street::class, ["id"], ["streetId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("streetId")]
)
data class StreetImage(@PrimaryKey(autoGenerate = true) val id: Long = 0, val streetId: Long, val path: String)

data class StreetWithImages(
    @Embedded val street: Street,
    @Relation(parentColumn = "id", entityColumn = "streetId") val images: List<StreetImage>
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
    @Insert suspend fun insert(s: Street): Long
    @Update suspend fun update(s: Street)
    @Delete suspend fun delete(s: Street)
    @Insert suspend fun addImages(list: List<StreetImage>)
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

@Database(entities = [Street::class, StreetImage::class, CustomerType::class], version = 5, exportSchema = false)
abstract class AppDb : RoomDatabase() {
    abstract fun dao(): StreetDao
    companion object {
        @Volatile private var inst: AppDb? = null
        fun get(c: Context) = inst ?: synchronized(this) {
            inst ?: Room.databaseBuilder(c.applicationContext, AppDb::class.java, "notes.db").addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5).build().also { inst = it }
        }
    }
}
