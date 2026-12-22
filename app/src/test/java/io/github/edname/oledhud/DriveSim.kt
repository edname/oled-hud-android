package io.github.edname.oledhud

import java.io.File
import java.util.Random
import kotlin.math.*
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Simulated drives on real roads. Run: HUD_OBF=/path/Lithuania_europe.obf ./gradlew testDebugUnitTest --tests '*DriveSim*' */
class DriveSim {
    private val CAR = setOf("motorway", "trunk", "primary", "secondary", "tertiary", "unclassified", "residential", "living_street",
        "motorway_link", "trunk_link", "primary_link", "secondary_link", "tertiary_link")

    @Test fun drive() {
        val p = System.getenv("HUD_OBF"); assumeTrue(p != null)
        val o = Obf(File(p!!))
        val out = File("$p.sim.txt").printWriter()
        val roads = ArrayList<Road>(); val at = HashMap<Long, MutableList<Road>>()
        fun key(x: Int, y: Int) = x.toLong() shl 32 or y.toLong()
        o.forEach { r -> if (r.highway in CAR) { roads += r; for (i in r.x.indices) at.getOrPut(key(r.x[i], r.y[i])) { ArrayList(2) } += r } }
        val summer = Moment(7, 3, 720)
        for (noise in doubleArrayOf(3.0, 8.0)) {
            val rnd = Random(5); val stat = LinkedHashMap<String, LongArray>(); var fixes = 0L; var ns = 0L
            repeat(1500) {
                var r = roads[rnd.nextInt(roads.size)]; var fwd = r.oneway >= 0; var i = if (fwd) 0 else r.x.size - 1
                val m = RoadMatcher(); var ex = 0.0; var ey = 0.0; var carry = 0.0; var steps = 0; var since = 0; var prevTrue: Limit? = null
                val speed = 14.0 + rnd.nextInt(12)
                while (steps < 90) {
                    val j = if (fwd) i + 1 else i - 1
                    if (j !in r.x.indices) break
                    val mt = Geo.metres(r.y[i]); val dx = (r.x[j] - r.x[i]) * mt; val dy = (r.y[j] - r.y[i]) * mt; val len = hypot(dx, dy)
                    while (carry < len) {
                        val k = carry / len
                        // Neighbouring GPS fixes are wrong in a similar way (correlated noise)
                        ex = ex * 0.9 + rnd.nextGaussian() * noise * 0.44; ey = ey * 0.9 + rnd.nextGaussian() * noise * 0.44
                        val x = (r.x[i] + ((dx * k + ex) / mt)).toInt(); val y = (r.y[i] + ((dy * k + ey) / mt)).toInt()
                        val b = (Math.toDegrees(atan2(dx, -dy)) + rnd.nextGaussian() * 4 + 360) % 360
                        val t0 = System.nanoTime(); val q = m.reach(y, noise.toFloat())
                        val got = m.update(o.roads(x - q, x + q, y - q, y + q), x, y, b.toFloat(), noise.toFloat()); ns += System.nanoTime() - t0
                        val want = Limits.of(r, fwd, summer, true); val shown = got?.let { g -> Limits.of(g.road, g.forward, summer, true) }
                        if (want != prevTrue) { since = 0; prevTrue = want } else since++
                        fixes++; steps++
                        val s = stat.getOrPut(r.highway) { LongArray(6) }; s[0]++
                        when {
                            shown == want -> s[1]++
                            since < 3 -> s[2]++
                            shown == null -> s[3]++
                            want == null || want.guessed -> s[4]++
                            else -> s[5]++
                        }
                        carry += speed
                    }
                    carry -= len; i = j
                    // Junction: straighter is more likely
                    val next = at[key(r.x[i], r.y[i])]!!.flatMap { n -> n.x.indices.filter { n.x[it] == r.x[i] && n.y[it] == r.y[i] }.flatMap { a -> listOf(Triple(n, true, a), Triple(n, false, a)) } }
                        .filter { (n, f, a) -> (if (f) a + 1 else a - 1) in n.x.indices && !(n.oneway > 0 && !f) && !(n.oneway < 0 && f) }
                        .map { c -> val b = if (c.second) c.third + 1 else c.third - 1; c to Math.toDegrees(atan2((c.first.x[b] - r.x[i]).toDouble(), -(c.first.y[b] - r.y[i]).toDouble())) }
                        .map { (c, a) -> var d = abs(a - Math.toDegrees(atan2(dx, -dy))) % 360; if (d > 180) d = 360 - d; c to d }.filter { it.second < 120 }.sortedBy { it.second }
                    if (next.isEmpty()) break
                    val c = if (rnd.nextInt(5) == 0) next[rnd.nextInt(next.size)].first else next[0].first
                    r = c.first; fwd = c.second; i = c.third
                }
            }
            out.println("GPS noise $noise m, fixes $fixes, ${ns / fixes / 1000} us each")
            out.println("road | fixes | correct % | up to 3 s late % | not shown % | shown without a sign % | WRONG number %")
            fun line(n: String, s: LongArray) = out.println(n + " | ${s[0]} | " + (1..5).joinToString(" | ") { "%.1f".format(100.0 * s[it] / s[0]) })
            stat.entries.sortedByDescending { it.value[0] }.forEach { line(it.key, it.value) }
            line("VISO", LongArray(6) { i -> stat.values.sumOf { it[i] } }); out.println()
        }
        out.close()
    }
}
