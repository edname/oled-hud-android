package io.github.edname.oledhud

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import kotlin.math.cos
import kotlin.math.sin

/** Turn arrows and lanes, drawn in a square of side "size" centred at (cx, cy). */
class Arrows {
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        textAlign = Paint.Align.CENTER
    }
    private val path = Path()
    private val box = RectF()

    private fun dx(a: Float) = sin(Math.toRadians(a.toDouble())).toFloat()
    private fun dy(a: Float) = -cos(Math.toRadians(a.toDouble())).toFloat()

    private fun head(c: Canvas, x: Float, y: Float, a: Float, r: Float, color: Int) {
        fill.color = color
        path.rewind()
        path.moveTo(x + dx(a) * r, y + dy(a) * r)
        path.lineTo(x + dx(a + 125) * r, y + dy(a + 125) * r)
        path.lineTo(x + dx(a - 125) * r, y + dy(a - 125) * r)
        path.close()
        c.drawPath(path, fill)
    }

    fun turn(c: Canvas, s: Step, cx: Float, cy: Float, size: Float, color: Int, soft: Int) =
        if (s.turn.round) roundabout(c, s, cx, cy, size, color, soft) else arrow(c, s.turn, cx, cy, size, color, soft)

    fun arrow(c: Canvas, t: Turn, cx: Float, cy: Float, size: Float, color: Int, soft: Int) {
        val h = size / 2
        val w = size * 0.13f
        line.strokeWidth = w
        line.strokeCap = Paint.Cap.BUTT
        when (t) {
            Turn.U_LEFT, Turn.U_RIGHT -> {
                val k = if (t == Turn.U_LEFT) -1 else 1
                val r = size * 0.21f
                line.color = color
                path.rewind()
                path.moveTo(cx - k * r, cy + h)
                path.lineTo(cx - k * r, cy - h * 0.35f)
                box.set(cx - r, cy - h * 0.35f - r, cx + r, cy - h * 0.35f + r)
                path.arcTo(box, if (k > 0) 180f else 0f, k * 180f)
                path.lineTo(cx + k * r, cy + h * 0.25f)
                c.drawPath(path, line)
                head(c, cx + k * r, cy + h * 0.35f, 180f, size * 0.22f, color)
            }
            Turn.OFF_ROUTE -> {
                text.color = color
                text.textSize = size
                c.drawText("?", cx, cy + size * 0.36f, text)
            }
            else -> {
                // The bend is shifted so that the arrow fits in the square
                val side = dx(t.angle)
                val x = cx - side * h * 0.5f
                val sharp = t == Turn.SHARP_LEFT || t == Turn.SHARP_RIGHT
                val y = cy + if (t == Turn.STRAIGHT) 0f else if (sharp) -h * 0.8f else h * (0.05f - 0.25f * dy(t.angle)).coerceAtMost(0.2f)
                val len = h * if (sharp) 1.45f else 0.95f
                if (t == Turn.KEEP_LEFT || t == Turn.KEEP_RIGHT) {
                    // The road straight ahead that is being left
                    line.color = soft
                    c.drawLine(x, y, x, cy - h * 0.9f, line)
                }
                line.color = color
                path.rewind()
                path.moveTo(x, cy + h)
                path.lineTo(x, y)
                path.lineTo(x + dx(t.angle) * len * 0.7f, y + dy(t.angle) * len * 0.7f)
                c.drawPath(path, line)
                head(c, x + dx(t.angle) * len * 0.72f, y + dy(t.angle) * len * 0.72f, t.angle, size * 0.22f, color)
            }
        }
    }

    /** Roundabout: the part to drive is brighter, the exit number is inside. */
    private fun roundabout(c: Canvas, s: Step, cx: Float, cy: Float, size: Float, color: Int, soft: Int) {
        val r = size * 0.24f
        val w = size * 0.10f
        val k = if (s.turn == Turn.ROUNDABOUT) 1 else -1 // 1: driven anticlockwise
        line.strokeWidth = w
        line.strokeCap = Paint.Cap.BUTT
        box.set(cx - r, cy - r, cx + r, cy + r)
        line.color = soft
        c.drawOval(box, line)
        line.color = color
        c.drawLine(cx, cy + size / 2, cx, cy + r - w / 2, line)
        // On the canvas 90° is the bottom (entry) and angles grow clockwise
        var sweep = (s.angle - 180f) % 360
        if (k > 0) { while (sweep >= 0) sweep -= 360 } else while (sweep <= 0) sweep += 360
        c.drawArc(box, 90f, sweep, false, line)
        val a = s.angle
        c.drawLine(cx + dx(a) * r, cy + dy(a) * r, cx + dx(a) * size * 0.36f, cy + dy(a) * size * 0.36f, line)
        head(c, cx + dx(a) * size * 0.37f, cy + dy(a) * size * 0.37f, a, size * 0.15f, color)
        if (s.exit > 0) {
            text.color = color
            text.textSize = r * 1.05f
            c.drawText(s.exit.toString(), cx, cy + text.textSize * 0.36f, text)
        }
    }

    /** Lanes from left to right; usable ones are bright, the others faint. */
    fun lanes(c: Canvas, l: List<Lane>, cx: Float, cy: Float, width: Float, height: Float, color: Int, soft: Int) {
        val step = minOf(height * 0.95f, width / l.size)
        val size = step * 0.86f
        var x = cx - step * (l.size - 1) / 2
        for (lane in l) {
            if (lane.use) for (t in lane.turns.drop(1)) arrow(c, t, x, cy, size, soft, soft)
            if (lane.use) arrow(c, lane.turns[0], x, cy, size, color, color)
            else for (t in lane.turns.reversed()) arrow(c, t, x, cy, size, soft, soft)
            x += step
        }
    }
}
