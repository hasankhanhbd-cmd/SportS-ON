package com.example.ui.components

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object TimeFormatters {

    fun formatCountdown(kickoffMs: Long, nowMs: Long): String {
        val dist = kickoffMs - nowMs
        if (dist <= 0L) return "LIVE NOW"

        val days = dist / 86_400_000L
        val hours = (dist % 86_400_000L) / 3_600_000L
        val mins = (dist % 3_600_000L) / 60_000L
        val secs = (dist % 60_000L) / 1_000L

        return when {
            days > 0 -> "${days}d ${hours}h ${mins}m ${secs}s"
            hours > 0 -> "${hours}h ${mins}m ${secs}s"
            else -> "${mins}m ${secs}s"
        }
    }

    fun formatKickoffTime(kickoffMs: Long): String {
        if (kickoffMs <= 0L) return ""
        val sdf = SimpleDateFormat("h:mm a", Locale.US)
        return sdf.format(Date(kickoffMs))
    }

    fun formatKickoffDate(kickoffMs: Long): String {
        if (kickoffMs <= 0L) return ""
        val sdf = SimpleDateFormat("d MMM yyyy", Locale.US)
        return sdf.format(Date(kickoffMs))
    }
}
