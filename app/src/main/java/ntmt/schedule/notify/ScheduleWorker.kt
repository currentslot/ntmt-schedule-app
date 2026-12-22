package ntmt.schedule.notify

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import ntmt.schedule.data.NtmtApi
import ntmt.schedule.data.PrefState
import ntmt.schedule.data.Prefs
import ntmt.schedule.data.ScheduleCache
import ntmt.schedule.data.ScheduleNotifyMode
import java.time.LocalTime
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class ScheduleWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val prefs = Prefs(applicationContext)
        val st = prefs.state.first()
        return try {
            morningLock.withLock { timed(prefs, prefs.state.first()) }
            when (inputData.getString("reason")) {
                "morning" -> {
                    val time = if (st.morning && st.group != null) st.morningTime else null
                    runCatching { WatchReceiver.arm(applicationContext, time) }
                    return Result.success()
                }
                "widget" -> {
                    // A successful changed pull already updates the widget in ScheduleCheck.
                    widgetTick(prefs, st)
                    return Result.success()
                }
                // Пуш с сервера запускает проверку при доступной сети.
                "push", "backup" -> if (st.group != null && st.watchesSchedule(ScheduleNotifyMode.Server)) {
                    if (!ScheduleCheck.pull(applicationContext, prefs, ScheduleNotifyMode.Server)) return Result.retry()
                    prefs.setLastLiveCheck(System.currentTimeMillis())
                    return Result.success()
                }
                else -> if (st.group != null && st.watchesSchedule(ScheduleNotifyMode.Server)) {
                    val ready = !ntmt.schedule.data.Nti.owns(st.group) && Push.ready(applicationContext)
                    if (CheckTiming.due(System.currentTimeMillis(), st.lastLiveCheck, ready)) {
                        if (!ready && !ntmt.schedule.data.Nti.owns(st.group) && Push.available(applicationContext)) Push.syncSchedule(true)
                        ChangeWatch.backupCheck(applicationContext)
                    }
                }
            }
            ntmt.schedule.widget.ScheduleWidget.refresh(applicationContext)
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            Result.retry()
        }
    }

    private suspend fun widgetTick(prefs: Prefs, st: PrefState) {
        val now = System.currentTimeMillis()
        if (st.watchesSchedule(ScheduleNotifyMode.Activity) && now - st.lastLiveCheck >= ChangeWatch.GAP_MS) {
            if (ScheduleCheck.pull(applicationContext, prefs, ScheduleNotifyMode.Activity)) {
                prefs.setLastLiveCheck(System.currentTimeMillis())
            }
        }
    }

    private suspend fun timed(prefs: Prefs, st: PrefState) {
        val group = st.group ?: return
        val now = LocalTime.now(NtmtApi.tz)
        val today = NtmtApi.today().toString()
        val needMorning = st.morning && CheckTiming.morning(now, st.morningTime) && st.lastMorning != today
        if (!needMorning) return
        val cached = ScheduleCache.load(applicationContext)
        val map = cached?.second
        if (map == null) return
        val weeks = map[group] ?: return
        val text = NtmtApi.daySummary(group, weeks)
        if (text != null) {
            if (!Notify.show(
                applicationContext,
                2,
                Notify.CH_MORNING,
                "Пары · $group",
                text,
            )) return
        }
        prefs.setLastMorning(today)
    }

    private companion object {
        val morningLock = Mutex()
    }
}
