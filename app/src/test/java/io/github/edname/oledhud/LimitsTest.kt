package io.github.edname.oledhud

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import org.junit.Assert.*
import org.junit.Test

class LimitsTest {
    private val summer = Moment(7, 3, 12 * 60)
    private val winter = Moment(12, 1, 12 * 60)
    private val X = Geo.x(25.0)
    private val Y = Geo.y(55.0)
    private val M = Geo.metres(Y)
    private fun dx(m: Double) = X + (m / M).toInt()
    private fun dy(m: Double) = Y - (m / M).toInt() // northwards

    private fun road(id: Long, limit: Int, vararg pts: Pair<Double, Double>, highway: String = "primary", oneway: Int = 0, back: Int = limit, cond: List<String> = emptyList()) =
        Road(id, IntArray(pts.size) { dx(pts[it].first) }, IntArray(pts.size) { dy(pts[it].second) }, highway, oneway, limit, back, cond)

    @Test fun coordinatesGoThereAndBack() {
        assertEquals(25.0, Geo.lon(X), 1e-6)
        assertEquals(55.0, Geo.lat(Y), 1e-6)
        assertEquals(1113.2 * Math.cos(Math.toRadians(55.0)), (Geo.x(25.01) - X) * M, 2.0)
    }

    @Test fun winterAndHoursChangeTheLimit() {
        val rule = "110 @ (Nov - Mar)"
        assertEquals(110, Limits.conditional(rule, winter))
        assertEquals(110, Limits.conditional(rule, Moment(3, 1, 0)))
        assertNull(Limits.conditional(rule, Moment(4, 1, 0)))
        assertNull(Limits.conditional(rule, summer))
        val school = "40 @ (Mo- Fr 07:00 - 19:00; PH off)"
        assertEquals(40, Limits.conditional(school, Moment(5, 5, 7 * 60)))
        assertNull(Limits.conditional(school, Moment(5, 5, 19 * 60)))
        assertNull(Limits.conditional(school, Moment(5, 6, 8 * 60)))
        assertEquals(50, Limits.conditional("50 @ (Mo-Fr 19:00-08:00)", Moment(5, 2, 60)))
        assertNull(Limits.conditional("80 @ wet", summer))
        assertNull(Limits.conditional("sugadinta", summer))
    }

    @Test fun limitOfRoad() {
        val a1 = road(1, 130, 0.0 to 0.0, 0.0 to 100.0, highway = "motorway", cond = listOf("110 @ (Nov - Mar)"))
        assertEquals(Limit(130), Limits.of(a1, true, summer, true))
        assertEquals(Limit(110), Limits.of(a1, true, winter, true))
        val plain = road(2, 120, 0.0 to 0.0, 0.0 to 100.0, highway = "trunk", back = 90)
        assertEquals(Limit(110), Limits.of(plain, true, winter, true))
        assertEquals(Limit(120), Limits.of(plain, true, winter, false))
        assertEquals(Limit(90), Limits.of(plain, false, winter, true))
        assertEquals(Limit(50, true), Limits.of(road(3, 0, 0.0 to 0.0, 0.0 to 9.0, highway = "residential"), true, summer, true))
        assertNull(Limits.of(road(5, 0, 0.0 to 0.0, 0.0 to 9.0, highway = "residential"), true, summer, false))
        assertNull(Limits.of(road(4, 0, 0.0 to 0.0, 0.0 to 9.0, highway = "unclassified"), true, summer, true))
    }

    @Test fun redOnlyWhenClearlyOver() {
        assertFalse(Limits.over(92, Limit(90)))
        assertTrue(Limits.over(93, Limit(90)))
        assertFalse(Limits.over(70, Limit(50, true)))
        assertFalse(Limits.over(200, null))
        assertFalse(Limits.over(null, Limit(50)))
    }

    private fun RoadMatcher.at(roads: List<Road>, x: Double, y: Double, bearing: Float) = update(roads, dx(x), dy(y), bearing, 5f)

    @Test fun directionChoosesSide() {
        val r = listOf(road(1, 90, 0.0 to 0.0, 0.0 to 500.0, back = 70))
        assertTrue(RoadMatcher().at(r, 3.0, 100.0, 2f)!!.forward)
        assertFalse(RoadMatcher().at(r, 3.0, 100.0, 179f)!!.forward)
        assertNull(RoadMatcher().at(r, 3.0, 100.0, 90f)) // across
        assertNull(RoadMatcher().at(r, 60.0, 100.0, 0f)) // far away
    }

