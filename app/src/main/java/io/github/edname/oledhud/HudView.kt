package io.github.edname.oledhud

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.view.View
import java.text.DecimalFormatSymbols

/** The HUD picture on a black background. In windshield mode it is flipped so that the reflection reads correctly. */
class HudView(c: Context) : View(c) {
    var mode = Mode.DIRECT
    var turned = false
    var level = 100
    var colorArgb = Color.WHITE
    var sizePct = 100
    var posX = 0
    var posY = 0
    var speed: Int? = null
    var hint: String? = null
    var limit: Limit? = null
    /** Keep room for the sign so that the digits do not jump when it appears. */
    var limitSpace = false
    var warning: String? = null
    /** Route guided by OsmAnd; when present, speed is on the left and the turn on the right. */
    var route: Route? = null
    /** The turn as pictures from the car screen; wins over [route]. */
    var card: CarNews.Card? = null
    /** Short message while changing brightness. */
    var toast: String? = null
    var notice: String? = null
    var asleep = false
    var minute = 0L

    private val density = resources.displayMetrics.density
    private val digits = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        textAlign = Paint.Align.CENTER
        fontFeatureSettings = "tnum"
    }
    private val small = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        textAlign = Paint.Align.CENTER
    }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bounds = Rect()
    private val arrows = Arrows()
    private val pictures = Pictures()

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(Color.BLACK)
        if (asleep) return
        val w = width.toFloat()
        val h = height.toFloat()
        canvas.save()
        // The windshield reflection swaps top and bottom (the far edge of the phone is seen at the bottom).
        when (mode) {
            Mode.GLASS -> if (turned) canvas.scale(-1f, 1f, w / 2, h / 2) else canvas.scale(1f, -1f, w / 2, h / 2)
            Mode.DIRECT -> if (turned) canvas.rotate(180f, w / 2, h / 2)
        }

        val k = Brightness.color(level)
        val main = Brightness.dim(colorArgb, k)
        val soft = Brightness.dim(colorArgb, k * 0.6f)

        val r = route
        if (r != null || card != null) drawRoute(canvas, r, w, h, k, main, soft) else drawSpeed(canvas, w, h, k, main, soft)

        small.textAlign = Paint.Align.CENTER
        small.textSize = 16 * density
        warning?.let {
            small.color = Brightness.dim(RED, k)
            canvas.drawText(it, w / 2, 24 * density, small)
        }
        (toast ?: notice)?.let {
            small.color = if (toast != null) main else soft
            canvas.drawText(it, w / 2, h - 12 * density, small)
        }
        canvas.restore()
    }

    /** Left: speed and limit. Right: turn, distance to it and lanes. */
    private fun drawRoute(canvas: Canvas, r: Route?, w: Float, h: Float, k: Float, main: Int, soft: Int) {
        val scale = sizePct / 100f
        val (ox, oy) = Orbit.offset(minute)
        val bw = w * 0.96f
        val bh = h * 0.90f
        canvas.save()
        canvas.translate(w / 2 + (w - bw * scale) / 2 * posX / 100f + ox * 4 * density,
            h / 2 + (h - bh * scale) / 2 * posY / 100f + oy * 4 * density)
        canvas.scale(scale, scale)
        val l = -bw / 2
        val t = -bh / 2

        // Left
        val lw = bw * 0.46f
        digits.textSize = 100f
        digits.textSize = 100f * lw / digits.measureText("188")
        digits.getTextBounds("188", 0, 3, bounds)
        val dh = bounds.height().toFloat()
        val s = speed
        val over = Limits.over(s, limit)
        digits.color = if (s == null) soft else if (over) Brightness.dim(RED, k) else main
        val signR = bh * 0.17f
        val gap = bh * 0.09f
        val top = t + (bh - dh - gap - signR * 2) / 2
        canvas.drawText(s?.toString() ?: "--", l + lw / 2, top + dh, digits)
        val signY = top + dh + gap + signR
        val lim = if (limitSpace && s != null) limit else null
        small.color = soft
        small.textSize = bh * 0.085f
        if (s == null) canvas.drawText(hint ?: "", l + lw / 2, signY, small)
        else canvas.drawText("km/h", l + lw * if (lim != null) 0.28f else 0.5f, signY + small.textSize * 0.35f, small)
        lim?.let { sign(canvas, it, l + lw * 0.68f, signY, signR, k, over) }

        // Right
        val rx = l + bw * 0.52f
        val rw = bw * 0.48f
        val cx = rx + rw / 2
        card?.let { pictures.draw(canvas, it, cx, t, rw, bh, main, k) }
        if (card != null || r == null) {
            canvas.restore()
            return
        }
        val step = r.step
        val metres = step?.metres ?: r.leftMetres
        val near = Distance.near(metres, s)
        // Yellow when close, so that the turn catches the eye by itself.
        val accent = if (colorArgb == YELLOW) Color.WHITE else YELLOW
        val color = if (near) Brightness.dim(accent, k) else main
        val faint = Brightness.dim(colorArgb, k * 0.3f)
        val lanes = step?.lanes.orEmpty().takeIf { it.size > 1 && metres <= LANES_FROM_M }.orEmpty()
        val size = bh * if (lanes.isEmpty()) 0.56f else 0.44f
        val ay = t + size / 2
        val then = r.then
        if (step == null) flag(canvas, cx, ay, size, color)
        else {
            arrows.turn(canvas, step, if (then != null) cx - rw * 0.12f else cx, ay, size, color, faint)
            if (then != null) arrows.turn(canvas, then, cx + rw * 0.33f, ay + size * 0.22f, size * 0.5f, soft, faint)
        }
        var y = t + size + bh * 0.20f
        digits.color = color
        digits.textSize = bh * 0.20f
        canvas.drawText(Distance.text(metres, DecimalFormatSymbols.getInstance().decimalSeparator), cx, y, digits)
        val road = if (step == null) context.getString(R.string.to_destination) else step.road
        if (road.isNotEmpty()) {
            small.color = soft
            small.textSize = bh * 0.075f
            y += bh * 0.105f
            val n = small.breakText(road, true, rw, null)
            canvas.drawText(if (n < road.length) road.take(n - 1).trimEnd() + "…" else road, cx, y, small)
        }
        if (lanes.isNotEmpty()) arrows.lanes(canvas, lanes, cx, t + bh * 0.89f, rw, bh * 0.2f, main, faint)
        canvas.restore()
    }

    /** Finish flag: no more turns before the destination. */
    private fun flag(c: Canvas, cx: Float, cy: Float, size: Float, color: Int) {
        ring.style = Paint.Style.FILL
        ring.color = color
        val u = size / 7
        c.drawRect(cx - 2.6f * u, cy - 3.2f * u, cx - 2.1f * u, cy + 3.4f * u, ring)
        for (i in 0 until 5) for (j in 0 until 4) if ((i + j) % 2 == 0)
            c.drawRect(cx + (i - 2.1f) * u, cy + (j - 3.2f) * u, cx + (i - 1.1f) * u, cy + (j - 2.2f) * u, ring)
    }

    private fun drawSpeed(canvas: Canvas, w: Float, h: Float, k: Float, main: Int, soft: Int) {
        // Always sized for "188", so that the digits do not jump as the speed changes.
        val scale = sizePct / 100f
        digits.textSize = 100f
        digits.getTextBounds("188", 0, 3, bounds)
        val sign = if (limitSpace) bounds.height() * (SIGN + SIGN_GAP) else 0f
        val room = if (limitSpace) 0.94f else 0.80f
        val fit = minOf(h * 0.68f / bounds.height(), w * room / (digits.measureText("188") + sign))
        digits.textSize = 100f * fit * scale
        digits.getTextBounds("188", 0, 3, bounds)
        val digitH = bounds.height().toFloat()
        val blockW = digits.measureText("188")
        small.textSize = digitH * 0.13f
        val blockH = digitH + small.textSize * 1.6f

        val (ox, oy) = Orbit.offset(minute)
        val allW = blockW + if (limitSpace) digitH * (SIGN + SIGN_GAP) else 0f
        val left = (w - allW) / 2 * (1 + posX / 100f) + ox * 4 * density
        val cx = left + blockW / 2
        val top = (h - blockH) / 2 * (1 + posY / 100f) + oy * 4 * density
        val base = top + digitH

        val s = speed
        if (s != null) {
            digits.color = if (Limits.over(s, limit)) Brightness.dim(RED, k) else main
            canvas.drawText(s.toString(), cx, base, digits)
            small.color = soft
            canvas.drawText("km/h", cx, base + small.textSize * 1.4f, small)
        } else {
            digits.color = soft
            canvas.drawText("--", cx, base, digits)
            small.color = soft
            canvas.drawText(hint ?: "", cx, base + small.textSize * 1.4f, small)
        }

        if (limitSpace && s != null) limit?.let {
            sign(canvas, it, left + allW - digitH * SIGN / 2, top + digitH / 2, digitH * SIGN / 2, k, Limits.over(s, it))
        }
    }

    /** Road sign: red ring, black inside. Filled red when speeding. A guessed limit is a thin grey ring. */
    private fun sign(canvas: Canvas, l: Limit, cx: Float, cy: Float, r: Float, k: Float, over: Boolean) {
        val dim = if (l.guessed) k * 0.45f else k
        val thick = r * if (l.guessed) 0.06f else 0.17f
        ring.color = if (l.guessed) Brightness.dim(Color.WHITE, dim) else Brightness.dim(RED, dim)
        ring.strokeWidth = thick
        ring.style = if (over) Paint.Style.FILL_AND_STROKE else Paint.Style.STROKE
        canvas.drawCircle(cx, cy, r - thick / 2, ring)
        val text = l.kmh.toString()
        small.textSize = r * if (text.length > 2) 0.86f else 1.1f
        small.color = Brightness.dim(Color.WHITE, dim)
        small.getTextBounds("0", 0, 1, bounds)
        canvas.drawText(text, cx, cy + bounds.height() / 2f, small)
    }

    private companion object {
        val RED = 0xFFFF5252.toInt()
        val YELLOW = 0xFFFFC400.toInt()
        const val LANES_FROM_M = 2_000
        /** Sign diameter and gap relative to the digit height. */
        const val SIGN = 0.46f
        const val SIGN_GAP = 0.10f
    }
}
