package ntmt.schedule.notify

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import ntmt.schedule.data.NtmtApi
import java.time.LocalTime
import java.time.ZonedDateTime

/** Independent of the widget and of network connectivity. Periodic work remains a fallback. */
class WatchReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = check(context)

    companion object {
        fun check(context: Context) {
            val request = OneTimeWorkRequestBuilder<ScheduleWorker>()
                .setInputData(workDataOf("reason" to "morning")).build()
            WorkManager.getInstance(context).enqueueUniqueWork("ntmt-morning", ExistingWorkPolicy.KEEP, request)
        }

        fun arm(context: Context, time: String?) {
            val alarms = context.getSystemService(AlarmManager::class.java) ?: return
            val pending = PendingIntent.getBroadcast(context, 42, Intent(context, WatchReceiver::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            if (time == null) {
                alarms.cancel(pending)
                return
            }
            val now = ZonedDateTime.now(NtmtApi.tz)
            val today = now.with(LocalTime.parse(time))
            val next = if (today.isAfter(now)) today else today.plusDays(1)
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.toInstant().toEpochMilli(), pending)
        }
    }
}
