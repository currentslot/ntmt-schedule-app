package ntmt.schedule.widget

import android.content.Context
import android.graphics.*
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import ntmt.schedule.R
import kotlin.math.roundToInt

/** Feather the tree itself, leaving the wallpaper and the widget plate untouched. */
internal class WidgetTree(private val context: Context, widthDp: Int, heightDp: Int) {
    private val metrics = context.resources.displayMetrics
    private val dp = metrics.density
    private val width = (widthDp - 24) * dp
    private val height = heightDp * dp
    // Coordinates in widget_schedule.xml relative to the left edge of the text.
    private val left = width - 70 * dp
    private val top = height - 72 * dp
    private val mask = Path()
    private var y = 8 * dp

    private fun font(sp: Float) = widgetFont(context, sp)

    private fun shade(right: Float, start: Float, end: Float) {
        if (right <= left || end <= top || start >= height - 6 * dp) return
        mask.addRoundRect(-12 * dp, start - top - dp, right - left + 2 * dp, end - top + dp,
            4 * dp, 4 * dp, Path.Direction.CW)
    }

    fun header(title: String, tomorrow: Boolean, subtitle: String?, titleSp: Float) {
        val label = font(titleSp).apply { typeface = Typeface.DEFAULT_BOLD }
        val small = font(11f)
        val h = maxOf(label.fontSpacing, if (tomorrow) small.fontSpacing + 2 * dp else 0f)
        shade(label.measureText(title), y, y + h)
        y += h
        if (subtitle != null) {
            shade(small.measureText(subtitle), y, y + small.fontSpacing)
            y += small.fontSpacing
        }
        y += 4 * dp
    }

    fun empty(text: String) {
        val label = font(12f)
        shade(label.measureText(text), y, y + label.fontSpacing)
    }

    fun lessons(rows: List<WidgetLine>) {
        val subject = font(13f)
        val chip = font(11f)
        val listTop = y
        val lines = mutableListOf<RectF>()
        for ((meta, head, tail) in rows) {
            y += dp
            val offset = if (meta.isEmpty()) 0f else chip.measureText(meta) + 18 * dp
            val h = maxOf(if (head.isEmpty()) 0f else subject.fontSpacing,
                if (meta.isEmpty()) 0f else StaticLayout.Builder.obtain(meta, 0, meta.length, chip,
                    (width - 18 * dp).roundToInt().coerceAtLeast(1)).setIncludePad(false).build().height + 2 * dp)
            if (head.isNotEmpty()) lines += RectF(offset, y, offset + subject.measureText(head), y + h)
            y += h
            if (tail.isNotEmpty()) {
                val layout = StaticLayout.Builder.obtain(tail, 0, tail.length, subject, width.roundToInt())
                    .setIncludePad(false)
                    .setBreakStrategy(Layout.BREAK_STRATEGY_HIGH_QUALITY)
                    .setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NORMAL).build()
                repeat(layout.lineCount) { i ->
                    lines += RectF(0f, y + layout.getLineTop(i), layout.getLineRight(i), y + layout.getLineBottom(i))
                }
                y += layout.height
            }
            y += dp
        }
        // RemoteViews does not report scroll offsets. Cover each line's reachable range.
        val scroll = (y - height).coerceAtLeast(0f)
        for (line in lines) shade(line.right.coerceAtMost(width), maxOf(listTop, line.top - scroll), line.bottom)
    }

    fun bitmap(): Bitmap {
        val image = Bitmap.createBitmap((72 * dp).roundToInt(), (66 * dp).roundToInt(), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(image)
        val tree = requireNotNull(context.getDrawable(R.drawable.new_year_tree))
        val inset = (image.width - image.height * 61f / 58f).roundToInt() / 2
        tree.setBounds(inset, 0, image.width - inset, image.height)
        tree.draw(canvas)
        if (!mask.isEmpty) {
            val fade = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                alpha = 200
                maskFilter = BlurMaskFilter(5f * dp, BlurMaskFilter.Blur.NORMAL)
                xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
            }
            canvas.drawPath(mask, fade)
        }
        return image
    }
}
