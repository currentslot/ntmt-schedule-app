package ntmt.schedule.notify

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import ntmt.schedule.data.Catalog
import ntmt.schedule.data.GroupWeeks
import ntmt.schedule.data.NtmtApi
import ntmt.schedule.data.Prefs
import ntmt.schedule.data.ScheduleCache
import ntmt.schedule.data.ScheduleNotifyMode
import ntmt.schedule.widget.ScheduleWidget

object ScheduleCheck {
    private val refreshLock = Mutex()

    suspend fun pull(ctx: Context, prefs: Prefs, mode: ScheduleNotifyMode): Boolean = try {
        refresh(ctx, prefs, mode)
        true
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        false
    }

    suspend fun refresh(
        ctx: Context,
        prefs: Prefs,
        mode: ScheduleNotifyMode? = null,
    ): Pair<Catalog, Map<String, GroupWeeks>>? = ScheduleWidget.whileLoading(ctx) {
        withContext(Dispatchers.IO) {
            // Сравнение и сохранение идут последовательно для экрана, пуша и виджета.
            refreshLock.withLock {
                val before = prefs.state.first()
                if (mode != null && (!before.watchesSchedule(mode) || before.group == null)) return@withLock null

                val cached = ScheduleCache.load(ctx)
                val loaded = NtmtApi.load(cached, before.group, mode == null)
                val (catalog, groups) = loaded
                val current = prefs.state.first()
                if (mode != null && !current.watchesSchedule(mode)) return@withLock null
                val previous = cached?.first
                if (previous == null || previous.stamp != catalog.stamp || previous.semesterId != catalog.semesterId) {
                    ScheduleCache.save(ctx, catalog, groups)
                    val group = current.group
                    if (cached != null && current.notify && group != null && before.group == group) {
                        notificationText(group, cached, loaded)?.let { text ->
                            Notify.show(ctx, 1, Notify.CH_CHANGE, "Расписание $group", text)
                        }
                    }
                    if (group != null && cached?.second?.get(group) != groups[group]) ScheduleWidget.refresh(ctx)
                }
                loaded
            }
        }
    }

    internal fun notificationText(
        group: String,
        cached: Pair<Catalog, Map<String, GroupWeeks>>,
        loaded: Pair<Catalog, Map<String, GroupWeeks>>,
    ): String? {
        val (previous, oldGroups) = cached
        val (catalog, groups) = loaded
        val oldWeeks = oldGroups[group]
        val newWeeks = groups[group]
        val includeSubgroup = NtmtApi.hasSubgroupData(previous.hash)
        val groupChanged = oldWeeks?.let { NtmtApi.snapshot(it, includeSubgroup) } !=
            newWeeks?.let { NtmtApi.snapshot(it, includeSubgroup) }
        if (!groupChanged) return null

        val sameTime = previous.updated(group) == catalog.updated(group)
        if (sameTime && oldWeeks != null && newWeeks != null) {
            return "Появились изменения в расписании у вашей группы"
        }

        val text = when {
            newWeeks == null -> "Расписание группы исчезло с сайта."
            oldWeeks == null -> "Расписание группы появилось на сайте."
            else -> "Обнаружены изменения в парах."
        }
        val date = if (sameTime) {
            "Время обновления на сайте прежнее."
        } else {
            "Обновлено на сайте ${NtmtApi.formatUpdate(catalog.updated(group))}."
        }
        return "$text $date"
    }
}
