package com.custom.parentguard

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews

class CleanQuickWidgetProvider : AppWidgetProvider() {

    companion object {
        const val EXTRA_TRIGGER_CLEAN = "com.custom.parentguard.EXTRA_TRIGGER_CLEAN"

        fun updateAllWidgets(context: Context) {
            try {
                val mgr = AppWidgetManager.getInstance(context) ?: return
                val ids = mgr.getAppWidgetIds(ComponentName(context, CleanQuickWidgetProvider::class.java))
                if (ids.isEmpty()) return
                val avail = SystemScanner.getCurrentAvailBytes()
                val subtitle = if (avail > 0L) {
                    "剩余 ${SystemScanner.formatBytes(avail)} · 不删照片和微信"
                } else {
                    "不删照片和微信 · 点下面清理"
                }
                for (id in ids) {
                    updateSingleWidget(context, mgr, id, subtitle)
                }
            } catch (_: Exception) {
            }
        }

        private fun updateSingleWidget(
            context: Context,
            mgr: AppWidgetManager,
            widgetId: Int,
            subtitle: String
        ) {
            val views = RemoteViews(context.packageName, R.layout.widget_clean_quick)
            views.setTextViewText(R.id.widget_subtitle, subtitle)

            val launchIntent = Intent(context, MainActivity::class.java).apply {
                action = "com.custom.parentguard.ACTION_WIDGET_CLEAN"
                putExtra(EXTRA_TRIGGER_CLEAN, true)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            val pi = PendingIntent.getActivity(
                context,
                1001,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, pi)
            views.setOnClickPendingIntent(R.id.widget_action_btn, pi)
            mgr.updateAppWidget(widgetId, views)
        }
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        updateAllWidgets(context)
    }
}
