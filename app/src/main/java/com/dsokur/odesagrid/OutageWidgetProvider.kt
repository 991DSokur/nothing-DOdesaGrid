package com.dsokur.odesagrid

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.widget.RemoteViews
import java.util.Calendar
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

            val cal = Calendar.getInstance()
            val nowMinutes = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
            val timelineIntervals = if (state.today.intervals.isNotEmpty()) {
                state.today.intervals
            } else {
                state.tomorrow?.intervals.orEmpty()
            }
            val timelineBmp = buildTimelineBitmap(
                widthPx = 600,
                heightPx = 36,
                intervals = timelineIntervals,
                nowMinutes = nowMinutes
            )
            views.setImageViewBitmap(R.id.iv_timeline_bar, timelineBmp)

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
            val fallback = RemoteViews(context.packageName, R.layout.widget_outage)
            fallback.setImageViewResource(R.id.iv_glyph_matrix, R.drawable.glyph_matrix_ok)
            appWidgetManager.updateAppWidget(appWidgetId, fallback)
        }
    }

    private fun buildTimelineBitmap(
        widthPx: Int,
        heightPx: Int,
        intervals: List<String>,
        nowMinutes: Int
    ): Bitmap {
        val bmp = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        val barTop = heightPx * 0.25f
        val barBottom = heightPx * 0.75f

        paint.color = Color.parseColor("#3A3A3D")
        canvas.drawRoundRect(0f, barTop, widthPx.toFloat(), barBottom, 6f, 6f, paint)

        paint.color = Color.parseColor("#C94A4A")
        for (item in intervals) {
            val parts = item.split("–", "-")
            if (parts.size == 2) {
                val start = parseMinutes(parts[0].trim())
                val end = parseMinutes(parts[1].trim())
                if (start != null && end != null && end > start) {
                    val left = (start / 1440f) * widthPx
                    val right = (end / 1440f) * widthPx
                    canvas.drawRect(left, barTop, right, barBottom, paint)
                }
            }
        }

        val markerX = (nowMinutes.coerceIn(0, 1440) / 1440f) * widthPx
        paint.color = Color.WHITE
        canvas.drawRoundRect(markerX - 3f, 0f, markerX + 3f, heightPx.toFloat(), 3f, 3f, paint)

        return bmp
    }

    private fun parseMinutes(hhmm: String): Int? {
        val parts = hhmm.split(":")
        if (parts.size != 2) return null
        val h = parts[0].toIntOrNull() ?: return null
        val m = parts[1].toIntOrNull() ?: return null
        return h * 60 + m
    }

    companion object {
        const val ACTION_REFRESH = "com.dsokur.odesagrid.ACTION_REFRESH"
    }
}
