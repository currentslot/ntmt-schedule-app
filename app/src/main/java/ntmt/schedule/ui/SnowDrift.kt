package ntmt.schedule.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import kotlin.random.Random

/** Shape generated once per surface and size. Coordinates are fractions of the top edge. */
internal class SnowDrift(seed: Int) {
    private val path = Path()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    init {
        val random = Random(seed)
        // A single closed profile. Shared horizontal tangents keep the joins smooth.
        val count = random.nextInt(10, 17)
        val heights = FloatArray(count + 1) { 0.39f + random.nextFloat() * 0.47f }
        heights[random.nextInt(1, count / 2)] = 0.36f
        heights[random.nextInt(count / 2, count)] = 0.87f
        path.moveTo(0f, -0.15f)
        path.lineTo(1f, -0.15f)
        path.lineTo(1f, 0.21f)
        var right = 1f
        for (i in count downTo 1) {
            val left = if (i == 1) 0f else (i - 1 + random.nextFloat() * 0.56f - 0.28f) / count
            val handle = (right - left) * 0.42f
            val from = if (i == count) 0.21f else heights[i]
            val to = if (i == 1) 0.21f else heights[i - 1]
            path.cubicTo(right - handle, from, left + handle, to, left, to)
            right = left
        }
        path.close()
    }

    fun draw(canvas: Canvas, width: Float, height: Float) {
        canvas.save()
        canvas.clipRect(0f, 0f, width, height)
        canvas.scale(width, height)
        fun layer(offset: Float, color: Int) {
            canvas.save()
            canvas.translate(0f, offset)
            paint.color = color
            canvas.drawPath(path, paint)
            canvas.restore()
        }
        layer(0.12f, 0x996A9DB0.toInt())
        layer(0.06f, 0xFFBDDFEF.toInt())
        layer(-0.09f, 0xFFF7FDFF.toInt())
        canvas.restore()
    }

    fun bitmap(): Bitmap = Bitmap.createBitmap(640, 24, Bitmap.Config.ARGB_8888).also {
        val canvas = Canvas(it)
        val width = it.width.toFloat()
        val height = it.height.toFloat()
        draw(canvas, width, height)

        // Feather all three layers together in the bitmap, independent of launcher clipping.
        val ends = Path().apply {
            moveTo(0f, 0f)
            cubicTo(width * 0.025f, 0f, width * 0.04f, height, width * 0.07f, height)
            lineTo(0f, height)
            close()
        }
        val erase = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
        }
        canvas.drawPath(ends, erase)
        canvas.scale(-1f, 1f, width / 2f, 0f)
        canvas.drawPath(ends, erase)
    }
}
