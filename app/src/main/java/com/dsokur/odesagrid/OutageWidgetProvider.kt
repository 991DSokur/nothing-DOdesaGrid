package com.dsokur.odesagrid

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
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
        manager: AppWidgetManager,
        widgetId: Int,
        state: WidgetState
    ) {
        val views = RemoteViews(context.packageName, R.layout.widget_outage)

        val primarySlot = when {
            state.today.intervals.isNotEmpty() -> state.today.intervals.first()
            state.tomorrow?.intervals?.isNotEmpty() == true -> state.tomorrow.intervals.first()
            else -> "NO OUTAGE"
        }

        val hasOutage = state.today.intervals.isNotEmpty() || state.today.emergency
        val statusText = when {
            state.today.emergency -> "● EMERG"
            hasOutage -> "● OFF"
            else -> "● OK"
        }
        val statusColor = context.getColor(
            if (hasOutage) R.color.accent_outage else R.color.accent_ok
        )

        val summaryLine = buildString {
            append(state.today.date.takeLast(5).replace('-', '.'))
            append(": ")
            append(if (state.today.intervals.isEmpty()) "OK" else state.today.intervals.joinToString(", "))
            state.tomorrow?.let { t ->
                append(" | ")
                append(t.date.takeLast(5).replace('-', '.'))
                append(": ")
                append(if (t.intervals.isEmpty()) "OK" else t.intervals.joinToString(", "))
            }
        }

        views.setTextViewText(R.id.tv_title, "ODESA // 5.1")
        views.setTextViewText(R.id.tv_status_dot, statusText)
        views.setTextColor(R.id.tv_status_dot, statusColor)
        views.setTextViewText(R.id.tv_next_slot, primarySlot)
        views.setTextViewText(R.id.tv_all_slots, summaryLine)
        views.setTextViewText(R.id.tv_meta, "${state.sourceLabel} · ${state.updatedAt} · TAP TO SYNC")

        val refreshIntent = Intent(context, OutageWidgetProvider::class.java).apply {
            action = ACTION_REFRESH
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            0,
            refreshIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        views.setOnClickPendingIntent(R.id.widget_root, pendingIntent)

        manager.updateAppWidget(widgetId, views)
    }

    companion object {
        const val ACTION_REFRESH = "com.dsokur.odesagrid.ACTION_REFRESH"
    }
}
