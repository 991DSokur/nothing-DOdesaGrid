package com.dsokur.odesagrid

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ScheduleRepository(private val context: Context) {

    private val prefs = context.getSharedPreferences("odesa_grid_prefs", Context.MODE_PRIVATE)

    // Пізніше сюди можна підставити raw-посилання на JSON з розкладом
    private val feedUrl: String = ""

    fun loadCachedOrDefault(): WidgetState {
        val rawJson = prefs.getString("cached_raw", null)
        val updatedAt = prefs.getString("cached_time", "NO SYNC") ?: "NO SYNC"
        if (rawJson != null) {
            parseState(rawJson, updatedAt, "CACHED")?.let { return it }
        }
        return WidgetState(
            today = DaySchedule("2026-12-24", emptyList(), false),
            tomorrow = DaySchedule("2026-12-25", listOf("16:00–18:30"), false),
            updatedAt = updatedAt,
            sourceLabel = "SEED"
        )
    }

    fun fetchAndCache(): WidgetState {
        if (feedUrl.isBlank()) {
            return loadCachedOrDefault().copy(sourceLabel = "LOCAL")
        }
        return try {
            val conn = (URL(feedUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 7000
                readTimeout = 7000
                requestMethod = "GET"
            }
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val now = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
            val parsed = parseState(body, now, "LIVE")
            if (parsed != null) {
                prefs.edit()
                    .putString("cached_raw", body)
                    .putString("cached_time", now)
                    .apply()
                parsed
            } else {
                loadCachedOrDefault().copy(sourceLabel = "PARTIAL")
            }
        } catch (_: Exception) {
            loadCachedOrDefault().copy(sourceLabel = "OFFLINE")
        }
    }

    private fun parseState(raw: String, timeLabel: String, source: String): WidgetState? {
        return try {
            val root = JSONObject(raw)
            val region = root.optJSONObject("odeska-oblast") ?: return null
            val emergency = region.optBoolean("emergency", false)
            val queueObj = region.optJSONObject("5.1") ?: return null

            val keys = queueObj.keys().asSequence().sorted().toList()
            val days = keys.mapNotNull { dateKey ->
                val arr = queueObj.optJSONArray(dateKey) ?: return@mapNotNull null
                DaySchedule(
                    date = dateKey,
                    intervals = slotsToIntervals(arr),
                    emergency = emergency
                )
            }
            if (days.isEmpty()) return null
            WidgetState(
                today = days.first(),
                tomorrow = days.getOrNull(1),
                updatedAt = timeLabel,
                sourceLabel = source
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun slotsToIntervals(slots: JSONArray): List<String> {
        val result = mutableListOf<String>()
        var startIdx: Int? = null
        for (i in 0 until slots.length()) {
            val isOutage = slots.optInt(i, 1) == 2
            if (isOutage && startIdx == null) {
                startIdx = i
            } else if (!isOutage && startIdx != null) {
                result.add("${formatSlot(startIdx)}–${formatSlot(i)}")
                startIdx = null
            }
        }
        if (startIdx != null) {
            result.add("${formatSlot(startIdx)}–${formatSlot(slots.length())}")
        }
        return result
    }

    private fun formatSlot(index: Int): String {
        val totalMinutes = index * 30
        val h = (totalMinutes / 60) % 24
        val m = totalMinutes % 60
        return String.format(Locale.US, "%02d:%02d", h, m)
    }
}
