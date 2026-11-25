package com.hopeone.memora.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.hopeone.memora.MainActivity
import com.hopeone.memora.R

/** 홈 화면의 버튼을 앱의 기존 음성 메모 입력 화면에 연결한다. */
class MemoraWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        val intent = Intent().setClassName(context.packageName, "${context.packageName}.WidgetEntry")
            .setAction(MainActivity.ACTION_WIDGET_SPEECH)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val openSpeech = PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE)
        val views = RemoteViews(context.packageName, R.layout.memora_widget).apply {
            setOnClickPendingIntent(R.id.widget_root, openSpeech)
        }
        manager.updateAppWidget(appWidgetIds, views)
    }
}
