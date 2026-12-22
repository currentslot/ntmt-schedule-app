package ntmt.schedule.widget

import android.content.Intent
import android.text.TextPaint
import android.util.TypedValue
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import ntmt.schedule.R
import ntmt.schedule.data.NtmtApi
import ntmt.schedule.data.ru
import ntmt.schedule.data.Prefs
import ntmt.schedule.data.PrefState
import ntmt.schedule.data.ScheduleCache

class ScheduleWidgetService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory = Factory(applicationContext, intent)

    private class Factory(
        private val context: android.content.Context,
        private val intent: Intent,
    ) : RemoteViewsFactory {
        private var rows: List<WidgetLine> = emptyList()
        private var day: WidgetPalette = WidgetPalette.of(false)
        private var night: WidgetPalette = WidgetPalette.of(true)
        private var follow = true
        private var nightNow = false
        private var widthDp: Int = 220
        private var alpha: Int = 100

        override fun onCreate() = load()
        override fun onDataSetChanged() = load()
        override fun onDestroy() {
            rows = emptyList()
        }

        override fun getCount(): Int = rows.size

        override fun getViewAt(position: Int): RemoteViews {
            val line = rows.getOrElse(position) { WidgetLine("", "", "Сегодня пар нет") }
            val views = RemoteViews(context.packageName, R.layout.widget_pair)
            val dayPill = day.pillTone(alpha)
            val nightPill = night.pillTone(alpha)
            val dayFg = chipFg(day, dayPill)
            val nightFg = chipFg(night, nightPill)
            views.applyTone(R.id.pair_title, "setTextColor", day.fg, night.fg, follow, nightNow)
            views.applyTone(R.id.pair_more, "setTextColor", day.fg, night.fg, follow, nightNow)
            views.applyTone(R.id.pair_chip, "setTextColor", dayFg, nightFg, follow, nightNow)
            views.setViewVisibility(R.id.pair_more, android.view.View.GONE)
            if (line.meta.isBlank()) {
                views.setViewVisibility(R.id.pair_chip, android.view.View.GONE)
                views.setViewVisibility(R.id.pair_title, android.view.View.GONE)
                views.setTextViewText(R.id.pair_more, line.tail)
                views.setViewVisibility(R.id.pair_more, android.view.View.VISIBLE)
            } else {
                views.setViewVisibility(R.id.pair_chip, android.view.View.VISIBLE)
                views.setTextViewText(R.id.pair_chip, line.meta)
                views.applyChip(R.id.pair_chip, dayPill, nightPill, follow, nightNow, day.dynamic || night.dynamic)
                val (_, head, tail) = line
                if (head.isEmpty()) {
                    views.setViewVisibility(R.id.pair_title, android.view.View.GONE)
                    views.setTextViewText(R.id.pair_more, tail)
                    views.setViewVisibility(R.id.pair_more, android.view.View.VISIBLE)
                } else {
                    views.setViewVisibility(R.id.pair_title, android.view.View.VISIBLE)
                    views.setTextViewText(R.id.pair_title, head)
                    if (tail.isEmpty()) {
                        views.setViewVisibility(R.id.pair_more, android.view.View.GONE)
                    } else {
                        views.setTextViewText(R.id.pair_more, tail)
                        views.setViewVisibility(R.id.pair_more, android.view.View.VISIBLE)
                    }
                }
            }
            views.setOnClickFillInIntent(R.id.pair_root, Intent())
            return views
        }

        override fun getLoadingView(): RemoteViews? = null
        override fun getViewTypeCount(): Int = 1
        override fun getItemId(position: Int): Long = position.toLong()
        override fun hasStableIds(): Boolean = true

        private fun load() {
            rows = runBlocking {
                val st = Prefs(context).state.first()
                follow = st.theme != "light" && st.theme != "dark"
                nightNow = WidgetPalette.night(context, st.theme)
                day = WidgetPalette.resolve(context, false, st.materialYou)
                night = WidgetPalette.resolve(context, true, st.materialYou)
                alpha = st.widgetAlpha
                widthDp = intent.getIntExtra("widthDp", 220).coerceAtLeast(80)
                val group = st.group
                val weeks = group?.let { ScheduleCache.load(context)?.second?.get(it) }
                if (group == null || weeks == null) emptyList()
                else WidgetLines(context, widthDp).pairRows(group, weeks, st)
            }
        }

        private fun chipFg(palette: WidgetPalette, pill: Int): Int {
            return if (WidgetPalette.contrast(pill, palette.fg) >= 3.0) palette.fg else palette.bg
        }
    }
}

internal data class WidgetLine(val meta: String, val head: String, val tail: String)

internal class WidgetLines(private val context: android.content.Context, private val widthDp: Int) {
    fun pairRows(group: String, weeks: ntmt.schedule.data.GroupWeeks, st: PrefState): List<WidgetLine> {
        val date = NtmtApi.shownDate(group, weeks, st.showTomorrow)
        val slots = NtmtApi.slotsFor(weeks, date)
        val ordered = NtmtApi.ordered(slots)
        if (ordered.isEmpty()) return listOf(WidgetLine("", "", when {
            date == NtmtApi.today() -> "Сегодня пар нет"
            NtmtApi.nextWeek(date) -> "${date.dayOfWeek.ru()}: пар нет"
            else -> "Завтра пар нет"
        }))
        return ordered.flatMapIndexed { index, (key, lessons) ->
            val n = if (ntmt.schedule.data.Nti.owns(group)) ntmt.schedule.data.Nti.pairNumber(key, index).toString()
                else NtmtApi.PAIRS.indexOf(key).let { if (it < 0) "" else "${it + 1}" }
            val range = NtmtApi.pairRanges(group, key).firstOrNull()
            val time = when {
                !st.widgetShowTime -> ""
                    range == null -> if (ntmt.schedule.data.Nti.owns(group)) ntmt.schedule.data.Nti.time(key) else ""
                st.widgetTime == "start" -> range.first
                else -> "${range.first}–${range.second}"
            }
            val items = if (lessons.isEmpty()) listOf(null) else lessons
            items.map { lesson ->
                val room = clean(lesson?.a)
                val title = clean(lesson?.n) ?: "Занятие"
                val parts = buildList {
                    if (st.widgetNumber && n.isNotEmpty()) add(n)
                    if (time.isNotEmpty()) add(time)
                    if (st.widgetRoom && room != null) add(room)
                }
                val meta = parts.joinToString(" • ")
                val (head, tail) = if (meta.isBlank()) "" to title else splitTitle(title, meta)
                WidgetLine(meta, head, tail)
            }
        }
    }

    private fun splitTitle(title: String, meta: String): Pair<String, String> {
        val dm = context.resources.displayMetrics
        val titlePaint = widgetFont(context, 13f)
        val chipPaint = widgetFont(context, 11f)
        val content = (widthDp - 24) * dm.density
        val chipW = chipPaint.measureText(meta) + 12f * dm.density + 6f * dm.density
        val avail = content - chipW - 3f * dm.density
        return WidgetWrap.split(title, avail, 24f * dm.density) { titlePaint.measureText(it) }
    }

    private fun clean(v: String?): String? {
        val s = v?.trim().orEmpty()
        if (s.isEmpty() || s.equals("null", true) || s == "-" || s == "—") return null
        return s
    }
}

internal fun widgetFont(context: android.content.Context, sp: Float) = TextPaint(TextPaint.ANTI_ALIAS_FLAG).apply {
    textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, context.resources.displayMetrics)
}
