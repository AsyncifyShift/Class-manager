package com.example.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow
import org.json.JSONArray
import org.json.JSONObject

@Entity(tableName = "cached_profiles")
data class CachedProfileEntity(
    @PrimaryKey val userId: String,
    val displayName: String,
    val schoolName: String,
    val email: String,
    val themeMode: String,
    val starterSeeded: Boolean,
)

@Entity(tableName = "cached_standards")
data class CachedStandardEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val name: String,
    val createdAtMillis: Long,
    val updatedAtMillis: Long,
)

@Entity(tableName = "cached_subjects")
data class CachedSubjectEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val standardId: String,
    val name: String,
    val maxMarks: Int,
    val sortOrder: Int,
)

@Entity(tableName = "cached_students")
data class CachedStudentEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val standardId: String,
    val name: String,
    val subjectIdsJson: String,
    val rollOrder: Int,
    val parentPhone: String = "",
    val totalFees: Double = 0.0,
    val paidFees: Double = 0.0,
    val feeDueDate: String = "",
    val customId: String = "",
    val parentPin: String = "",
    val teacherRemarks: String = "",
)

@Entity(tableName = "cached_attendance")
data class CachedAttendanceEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val standardId: String,
    val title: String,
    val subjectName: String,
    val date: String,
    val recordsJson: String,
    val updatedAtMillis: Long,
)

@Entity(tableName = "cached_tests")
data class CachedTestEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val standardId: String,
    val className: String,
    val testName: String,
    val date: String,
    val subjectMaxMarksJson: String,
    val marksJson: String,
    val updatedAtMillis: Long,
)

@Dao
interface ClassDao {
    @Query("SELECT * FROM cached_profiles WHERE userId = :userId LIMIT 1")
    fun observeProfile(userId: String): Flow<CachedProfileEntity?>

    @Query("SELECT * FROM cached_profiles WHERE userId = :userId LIMIT 1")
    suspend fun getProfile(userId: String): CachedProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProfile(profile: CachedProfileEntity)

    @Query("SELECT * FROM cached_standards WHERE userId = :userId ORDER BY createdAtMillis ASC")
    fun observeStandards(userId: String): Flow<List<CachedStandardEntity>>

    @Query("SELECT * FROM cached_standards WHERE userId = :userId ORDER BY createdAtMillis ASC")
    suspend fun getAllStandards(userId: String): List<CachedStandardEntity>

    @Query("SELECT * FROM cached_standards WHERE userId = :userId AND id = :id LIMIT 1")
    suspend fun getStandardById(userId: String, id: String): CachedStandardEntity?

