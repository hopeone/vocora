package com.hopeone.memora.data

import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Database
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import java.util.UUID
import kotlinx.coroutines.flow.Flow

/** 기기 간 복원에는 로컬 행 번호와 별개인 영구 식별자를 사용한다. */
@Entity(tableName = "memos", indices = [Index(value = ["backupKey"], unique = true)])
data class Memo(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val content: String,
    val createdAt: Long = System.currentTimeMillis(),
    @ColumnInfo(defaultValue = "0") val completed: Boolean = false,
    @ColumnInfo(defaultValue = "''") val backupKey: String = UUID.randomUUID().toString()
)

@Dao
interface MemoDao {
    @Query("SELECT * FROM memos ORDER BY createdAt DESC, id DESC")
    fun observeAll(): Flow<List<Memo>>

    @Query("SELECT * FROM memos ORDER BY createdAt, id")
    suspend fun snapshot(): List<Memo>

    @Insert
    suspend fun insert(memo: Memo)

    /** 한 트랜잭션에서 누락된 메모만 추가하고 기존 행을 보존한다. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun restoreMissing(memos: List<Memo>): List<Long>

    @Query("UPDATE memos SET completed = :completed WHERE id = :id")
    suspend fun setCompleted(id: Long, completed: Boolean)

    @Query("UPDATE memos SET content = :content WHERE id = :id")
    suspend fun edit(id: Long, content: String)

    @Query("DELETE FROM memos WHERE id = :id")
    suspend fun delete(id: Long)
}

/** 기존 Room 파일을 그대로 열고 필요한 열만 추가한다. */
@Database(entities = [Memo::class], version = 2, exportSchema = false)
abstract class MemoDatabase : RoomDatabase() {
    abstract fun memos(): MemoDao

    companion object {
        private var instance: MemoDatabase? = null

        /** 기존 메모 내용, 등록 시각, 행 번호를 보존한다. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE memos ADD COLUMN completed INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE memos ADD COLUMN backupKey TEXT NOT NULL DEFAULT ''")
                db.execSQL("UPDATE memos SET backupKey = lower(hex(randomblob(16)))")
                db.execSQL("CREATE UNIQUE INDEX index_memos_backupKey ON memos (backupKey)")
            }
        }

        @Synchronized
        fun open(context: Context): MemoDatabase =
            instance ?: Room.databaseBuilder(
                context.applicationContext, MemoDatabase::class.java, "memora.db"
            ).addMigrations(MIGRATION_1_2).build().also { instance = it }
    }
}
