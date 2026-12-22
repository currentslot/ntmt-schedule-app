package ntmt.schedule.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import ntmt.schedule.data.PrefState
import ntmt.schedule.data.GroupWeeks
import ntmt.schedule.data.NtmtApi
import java.time.ZonedDateTime

class WidgetFlip : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val app = context.applicationContext
        ScheduleWidget.dispatch(this) {
            ScheduleWidget.refresh(app)
        }
    }

    companion object {
        private const val ACTION = "ntmt.schedule.widget.FLIP"

        fun arm(context: Context, st: PrefState, weeks: GroupWeeks?) {
            val app = context.applicationContext
            val at = next(st, weeks)
            val am = app.getSystemService(AlarmManager::class.java) ?: return
            val pi = PendingIntent.getBroadcast(
                app,
                41,
                Intent(app, WidgetFlip::class.java).setAction(ACTION),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val trigger = at.coerceAtLeast(System.currentTimeMillis() + 5_000L)
            try {
                if (Build.VERSION.SDK_INT >= 31 && !am.canScheduleExactAlarms()) {
                    am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pi)
                } else {
                    am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pi)
                }
            } catch (_: Exception) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pi)
            }
        }

        private fun next(st: PrefState, weeks: GroupWeeks?): Long {
            val zone = NtmtApi.tz
            val now = ZonedDateTime.now(zone)
            val marks = mutableListOf(now.toLocalDate().plusDays(1).atStartOfDay(zone).plusSeconds(20))
            val group = st.group
            if (st.showTomorrow && group != null && weeks != null) {
                val end = NtmtApi.dayEndMinute(group, weeks)
                if (end != null) {
                    val at = now.toLocalDate().atStartOfDay(zone).plusMinutes(end.toLong()).plusSeconds(20)
                    if (at.isAfter(now)) marks += at
                }
            }
            return marks.minOf { it.toInstant().toEpochMilli() }
        }
    }
}