    @Query("SELECT COUNT(*) FROM cached_standards WHERE userId = :userId")
    suspend fun getStandardsCount(userId: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertStandards(items: List<CachedStandardEntity>)

    @Query("DELETE FROM cached_standards WHERE userId = :userId")
    suspend fun clearStandards(userId: String)

    @Transaction
    suspend fun replaceStandards(userId: String, items: List<CachedStandardEntity>) {
        clearStandards(userId)
        if (items.isNotEmpty()) upsertStandards(items)
    }

    @Query("DELETE FROM cached_standards WHERE userId = :userId AND id = :id")
    suspend fun deleteStandard(userId: String, id: String)

    @Query("SELECT * FROM cached_subjects WHERE userId = :userId ORDER BY sortOrder ASC, name ASC")
    fun observeSubjects(userId: String): Flow<List<CachedSubjectEntity>>

    @Query("SELECT * FROM cached_subjects WHERE userId = :userId ORDER BY sortOrder ASC, name ASC")
    suspend fun getAllSubjects(userId: String): List<CachedSubjectEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSubjects(items: List<CachedSubjectEntity>)

    @Query("DELETE FROM cached_subjects WHERE userId = :userId")
    suspend fun clearSubjects(userId: String)

    @Transaction
    suspend fun replaceSubjects(userId: String, items: List<CachedSubjectEntity>) {
        clearSubjects(userId)
        if (items.isNotEmpty()) upsertSubjects(items)
    }

    @Query("DELETE FROM cached_subjects WHERE userId = :userId AND id = :id")
    suspend fun deleteSubject(userId: String, id: String)

    @Query("SELECT * FROM cached_students WHERE userId = :userId ORDER BY rollOrder ASC, name ASC")
    fun observeStudents(userId: String): Flow<List<CachedStudentEntity>>

    @Query("SELECT * FROM cached_students WHERE userId = :userId ORDER BY rollOrder ASC, name ASC")
    suspend fun getAllStudents(userId: String): List<CachedStudentEntity>

    @Query("SELECT * FROM cached_students WHERE userId = :userId AND id = :id LIMIT 1")
    suspend fun getStudentById(userId: String, id: String): CachedStudentEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertStudents(items: List<CachedStudentEntity>)

    @Query("DELETE FROM cached_students WHERE userId = :userId")
    suspend fun clearStudents(userId: String)

    @Transaction
    suspend fun replaceStudents(userId: String, items: List<CachedStudentEntity>) {
        clearStudents(userId)
        if (items.isNotEmpty()) upsertStudents(items)
    }

    @Query("DELETE FROM cached_students WHERE userId = :userId AND id = :id")
    suspend fun deleteStudent(userId: String, id: String)

    @Query("SELECT * FROM cached_attendance WHERE userId = :userId ORDER BY date DESC, updatedAtMillis DESC")
    fun observeAttendance(userId: String): Flow<List<CachedAttendanceEntity>>

    @Query("SELECT * FROM cached_attendance WHERE userId = :userId ORDER BY date DESC, updatedAtMillis DESC")
    suspend fun getAllAttendance(userId: String): List<CachedAttendanceEntity>

    @Query("SELECT * FROM cached_attendance WHERE userId = :userId AND id = :id LIMIT 1")
    suspend fun getAttendanceById(userId: String, id: String): CachedAttendanceEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAttendance(items: List<CachedAttendanceEntity>)

    @Query("DELETE FROM cached_attendance WHERE userId = :userId")
    suspend fun clearAttendance(userId: String)

    @Transaction
    suspend fun replaceAttendance(userId: String, items: List<CachedAttendanceEntity>) {
        clearAttendance(userId)
        if (items.isNotEmpty()) upsertAttendance(items)
    }

    @Query("DELETE FROM cached_attendance WHERE userId = :userId AND id = :id")
    suspend fun deleteAttendance(userId: String, id: String)

    @Query("SELECT * FROM cached_tests WHERE userId = :userId ORDER BY date DESC, updatedAtMillis DESC")
    fun observeTests(userId: String): Flow<List<CachedTestEntity>>

    @Query("SELECT * FROM cached_tests WHERE userId = :userId ORDER BY date DESC, updatedAtMillis DESC")
    suspend fun getAllTests(userId: String): List<CachedTestEntity>

    @Query("SELECT * FROM cached_tests WHERE userId = :userId AND id = :id LIMIT 1")
    suspend fun getTestById(userId: String, id: String): CachedTestEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTests(items: List<CachedTestEntity>)

    @Query("DELETE FROM cached_tests WHERE userId = :userId")
    suspend fun clearTests(userId: String)

    @Transaction
    suspend fun replaceTests(userId: String, items: List<CachedTestEntity>) {
        clearTests(userId)
        if (items.isNotEmpty()) upsertTests(items)
    }

    @Query("DELETE FROM cached_tests WHERE userId = :userId AND id = :id")
    suspend fun deleteTest(userId: String, id: String)

    @Query("DELETE FROM cached_profiles WHERE userId = :userId")
    suspend fun clearProfile(userId: String)
}

@Database(
    entities = [
        CachedProfileEntity::class,
        CachedStandardEntity::class,
        CachedSubjectEntity::class,
        CachedStudentEntity::class,
        CachedAttendanceEntity::class,
        CachedTestEntity::class,
    ],
    version = 4,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun classDao(): ClassDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE cached_students ADD COLUMN parentPhone TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE cached_students ADD COLUMN totalFees REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE cached_students ADD COLUMN paidFees REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE cached_students ADD COLUMN feeDueDate TEXT NOT NULL DEFAULT ''")
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE cached_students ADD COLUMN customId TEXT NOT NULL DEFAULT ''")
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE cached_students ADD COLUMN parentPin TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE cached_students ADD COLUMN teacherRemarks TEXT NOT NULL DEFAULT ''")
            }
        }

        fun getInstance(context: Context): AppDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "class_management_cache.db",
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
    }
}

// ---- Lightweight JSON converters for Room fields ----

internal object CacheJson {
    fun encodeStringList(list: List<String>): String =
        JSONArray(list).toString()

    fun decodeStringList(raw: String): List<String> = try {
        val arr = JSONArray(raw)
        List(arr.length()) { arr.optString(it) }.filter { it.isNotEmpty() }
    } catch (_: Exception) {
        emptyList()
    }

    fun encodeStringMap(map: Map<String, String>): String =
        JSONObject().apply {
            map.forEach { (k, v) -> put(k, v) }
        }.toString()

    fun decodeStringMap(raw: String): Map<String, String> = try {
        val obj = JSONObject(raw)
        buildMap {
            obj.keys().forEach { key ->
                put(key, obj.optString(key))
            }
        }
    } catch (_: Exception) {
        emptyMap()
    }

    fun encodeIntMap(map: Map<String, Int>): String =
        JSONObject().apply {
            map.forEach { (k, v) -> put(k, v) }
        }.toString()

    fun decodeIntMap(raw: String): Map<String, Int> = try {
        val obj = JSONObject(raw)
        buildMap {
            obj.keys().forEach { key ->
                put(key, obj.optInt(key, 100))
            }
        }
    } catch (_: Exception) {
        emptyMap()
    }
}
