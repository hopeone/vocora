package com.hopeone.memora

import android.content.Context
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.hopeone.memora.backup.BackupFormat
import com.hopeone.memora.backup.BackupInfo
import com.hopeone.memora.data.Memo
import com.hopeone.memora.data.MemoDatabase
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** 실제 SQLite에서 이전 설치 데이터와 중복 복원 방지 동작을 검증한다. */
@RunWith(AndroidJUnit4::class)
class MemoMigrationTest {
    @Test
    fun migrateExistingRowsAndRestoreOnlyMissingMemos() = runBlocking<Unit> {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "migration-test-${UUID.randomUUID()}.db"
        try {
            context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use { db ->
                db.execSQL(
                    "CREATE TABLE memos (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "content TEXT NOT NULL, createdAt INTEGER NOT NULL)"
                )
                db.execSQL("INSERT INTO memos (id, content, createdAt) VALUES (7, '기존 메모', 1700000000000)")
                db.version = 1
            }

            lateinit var existing: Memo
            withDatabase(context, name) { db ->
                existing = db.memos().snapshot().single()
                assertEquals(7L, existing.id)
                assertEquals("기존 메모", existing.content)
                assertEquals(1700000000000L, existing.createdAt)
                assertFalse(existing.completed)
                assertTrue(existing.backupKey.isNotBlank())
                db.memos().setCompleted(existing.id, true)
            }

            withDatabase(context, name) { db ->
                val dao = db.memos()
                assertTrue(dao.snapshot().single().completed)
                val newMemo = Memo(content = "복원 메모\n두 번째 줄", createdAt = 1700000000001L, completed = true)
                val backup = BackupFormat.decode(
                    BackupFormat.encode(listOf(existing.copy(content = "이전 내용"), newMemo)).decodeToString()
                )
                assertEquals(1, dao.restoreMissing(backup).count { it != -1L })
                assertEquals(0, dao.restoreMissing(backup).count { it != -1L })
                val rows = dao.snapshot()
                assertEquals(existing.copy(completed = true), rows[0])
                assertEquals(newMemo, rows[1].copy(id = 0))
                dao.setCompleted(existing.id, false)
                assertFalse(dao.snapshot()[0].completed)
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    @Test
    fun malformedBackupIsRejected() {
        val duplicate = Memo(content = "메모")
        val encoded = BackupFormat.encode(listOf(duplicate, duplicate)).decodeToString()
        assertThrows(IllegalArgumentException::class.java) { BackupFormat.decode(encoded) }
    }

    @Test
    fun backupDetailsRoundTripAndAllowOlderSnapshots() {
        val info = BackupInfo("테스트 휴대폰", "SM-S908N", 2, "1.6")
        assertEquals(info, BackupInfo.fromDescription(info.toJson().toString()))
        assertNull(BackupInfo.fromDescription(""))
    }

    private inline fun withDatabase(context: Context, name: String, block: (MemoDatabase) -> Unit) {
        val db = Room.databaseBuilder(context, MemoDatabase::class.java, name)
            .addMigrations(MemoDatabase.MIGRATION_1_2)
            .build()
        try {
            block(db)
        } finally {
            db.close()
        }
    }
}
