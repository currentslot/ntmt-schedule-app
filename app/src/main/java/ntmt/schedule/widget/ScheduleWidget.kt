package ntmt.schedule.widget

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.os.Looper
import android.os.Build
import android.util.SizeF
import kotlin.math.roundToInt
import java.util.concurrent.Executors
import ntmt.schedule.data.PrefState
import ntmt.schedule.data.GroupWeeks
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import java.time.DayOfWeek
import java.time.LocalDate
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import ntmt.schedule.MainActivity
import ntmt.schedule.R
import ntmt.schedule.data.NtmtApi
import ntmt.schedule.data.NewYear
import ntmt.schedule.data.ru
import ntmt.schedule.data.Prefs
import ntmt.schedule.data.ScheduleCache
import ntmt.schedule.notify.ChangeWatch

class CompactScheduleWidget : ScheduleWidget()
class LargeScheduleWidget : ScheduleWidget()

open class ScheduleWidget : AppWidgetProvider() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_SWAP) {
            dispatch(this) {
                runBlocking { Prefs(context).swapGroups() }
                refresh(context)
            }
            return
        }
        super.onReceive(context, intent)
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        dispatch(this) {
            refreshWidgets(context, ids)
            ChangeWatch.onWidgetUpdated(context)
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        manager: AppWidgetManager,
        id: Int,
        newOptions: Bundle,
    ) {
        dispatch(this) { refreshWidgets(context, intArrayOf(id)) }
    }

    companion object {
        const val ACTION_SWAP = "ntmt.schedule.widget.SWAP"
        const val EXTRA_TAB = "open_tab"
        private val SHORT_DAYS = listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс")
        private val rowKeys = mutableMapOf<Int, List<Any?>>()
        private val scheduleLoads = AtomicInteger()

        internal suspend fun <T> whileLoading(context: Context, load: suspend () -> T): T {
            try {
                if (scheduleLoads.incrementAndGet() == 1) {
                    withContext(Dispatchers.IO) { refreshLoading(context) }
                }
                return load()
            } finally {
                if (scheduleLoads.decrementAndGet() == 0) {
                    withContext(NonCancellable + Dispatchers.IO) { refreshLoading(context) }
                }
            }
        }

        private val executor = Executors.newSingleThreadExecutor()

        internal fun dispatch(receiver: BroadcastReceiver? = null, action: () -> Unit) {
            val pending = receiver?.goAsync()
            executor.execute {
                try {
                    action()
                } catch (e: Exception) {
                    android.util.Log.w("ScheduleWidget", "Widget update failed", e)
                } finally {
                    pending?.finish()
                }
            }
        }

        private fun refreshLoading(context: Context) {
            runCatching { refreshWidgets(context, loadingOnly = true) }
        }

        fun refresh(context: Context) {
            val app = context.applicationContext
            if (Looper.myLooper() == Looper.getMainLooper()) dispatch { refreshWidgets(app) }
            else refreshWidgets(app)
        }

        fun refreshAppearance(context: Context) = refresh(context)

        @Synchronized
        private fun refreshWidgets(context: Context, requested: IntArray? = null, loadingOnly: Boolean = false) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = requested ?: listOf(ScheduleWidget::class.java, CompactScheduleWidget::class.java,
                LargeScheduleWidget::class.java).flatMap {
                manager.getAppWidgetIds(ComponentName(context, it)).asList()
            }.toIntArray()
            if (requested == null) rowKeys.keys.retainAll(ids.toSet())
            if (ids.isEmpty()) return
            val st = runBlocking { Prefs(context).state.first() }
            val weeks = st.group?.let { ScheduleCache.load(context)?.second?.get(it) }
            if (loadingOnly && (st.group == null || weeks != null)) return
            for (id in ids) {
                try {
                    render(context, manager, id, st, weeks, !loadingOnly)
                } catch (e: Exception) {
                    android.util.Log.w("ScheduleWidget", "Cannot render widget $id", e)
                }
            }
            if (!loadingOnly) runCatching { WidgetFlip.arm(context, st, weeks) }
        }

        private fun render(
            context: Context,
            manager: AppWidgetManager,
            id: Int,
            st: PrefState,
            weeks: GroupWeeks?,
            rebind: Boolean,
        ) {
            val follow = st.theme != "light" && st.theme != "dark"
            val day = WidgetPalette.resolve(context, false, st.materialYou)
            val dark = WidgetPalette.resolve(context, true, st.materialYou)
            val nightNow = WidgetPalette.night(context, st.theme)
            val views = RemoteViews(context.packageName, R.layout.widget_schedule)
            val open = PendingIntent.getActivity(
                context,
                id,
                Intent(context, MainActivity::class.java).apply {
                    putExtra(EXTRA_TAB, st.widgetOpen)
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            )
            // The list wraps its rows so the unused space below belongs to the clickable body.
            views.setOnClickPendingIntent(R.id.widget_root, open)
            views.setOnClickPendingIntent(R.id.widget_body, open)
            val newYear = NewYear.active(st.newYearEarly)
            views.setViewVisibility(R.id.widget_new_year, if (newYear) View.VISIBLE else View.GONE)
            if (newYear) views.setImageViewBitmap(R.id.widget_snow_cap, ntmt.schedule.ui.SnowDrift(id).bitmap())
            val options = manager.getAppWidgetOptions(id)
            val landscape = context.resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
            val provider = manager.getAppWidgetInfo(id)?.provider?.className
            val fallback = when (provider) {
                CompactScheduleWidget::class.java.name -> 130 to 110
                LargeScheduleWidget::class.java.name -> 280 to 190
                else -> 220 to 120
            }
            fun dimension(key: String, default: Int) = options.getInt(key).takeIf { it > 0 } ?: default
            val w = dimension(if (landscape) AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH else AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, fallback.first)
            val h = dimension(if (landscape) AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT else AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, fallback.second)
            @Suppress("DEPRECATION")
            val sizes = if (Build.VERSION.SDK_INT >= 31) options.getParcelableArrayList<SizeF>(AppWidgetManager.OPTION_APPWIDGET_SIZES) else null
            val exact = sizes?.filter { it.width > 0 && it.height > 0 }?.minByOrNull {
                kotlin.math.abs(it.width - w) + kotlin.math.abs(it.height - h)
            }
            val widthDp = (exact?.width?.roundToInt() ?: w).coerceIn(80, 2048)
            val heightDp = (exact?.height?.roundToInt() ?: h).coerceIn(40, 2048)
            val scale = context.resources.configuration.fontScale.coerceAtLeast(1f)
            val layout = WidgetSizing(widthDp, heightDp, scale)
            val showHeader = st.widgetHeader && layout.headerFits
            val treeFits = newYear && layout.treeFits
            views.setViewVisibility(R.id.widget_new_year_tree, if (treeFits) View.VISIBLE else View.GONE)
            val shade = st.widgetAlpha.coerceIn(10, 100)
            views.applyTone(R.id.widget_plate, "setColorFilter", day.bg, dark.bg, follow, nightNow)
            views.setInt(R.id.widget_plate, "setImageAlpha", shade * 255 / 100)
            views.applyTone(R.id.widget_title, "setTextColor", day.fg, dark.fg, follow, nightNow)
            views.applyTone(R.id.widget_tomorrow, "setTextColor", day.fg, dark.fg, follow, nightNow)
            views.applyTone(R.id.widget_sub, "setTextColor", day.muted, dark.muted, follow, nightNow)
            views.applyTone(R.id.widget_empty_text, "setTextColor", day.muted, dark.muted, follow, nightNow)
            views.applyTone(R.id.widget_swap, "setColorFilter", day.fg, dark.fg, follow, nightNow)
            val titleSp = layout.titleSp
            views.setTextViewTextSize(R.id.widget_title, android.util.TypedValue.COMPLEX_UNIT_SP, titleSp)
            val visibleDate = if (st.group != null && weeks != null) NtmtApi.shownDate(st.group, weeks, st.showTomorrow) else null
            val rowKey = listOf(st.group, visibleDate, weeks, st.widgetTime, st.widgetShowTime,
                st.widgetNumber, st.widgetRoom, widthDp, scale, day, dark, follow, nightNow, shade)
            val rowsChanged = rowKeys[id] != rowKey
            if (rebind) {
                views.setPendingIntentTemplate(R.id.widget_list, open)
                val service = Intent(context, ScheduleWidgetService::class.java).apply {
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                    putExtra("widthDp", widthDp)
                    data = Uri.parse("ntmt://widget/$id/$widthDp/$scale/$nightNow/$follow/${day.hashCode()}/${dark.hashCode()}")
                }
                views.setRemoteAdapter(R.id.widget_list, service)
                views.setEmptyView(R.id.widget_list, R.id.widget_empty)
            }

            val group = st.group
            val byDate = ntmt.schedule.data.Nti.owns(group) && weeks?.firstOrNull()?.keys?.any {
                it.firstOrNull()?.isDigit() == true
            } == true
            val loading = group != null && weeks == null && scheduleLoads.get() > 0
            views.setViewVisibility(R.id.widget_loading, if (loading) View.VISIBLE else View.GONE)
            if (loading) views.applyLoadingTone(day, dark, shade, follow, nightNow)
            if (group == null || weeks == null) {
                views.setTextViewText(R.id.widget_title, group ?: context.getString(R.string.widget_name))
                views.setTextViewText(R.id.widget_empty_text, if (group == null) "Выберите группу" else "Нет данных")
                views.setViewVisibility(R.id.widget_empty_text, if (loading) View.GONE else View.VISIBLE)
                views.setViewVisibility(R.id.widget_sub, View.GONE)
                views.setViewVisibility(R.id.widget_list, View.GONE)
                views.setViewVisibility(R.id.widget_empty, View.VISIBLE)
                views.setViewVisibility(R.id.widget_tomorrow, View.GONE)
            } else {
                val date = NtmtApi.shownDate(group, weeks, st.showTomorrow)
                val tomorrow = date != NtmtApi.today()
                views.setTextViewText(R.id.widget_title, ntmt.schedule.data.Nti.label(group))
                if (tomorrow) {
                    views.setViewVisibility(R.id.widget_tomorrow, View.VISIBLE)
                    // На следующей неделе (пустое воскресенье пропущено) в пилюле название дня
                    views.setTextViewText(R.id.widget_tomorrow, when {
                        layout.compact -> SHORT_DAYS[date.dayOfWeek.value - 1]
                        NtmtApi.nextWeek(date) -> date.dayOfWeek.ru()
                        else -> "Завтра"
                    })
                    val dayPill = day.pillTone(shade)
                    val nightPill = dark.pillTone(shade)
                    views.applyChip(R.id.widget_tomorrow, dayPill, nightPill, follow, nightNow, day.dynamic || dark.dynamic)
                    val dayFg = if (WidgetPalette.contrast(dayPill, day.fg) >= 3.0) day.fg else day.bg
                    val nightFg = if (WidgetPalette.contrast(nightPill, dark.fg) >= 3.0) dark.fg else dark.bg
                    views.applyTone(R.id.widget_tomorrow, "setTextColor", dayFg, nightFg, follow, nightNow)
                } else {
                    views.setViewVisibility(R.id.widget_tomorrow, View.GONE)
                }
                if (showHeader) {
                    views.setViewVisibility(R.id.widget_sub, View.VISIBLE)
                    views.setTextViewText(R.id.widget_sub, subtitle(date, byDate))
                } else {
                    views.setViewVisibility(R.id.widget_sub, View.GONE)
                }
                views.setViewVisibility(R.id.widget_empty_text, View.GONE)
                views.setViewVisibility(R.id.widget_empty, View.GONE)
                views.setViewVisibility(R.id.widget_list, View.VISIBLE)
            }
            val swap = PendingIntent.getBroadcast(
                context,
                id,
                Intent(context, ScheduleWidget::class.java).apply { action = ACTION_SWAP },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            if (st.group2 != null && group != null) {
                views.setViewVisibility(R.id.widget_swap, View.VISIBLE)
                views.setOnClickPendingIntent(R.id.widget_title_btn, swap)
            } else {
                views.setViewVisibility(R.id.widget_swap, View.GONE)
                views.setOnClickPendingIntent(R.id.widget_title_btn, open)
            }
            if (treeFits) {
                val tree = WidgetTree(context, widthDp, heightDp)
                val title = group?.let(ntmt.schedule.data.Nti::label) ?: context.getString(R.string.widget_name)
                if (group == null || weeks == null) {
                    tree.header(title, false, null, titleSp)
                    if (!loading) tree.empty(if (group == null) "Выберите группу" else "Нет данных")
                } else {
                    val date = NtmtApi.shownDate(group, weeks, st.showTomorrow)
                    tree.header(title, date != NtmtApi.today(), if (showHeader) subtitle(date, byDate) else null, titleSp)
                    tree.lessons(WidgetLines(context, widthDp).pairRows(group, weeks, st))
                }
                views.setImageViewBitmap(R.id.widget_new_year_tree, tree.bitmap())
            }
            if (rebind) manager.updateAppWidget(id, views)
            else manager.partiallyUpdateAppWidget(id, views)
            if (rebind && rowsChanged) {
                manager.notifyAppWidgetViewDataChanged(id, R.id.widget_list)
                rowKeys[id] = rowKey
            }
        }

        private fun subtitle(date: LocalDate, byDate: Boolean): String {
            val day = when (date.dayOfWeek) {
                DayOfWeek.MONDAY -> "Понедельник"
                DayOfWeek.TUESDAY -> "Вторник"
                DayOfWeek.WEDNESDAY -> "Среда"
                DayOfWeek.THURSDAY -> "Четверг"
                DayOfWeek.FRIDAY -> "Пятница"
                DayOfWeek.SATURDAY -> "Суббота"
                else -> "Воскресенье"
            }
            val week = if (NtmtApi.isNumerator(date)) "Числитель" else "Знаменатель"
            val month = listOf("Января", "Февраля", "Марта", "Апреля", "Мая", "Июня", "Июля", "Августа", "Сентября", "Октября", "Ноября", "Декабря")[date.monthValue - 1]
            return "$day • ${date.dayOfMonth} $month" + if (byDate) "" else " • $week"
        }
    }
}
