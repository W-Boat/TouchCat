package io.github.wboat.touchcat.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.os.SystemClock
import kotlin.math.ceil

/** The origin is the tip of the arrow. Coordinates are in surface pixels, independent of pet zoom. */
internal class TouchPointer(private val dp: Float) {
    enum class Source { TOUCH, CONTROL, ESTIMATE }
    private val images = arrayOfNulls<Bitmap>(Source.entries.size)
    private var x = 0f
    private var y = 0f
    private var expires = 0L
    private var source = Source.TOUCH
    val image get() = images[source.ordinal] ?: bitmap(source).also { images[source.ordinal] = it }
    val left get() = x - 2 * dp
    val top get() = y - 2 * dp
    val visible get() = SystemClock.uptimeMillis() < expires

    fun point(px: Float, py: Float, kind: Source = Source.TOUCH, held: Boolean = false) {
        x = px
        y = py
        source = kind
        expires = if (held) Long.MAX_VALUE else SystemClock.uptimeMillis() + LINGER_MS
    }

    fun clear() { expires = 0 }

    fun draw(canvas: Canvas) {
        if (visible) canvas.drawBitmap(image, left, top, null)
    }

    private fun bitmap(kind: Source): Bitmap {
        val result = Bitmap.createBitmap(ceil(22 * dp).toInt(), ceil(29 * dp).toInt(), Bitmap.Config.ARGB_8888)
        result.density = Bitmap.DENSITY_NONE
        val canvas = Canvas(result)
        canvas.scale(dp, dp)
        val arrow = Path().apply {
            moveTo(2f, 2f)
            lineTo(3.1f, 22.5f)
            lineTo(8.5f, 17.9f)
            lineTo(12.5f, 26.6f)
            lineTo(16.6f, 24.7f)
            lineTo(12.6f, 16.1f)
            lineTo(20f, 15.6f)
            close()
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            strokeJoin = Paint.Join.ROUND
            style = Paint.Style.STROKE
            strokeWidth = 3.2f
            color = if (kind == Source.TOUCH) 0xffffffff.toInt() else 0xff14212d.toInt()
        }
        canvas.drawPath(arrow, paint)
        paint.style = Paint.Style.FILL
        paint.color = when (kind) {
            Source.TOUCH -> 0xff14212d.toInt()
            Source.CONTROL -> 0xffffffff.toInt()
            Source.ESTIMATE -> 0xffffc442.toInt()
        }
        canvas.drawPath(arrow, paint)
        return result
    }

    companion object { const val LINGER_MS = 1150L }
}
