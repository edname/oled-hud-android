package io.github.edname.oledhud

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrixColorFilter
import android.graphics.LightingColorFilter
import android.graphics.Paint
import android.graphics.RectF
import android.util.Base64

/** Draws the turn from pictures ([CarNews.Card]). They come over the network, so their size is checked before decoding. */
class Pictures {
    private companion object {
        const val MAX_PX = 512
        /** Enlarged edges are sharpened so that they do not look blurry. */
        const val GAIN = 1.5f
        const val CUT = 0.22f
    }

    private val cache = HashMap<String, Bitmap?>()
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val plain = Paint(Paint.FILTER_BITMAP_FLAG)
    private val frame = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val to = RectF()
    private var tint = 0

    private fun picture(s: String): Bitmap? {
        if (cache.size > 12 && s !in cache) cache.clear()
        return cache.getOrPut(s) { decode(s) }
    }

    private fun decode(s: String): Bitmap? = try {
        val b = Base64.decode(s, Base64.DEFAULT)
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(b, 0, b.size, o)
        if (o.outWidth !in 1..MAX_PX || o.outHeight !in 1..MAX_PX) null
        else BitmapFactory.decodeByteArray(b, 0, b.size, BitmapFactory.Options().apply { inScaled = false })
    } catch (_: IllegalArgumentException) { null }

    /** [cx]: middle of the right half, [t]: top, [w]×[h]: room, [k]: brightness. */
    fun draw(c: Canvas, card: CarNews.Card, cx: Float, t: Float, w: Float, h: Float, color: Int, k: Float) {
        val arrow = card.arrow?.let(::picture)
        val dist = card.dist?.let(::picture)
        val street = card.street?.let(::picture)
        val icon = card.alertIcon?.let(::picture)
        val text = card.alertText?.let(::picture)
        if (color != tint) {
            tint = color
            fun row(v: Int, i: Int) = FloatArray(5).also { it[i] = GAIN * v / 255f; it[4] = -CUT * v }
            paint.colorFilter = ColorMatrixColorFilter(row(Color.red(color), 0) + row(Color.green(color), 1) + row(Color.blue(color), 2) + floatArrayOf(0f, 0f, 0f, 1f, 0f))
        }
        val turn = arrow != null && dist != null
        val alert = icon != null && text != null
        // The alert takes the place of the street and the arrow shrinks; without a turn it gets the whole half.
        if (arrow != null && dist != null) {
            put(c, arrow, cx, t, w, h * if (alert) 0.38f else 0.54f)
            put(c, dist, cx, t + h * if (alert) 0.385f else 0.55f, w, h * if (alert) 0.22f else 0.28f)
            if (street != null && !alert) put(c, street, cx, t + h * 0.85f, w, minOf(h * 0.15f, street.height * h * 0.0032f))
        }
        if (icon != null && text != null) alert(c, icon, text, cx - w / 2, t + h * if (turn) 0.64f else 0.25f, w, h * if (turn) 0.34f else 0.45f, k)
    }

    private fun alert(c: Canvas, icon: Bitmap, text: Bitmap, l: Float, t: Float, w: Float, h: Float, k: Float) {
        val pad = h * 0.10f
        frame.color = Brightness.dim(0xFFFFC400.toInt(), k)
        frame.strokeWidth = h * 0.035f
        to.set(l + frame.strokeWidth, t, l + w - frame.strokeWidth, t + h)
        c.drawRoundRect(to, h * 0.16f, h * 0.16f, frame)
        // The icon keeps its own colours, only the brightness changes.
        val v = (255 * k).toInt().coerceIn(0, 255)
        plain.colorFilter = LightingColorFilter(Color.rgb(v, v, v), 0)
        val s = h - 2 * pad
        put(c, icon, l + pad * 1.6f + s / 2, t + pad, s, s, plain)
        val x = l + pad * 2.6f + s
        val room = l + w - pad * 1.6f - x
        val th = minOf(s, text.height * room / text.width)
        put(c, text, x + room / 2, t + (h - th) / 2, room, th)
    }

    private fun put(c: Canvas, b: Bitmap, cx: Float, top: Float, w: Float, h: Float, p: Paint = paint) {
        val z = minOf(w / b.width, h / b.height)
        val y = top + (h - b.height * z) / 2
        to.set(cx - b.width * z / 2, y, cx + b.width * z / 2, y + b.height * z)
        c.drawBitmap(b, null, to, p)
    }
}
