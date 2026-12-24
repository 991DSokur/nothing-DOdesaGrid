package com.dsokur.odesagrid

data class DaySchedule(
    val date: String,
    val intervals: List<String>,
    val emergency: Boolean = false
)

data class WidgetState(
    val today: DaySchedule,
    val tomorrow: DaySchedule?,
    val updatedAt: String,
    val sourceLabel: String
)
