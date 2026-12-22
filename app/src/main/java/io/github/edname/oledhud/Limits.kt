package io.github.edname.oledhud

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

/** Speed limit. [guessed]: not in the map, guessed from the road type. */
data class Limit(val kmh: Int, val guessed: Boolean = false)

/** Local time for conditional limits. [day] 1 is Monday. */
data class Moment(val month: Int, val day: Int, val minute: Int)

object Limits {
    /** Speed turns red from this much over: GPS itself varies by 1-2 km/h. */
    const val OVER_KMH = 3

    fun over(speed: Int?, limit: Limit?) = speed != null && limit != null && !limit.guessed && speed >= limit.kmh + OVER_KMH

    fun of(r: Road, forward: Boolean, t: Moment, lithuania: Boolean): Limit? {
        var v = if (forward) r.forward else r.backward
        for (c in r.conditional) conditional(c, t)?.let { v = it }
        // Lithuanian road rules: at most 110 on motorways from November to March.
        if (lithuania && v > 110 && (t.month >= 11 || t.month <= 3)) v = 110
        if (v > 0) return Limit(v)
        // Town limits differ in other countries (often 30 in Spain), so nothing is guessed there.
        return if (!lithuania) null else when (r.highway) {
            "living_street" -> Limit(20, true)
            "residential" -> Limit(50, true)
            else -> null
        }
    }

    private val MONTHS = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")
    private val DAYS = listOf("mo", "tu", "we", "th", "fr", "sa", "su")
    private val DASH = Regex("\\s*-\\s*")
    private val TIME = Regex("(\\d{1,2}):(\\d{2})-(\\d{1,2}):(\\d{2})")

    /** "110 @ (Nov - Mar)", "40 @ (Mo-Fr 07:00-20:00)". Null if not valid now or not understood. */
    fun conditional(rule: String, t: Moment): Int? {
        val at = rule.indexOf('@')
        if (at < 0) return null
        val v = rule.substring(0, at).trim().toIntOrNull() ?: return null
        val c = rule.substring(at + 1).trim().removePrefix("(").removeSuffix(")").substringBefore(';')
        val words = c.trim().lowercase().replace(DASH, "-").split(' ').filter { it.isNotEmpty() }
        if (words.isEmpty()) return null
        for (w in words) {
            val time = TIME.matchEntire(w)
            val ok = if (time != null) {
                val (a, b, d, e) = time.destructured
                inside(t.minute, a.toInt() * 60 + b.toInt(), d.toInt() * 60 + e.toInt() - 1)
            } else range(w, MONTHS, t.month - 1) ?: range(w, DAYS, t.day - 1) ?: return null
            if (!ok) return null
        }
        return v
    }

    private fun inside(v: Int, from: Int, to: Int) = if (from <= to) v in from..to else v >= from || v <= to
    private fun range(w: String, names: List<String>, now: Int): Boolean? {
        val p = w.split('-')
        val a = names.indexOf(p[0])
        val b = names.indexOf(p.last())
        return if (a < 0 || b < 0 || p.size > 2) null else inside(now, a, b)
    }
}

/**
 * Which road the car is on, by distance and direction. The current road and the roads joined to it are preferred,
 * so that one inaccurate GPS fix near a parallel road or an overpass does not change the limit.
 */
class RoadMatcher {
    class Match(val road: Road, val forward: Boolean)

    companion object {
        const val MIN_SPEED = 2.5f
        private const val MAX_ANGLE = 45.0
        private const val REACH_M = 25.0
        private const val JUMP_FIXES = 3
        private const val LOST_FIXES = 5
        /** Ways that cars do not use. */
        private val SKIP = setOf("footway", "path", "steps", "cycleway", "pedestrian", "bridleway", "proposed",
            "construction", "elevator", "raceway", "corridor", "platform")
    }

    var current: Match? = null
        private set
    private var jumpTo = 0L
    private var jumps = 0
    private var lost = 0

    /** Half of the search box in map units. */
    fun reach(y: Int, accuracy: Float) = (reachM(accuracy) / Geo.metres(y)).toInt() + 1
    private fun reachM(accuracy: Float) = REACH_M + accuracy.coerceIn(0f, 20f) * 0.75

    fun update(roads: List<Road>, x: Int, y: Int, bearing: Float, accuracy: Float): Match? {
        val m = Geo.metres(y)
        val reach = reachM(accuracy)
        val now = current
        var best: Match? = null
        var bestCost = Double.MAX_VALUE
        var bestLinked = false
        var nowCost = Double.MAX_VALUE
        var nowMatch: Match? = null
        for (r in roads) {
            if (r.highway in SKIP) continue
            val same = now?.road?.id == r.id
            var cost = Double.MAX_VALUE
            var forward = true
            for (i in 1 until r.x.size) {
                val ax = (r.x[i - 1] - x) * m
                val ay = (r.y[i - 1] - y) * m
                val bx = (r.x[i] - x) * m
                val by = (r.y[i] - y) * m
                val dx = bx - ax
                val dy = by - ay
                val len2 = dx * dx + dy * dy
                if (len2 == 0.0) continue
                val k = (-(ax * dx + ay * dy) / len2).coerceIn(0.0, 1.0)
                val d = hypot(ax + k * dx, ay + k * dy)
                if (d > reach) continue
                val along = Math.toDegrees(atan2(dx, -dy)) // y grows southwards
                var a = abs((bearing - along) % 360).let { if (it > 180) 360 - it else it }
                var f = a <= 90
                if (!f) a = 180 - a
                if (a > MAX_ANGLE) continue
                if (r.oneway != 0 && f != (r.oneway > 0)) a += 60 // against one-way traffic only if there is nothing else
                val c = d + a * 0.5
                if (c < cost) { cost = c; forward = f }
            }
            if (cost == Double.MAX_VALUE) continue
            cost += when (r.highway) {
                "service", "rest_area" -> 10.0
                "track" -> 14.0
                "living_street" -> 3.0
                else -> 0.0
            }
            val linked = same || now != null && joined(now.road, r)
            if (same) cost -= 8 else if (linked) cost -= 5
            val match = Match(r, forward)
            if (same) { nowCost = cost; nowMatch = match }
            if (cost < bestCost) { best = match; bestCost = cost; bestLinked = linked }
        }

        if (best == null) {
            if (++lost >= LOST_FIXES) current = null
            return current
        }
        lost = 0
        if (now == null || bestLinked || nowMatch == null && jumps >= 1 && jumpTo == best.road.id) {
            jumps = 0
            current = best
        } else {
            // A road that is not joined: wait until it is seen several times in a row.
            if (jumpTo == best.road.id) jumps++ else { jumpTo = best.road.id; jumps = 1 }
            if (jumps >= JUMP_FIXES) { jumps = 0; current = best } else if (nowMatch != null && nowCost < Double.MAX_VALUE) current = nowMatch
        }
        return current
    }

    fun reset() { current = null; jumps = 0; lost = 0 }

    private fun joined(a: Road, b: Road): Boolean {
        fun has(r: Road, x: Int, y: Int): Boolean { for (i in r.x.indices) if (r.x[i] == x && r.y[i] == y) return true; return false }
        return has(a, b.x[0], b.y[0]) || has(a, b.x.last(), b.y.last()) || has(b, a.x[0], a.y[0]) || has(b, a.x.last(), a.y.last())
    }
}
