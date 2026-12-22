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
        if (color != tint) {
            tint = color
            fun row(v: Int, i: Int) = FloatArray(5).also { it[i] = GAIN * v / 255f; it[4] = -CUT * v }
            paint.colorFilter = ColorMatrixColorFilter(row(Color.red(color), 0) + row(Color.green(color), 1) + row(Color.blue(color), 2) + floatArrayOf(0f, 0f, 0f, 1f, 0f))
        }
        if (icon != null) {
            // The icon keeps its own colours, only the brightness changes. No text: Waze says what it means.
            val v = (255 * k).toInt().coerceIn(0, 255)
            plain.colorFilter = LightingColorFilter(Color.rgb(v, v, v), 0)
        }
        if (arrow == null || dist == null) {
            if (icon != null) put(c, icon, cx, t + h * 0.12f, w, h * 0.76f, plain)
        } else if (icon == null) {
            put(c, arrow, cx, t, w, h * 0.54f)
            put(c, dist, cx, t + h * 0.55f, w, h * 0.28f)
            if (street != null) put(c, street, cx, t + h * 0.85f, w, minOf(h * 0.15f, street.height * h * 0.0032f))
        } else if (arrow.width > arrow.height * 2) {
            // Lanes are wide, so the icon goes below them.
            put(c, arrow, cx, t, w, h * 0.18f)
            put(c, icon, cx, t + h * 0.22f, w, h * 0.46f, plain)
            put(c, dist, cx, t + h * 0.73f, w, h * 0.25f)
        } else {
            put(c, arrow, cx - w * 0.26f, t + h * 0.02f, w * 0.46f, h * 0.54f)
            put(c, icon, cx + w * 0.25f, t + h * 0.02f, w * 0.48f, h * 0.58f, plain)
            put(c, dist, cx, t + h * 0.68f, w, h * 0.28f)
        }
    }

    private fun put(c: Canvas, b: Bitmap, cx: Float, top: Float, w: Float, h: Float, p: Paint = paint) {
        val z = minOf(w / b.width, h / b.height)
        val y = top + (h - b.height * z) / 2
        to.set(cx - b.width * z / 2, y, cx + b.width * z / 2, y + b.height * z)
        c.drawBitmap(b, null, to, p)
    }
}
