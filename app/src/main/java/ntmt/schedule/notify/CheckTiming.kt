package ntmt.schedule.notify

import java.time.LocalTime

internal object CheckTiming {
    fun due(now: Long, last: Long, pushReady: Boolean): Boolean {
        val interval = if (pushReady) 120 else 30
        return last <= 0 || last > now || now - last >= interval * 60_000L
    }

    // A delayed job may catch up on the same day only.
    fun morning(now: LocalTime, configured: String): Boolean {
        val start = runCatching { LocalTime.parse(configured) }.getOrNull() ?: return false
        return now.toSecondOfDay() - start.toSecondOfDay() in 0 until 4 * 3600
    }
}
