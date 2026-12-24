package com.dsokur.odesagrid

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.widget.RemoteViews
import java.util.concurrent.Executors

class OutageWidgetProvider : AppWidgetProvider() {

    private val io = Executors.newSingleThreadExecutor()

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        val repo = ScheduleRepository(context)
        val cached = repo.loadCachedOrDefault()
        appWidgetIds.forEach { id -> render(context, appWidgetManager, id, cached) }

        io.execute {
            val fresh = repo.fetchAndCache()
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(ComponentName(context, OutageWidgetProvider::class.java))
            ids.forEach { id -> render(context, mgr, id, fresh) }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_REFRESH) {
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(ComponentName(context, OutageWidgetProvider::class.java))
            onUpdate(context, mgr, ids)
        }
    }

    private fun render(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        schedule: Any
    ) {
        val views = RemoteViews(context.packageName, R.layout.widget_outage)

        val rawText = schedule.toString().lowercase()
        val hasPower = when {
            rawText.contains("haspower=true") || rawText.contains("isoutage=false") -> true
            rawText.contains("haspower=false") || rawText.contains("isoutage=true") -> false
            rawText.contains("status=ok") || rawText.contains("ok") -> true
            else -> false
        }

        val matrixRes = if (hasPower) {
            R.drawable.glyph_matrix_ok
        } else {
            R.drawable.glyph_matrix_outage
        }

        views.setImageViewResource(R.id.iv_glyph_matrix, matrixRes)
        views.setTextColor(
            R.id.tv_status_dot,
            if (hasPower) Color.parseColor("#F5B027") else Color.parseColor("#E03A2F")
        )

        val refreshIntent = Intent(context, OutageWidgetProvider::class.java).apply {
            action = ACTION_REFRESH
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            appWidgetId,
            refreshIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        views.setOnClickPendingIntent(R.id.widget_root, pendingIntent)

        appWidgetManager.updateAppWidget(appWidgetId, views)
    }

    companion object {
        const val ACTION_REFRESH = "com.dsokur.odesagrid.ACTION_REFRESH"
    }
}
