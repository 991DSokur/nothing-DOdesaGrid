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
        appWidgetIds.forEach { id -> safeRender(context, appWidgetManager, id, cached) }

        io.execute {
            val fresh = try {
                repo.fetchAndCache()
            } catch (_: Exception) {
                cached
            }
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(ComponentName(context, OutageWidgetProvider::class.java))
            ids.forEach { id -> safeRender(context, mgr, id, fresh) }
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

    private fun safeRender(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        state: WidgetState
    ) {
        try {
            val views = RemoteViews(context.packageName, R.layout.widget_outage)

            val nextSlot = state.tomorrow?.intervals?.firstOrNull()
                ?: state.today.intervals.firstOrNull()
                ?: "NO DATA"

            val hasOutageNow = state.today.emergency || state.today.intervals.isNotEmpty()
            val hasPower = !hasOutageNow

            views.setTextViewText(R.id.tv_title, "ODESA // 5.1")
            views.setTextViewText(R.id.tv_next_slot, nextSlot)
            views.setTextViewText(
                R.id.tv_status_dot,
                if (hasPower) "● OK" else "● OUT"
            )
            views.setTextColor(
                R.id.tv_status_dot,
                if (hasPower) Color.parseColor("#F5B027") else Color.parseColor("#E03A2F")
            )

            val summary = buildString {
                append(state.today.date.takeLast(5).replace('-', '.'))
                append(": ")
                append(if (state.today.intervals.isEmpty()) "OK" else state.today.intervals.first())
                state.tomorrow?.let { tmw ->
                    append(" | ")
                    append(tmw.date.takeLast(5).replace('-', '.'))
                    append(": ")
                    append(if (tmw.intervals.isEmpty()) "OK" else tmw.intervals.first())
                }
            }
            views.setTextViewText(R.id.tv_all_slots, summary)
            views.setTextViewText(
                R.id.tv_meta,
                "${state.sourceLabel} · ${state.updatedAt} · TAP TO SYNC"
            )

            val matrixRes = if (hasPower) {
                R.drawable.glyph_matrix_ok
            } else {
                R.drawable.glyph_matrix_outage
            }
            views.setImageViewResource(R.id.iv_glyph_matrix, matrixRes)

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
        } catch (_: Exception) {
            // Запасний мінімальний рендер, щоб лаунчер не показував "Не вдається завантажити віджет"
            val fallback = RemoteViews(context.packageName, R.layout.widget_outage)
            fallback.setImageViewResource(R.id.iv_glyph_matrix, R.drawable.glyph_matrix_ok)
            appWidgetManager.updateAppWidget(appWidgetId, fallback)
        }
    }

    companion object {
        const val ACTION_REFRESH = "com.dsokur.odesagrid.ACTION_REFRESH"
    }
}
