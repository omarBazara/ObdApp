package com.example.obdapp.data

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "vehicles")
data class VehicleEntity(@PrimaryKey val vin: String, val customName: String, val isPreset: Boolean = false)

/** pids مفصولة بمسافة */
@Entity(tableName = "tracked_groups")
data class TrackedGroupEntity(@PrimaryKey val groupId: String, val titleAr: String, val pids: String) {
    fun pidList() = pids.split(" ").filter { it.isNotBlank() }
}

@Entity(tableName = "readings_history", indices = [Index("vin", "pid", "timestamp")])
data class ReadingHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val vin: String, val pid: String, val value: Double, val timestamp: Long
)

@Entity(tableName = "dtc_codes")
data class DtcEntity(@PrimaryKey val code: String, val descriptionAr: String)

@Dao
interface ObdDao {
    @Query("SELECT * FROM vehicles ORDER BY isPreset DESC, customName ASC")
    fun observeVehicles(): Flow<List<VehicleEntity>>
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertVehicleIfAbsent(vehicle: VehicleEntity)
    @Query("SELECT * FROM vehicles WHERE vin = :vin")
    suspend fun vehicle(vin: String): VehicleEntity?
    @Query("UPDATE vehicles SET customName = :newName WHERE vin = :vin")
    suspend fun updateVehicleName(vin: String, newName: String)

    @Query("SELECT * FROM tracked_groups")
    fun observeTrackedGroups(): Flow<List<TrackedGroupEntity>>
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveGroup(group: TrackedGroupEntity)
    @Delete
    suspend fun deleteGroup(group: TrackedGroupEntity)

    @Insert
    suspend fun insertReadings(list: List<ReadingHistoryEntity>)
    @Query("SELECT * FROM readings_history WHERE vin = :vin AND pid IN (:pids) ORDER BY timestamp DESC LIMIT 2000")
    fun observeHistory(vin: String, pids: List<String>): Flow<List<ReadingHistoryEntity>>
    @Query("SELECT * FROM readings_history WHERE vin = :vin ORDER BY timestamp ASC")
    suspend fun allReadings(vin: String): List<ReadingHistoryEntity>
    @Query("DELETE FROM readings_history WHERE timestamp < :cutoff")
    suspend fun deleteOlder(cutoff: Long): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDtcs(codes: List<DtcEntity>)
    @Query("SELECT * FROM dtc_codes WHERE code IN (:codes)")
    suspend fun findDtcDescriptions(codes: List<String>): List<DtcEntity>
}

@Database(
    entities = [VehicleEntity::class, TrackedGroupEntity::class, ReadingHistoryEntity::class, DtcEntity::class],
    version = 1, exportSchema = false
)
abstract class ObdDatabase : RoomDatabase() {
    abstract fun dao(): ObdDao
    companion object {
        @Volatile private var instance: ObdDatabase? = null
        fun get(context: Context): ObdDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, ObdDatabase::class.java, "obd_local.db")
                .build().also { instance = it }
        }
    }
}

suspend fun seedPresetsAndDtc(dao: ObdDao) {
    listOf(
        "PRESET_SONATA_2023" to "سوناتا 2023",
        "PRESET_PAJERO_2020" to "باجيرو 2020",
        "PRESET_CHEROKEE_2000" to "شيروكي 2000",
        "PRESET_TAURUS_2023" to "فورد تورس 2023",
        "PRESET_SUNNY_2013" to "صني 2013"
    ).forEach { dao.insertVehicleIfAbsent(VehicleEntity(it.first, it.second, true)) }

    dao.insertDtcs(
        listOf(
            "P0101" to "قراءة حساس الهواء MAF خارج النطاق",
            "P0113" to "إشارة حساس حرارة الهواء مرتفعة",
            "P0115" to "خلل في دائرة حساس حرارة سائل التبريد",
            "P0128" to "المحرك لا يصل حرارة التشغيل (غالباً الثرموستات)",
            "P0171" to "خليط الوقود فقير (بنك 1)",
            "P0172" to "خليط الوقود غني (بنك 1)",
            "P0174" to "خليط الوقود فقير (بنك 2)",
            "P0300" to "تقطيع عشوائي في الاحتراق",
            "P0301" to "تقطيع في السلندر 1",
            "P0302" to "تقطيع في السلندر 2",
            "P0303" to "تقطيع في السلندر 3",
            "P0304" to "تقطيع في السلندر 4",
            "P0420" to "انخفاض كفاءة دبة التلوث (بنك 1)",
            "P0442" to "تسريب صغير في نظام أبخرة الوقود",
            "P0455" to "تسريب كبير في نظام أبخرة الوقود (تأكد من غطاء التانكي)",
            "P0562" to "جهد النظام منخفض"
        ).map { DtcEntity(it.first, it.second) }
    )
}
