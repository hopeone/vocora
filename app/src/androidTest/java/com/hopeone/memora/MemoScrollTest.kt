package com.hopeone.memora

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextInput
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.hopeone.memora.data.Memo
import com.hopeone.memora.data.MemoDatabase
import com.hopeone.memora.ui.MemoScreen
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 목록 아래에서 신규 메모를 등록하면 최신 메모가 보이는지 검증한다. */
@RunWith(AndroidJUnit4::class)
class MemoScrollTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun newMemoReturnsListToTop() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, MemoDatabase::class.java).build()
        val showing = mutableStateOf(true)
        try {
            val dao = db.memos()
            runBlocking {
                repeat(40) { index ->
                    dao.insert(Memo(content = "기존 메모 $index", createdAt = index.toLong()))
                }
            }
            compose.setContent {
                MaterialTheme {
                    if (showing.value) MemoScreen(dao, false, {}, null)
                }
            }
            compose.waitUntil(timeoutMillis = 10_000) {
                compose.onAllNodesWithText("기존 메모 39").fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithTag("memo-list").performScrollToIndex(30)
            compose.onNodeWithContentDescription("키보드로 메모 추가").performClick()
            compose.onNodeWithText("메모 내용").performTextInput("신규 스크롤 테스트")
            compose.onNodeWithText("저장").performClick()
            compose.waitUntil(timeoutMillis = 10_000) {
                compose.onAllNodesWithText("신규 스크롤 테스트").fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText("신규 스크롤 테스트").assertIsDisplayed()
        } finally {
            // 화면에서 DB를 더 이상 관찰하지 않도록 먼저 컴포지션을 비운다.
            compose.runOnIdle { showing.value = false }
            compose.waitForIdle()
            db.close()
        }
    }
}
