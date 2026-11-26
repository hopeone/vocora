package com.hopeone.memora

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableStateOf
import com.hopeone.memora.backup.BackupActivity
import com.hopeone.memora.data.MemoDatabase
import com.hopeone.memora.ui.MemoScreen
import com.hopeone.memora.ui.theme.MemoraTheme

/** 위젯의 음성 시작 요청을 현재 메모 화면에 한 번만 전달한다. */
class MainActivity : ComponentActivity() {
    private val widgetSpeechPending = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val dao = MemoDatabase.open(applicationContext).memos()
        widgetSpeechPending.value = savedInstanceState?.getBoolean(WIDGET_PENDING)
            ?: isWidgetSpeech(intent)
        setContent {
            MemoraTheme {
                MemoScreen(
                    dao,
                    widgetSpeechPending = widgetSpeechPending.value,
                    onWidgetSpeechHandled = { widgetSpeechPending.value = false },
                    onOpenSettings = if (BuildConfig.DRIVE_BACKUP_ENABLED) {
                        { startActivity(Intent(this, BackupActivity::class.java)) }
                    } else null
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (isWidgetSpeech(intent)) widgetSpeechPending.value = true
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean(WIDGET_PENDING, widgetSpeechPending.value)
        super.onSaveInstanceState(outState)
    }

    private fun isWidgetSpeech(intent: Intent): Boolean =
        intent.action == ACTION_WIDGET_SPEECH && intent.component?.className == "$packageName.WidgetEntry"

    companion object {
        const val ACTION_WIDGET_SPEECH = "com.hopeone.memora.action.WIDGET_SPEECH"
        private const val WIDGET_PENDING = "widgetSpeechPending"
    }
}