    @Test fun parallelRoadAndBridgeDoNotSteal() {
        val main = road(1, 130, 0.0 to 0.0, 0.0 to 2000.0, highway = "motorway", oneway = 1)
        val side = road(2, 50, 18.0 to 0.0, 18.0 to 2000.0, highway = "tertiary")
        val bridge = road(3, 70, -200.0 to 500.0, 200.0 to 500.0)
        val all = listOf(main, side, bridge)
        val m = RoadMatcher()
        for (i in 0..50) {
            // Two fixes in a row drift towards the side road
            val off = if (i == 20 || i == 21) 14.0 else 2.0
            assertEquals("at $i", 1L, m.at(all, off, i * 20.0, 0f)!!.road.id)
        }
        // Really driving on the side road: switches
        for (i in 51..55) m.at(all, 18.0, i * 20.0, 0f)
        assertEquals(2L, m.current!!.road.id)
    }

    @Test fun nextRoadIsTakenAtOnceAndLostRoadForgotten() {
        val a = road(1, 90, 0.0 to 0.0, 0.0 to 100.0)
        val b = road(2, 50, 0.0 to 100.0, 0.0 to 300.0)
        val m = RoadMatcher()
        assertEquals(1L, m.at(listOf(a, b), 0.0, 60.0, 0f)!!.road.id)
        m.at(listOf(a, b), 0.0, 120.0, 0f)
        assertEquals(2L, m.at(listOf(a, b), 0.0, 140.0, 0f)!!.road.id)
        repeat(4) { assertNotNull(m.at(emptyList(), 0.0, 140.0, 0f)) }
        assertNull(m.at(emptyList(), 0.0, 140.0, 0f))
    }

    // --- Reading a file: a tiny artificial .obf

    private class W { val o = ByteArrayOutputStream()
        fun v(x: Long): W { var y = x; while (y and -128L != 0L) { o.write((y.toInt() and 0x7f) or 0x80); y = y ushr 7 }; o.write(y.toInt()); return this }
        fun s(x: Int) = v(((x.toLong() shl 1) xor (x.toLong() shr 63)))
        fun i(x: Int): W { for (k in 3 downTo 0) o.write(x ushr (8 * k)); return this }
        fun tag(f: Int, w: Int) = v((f shl 3 or w).toLong())
        fun b(f: Int, x: W): W { tag(f, 2).v(x.o.size().toLong()); o.write(x.o.toByteArray()); return this }
        fun str(f: Int, x: String) = b(f, W().also { it.o.write(x.toByteArray()) })
        fun fixed(f: Int, x: W): W { tag(f, 6).i(x.o.size()); o.write(x.o.toByteArray()); return this }
    }

    private fun sample(): ByteArray {
        fun rule(t: String, v: String) = W().str(3, t).str(5, v)
        val block = W()
            .b(5, W().tag(1, 0).s(700).tag(1, 0).s(5))
            .b(6, W().b(1, W().s(1).s(2).s(3).s(-1)).b(7, W().v(1).v(2).v(3)).tag(12, 0).v(1))
        val body = W().v(block.o.size().toLong()).also { it.o.write(block.o.toByteArray()) }
        fun box(shift: Int) = W().tag(1, 0).s(1600).tag(2, 0).s(3200).tag(3, 0).s(1600).tag(4, 0).s(3200).tag(5, 5).i(shift)
        val inner = box(0).o.size()
        val index = W().str(1, "test").b(2, rule("highway", "primary")).b(2, rule("maxspeed", "90")).b(2, rule("maxspeed:backward", "70"))
            .fixed(3, box(inner + 1 + 4)).tag(5, 6).i(body.o.size()).also { it.o.write(body.o.toByteArray()) }
        return W().tag(1, 0).v(2).tag(18, 0).v(1234).str(33, "x").fixed(9, index).o.toByteArray()
    }

    private fun file(b: ByteArray) = File.createTempFile("obf", ".obf").apply { deleteOnExit(); writeBytes(b) }

    @Test fun readsMapFile() {
        Obf(file(sample())).use { o ->
            assertEquals(1234L, o.created)
            val r = o.roads(1700, 1800, 1700, 1800).single()
            assertEquals(705L, r.id)
            assertArrayEquals(intArrayOf(101 * 16, 104 * 16), r.x)
            assertArrayEquals(intArrayOf(102 * 16, 101 * 16), r.y)
            assertEquals("primary", r.highway)
            assertEquals(90, r.forward)
            assertEquals(70, r.backward)
            assertTrue(o.roads(9000, 9100, 9000, 9100).isEmpty())
        }
    }

    @Test fun damagedFileIsRefusedNotCrashing() {
        val good = sample()
        for (n in 1 until good.size) {
            try { Obf(file(good.copyOf(n))).use { it.roads(0, 9999, 0, 9999) } } catch (_: IOException) {}
        }
    }
}
