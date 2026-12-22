package io.github.edname.oledhud

import org.junit.Assert.*
import org.junit.Test

class RouteTest {
    private fun step(p: String, type: String, m: Int, vararg more: Pair<String, Any?>) =
        mapOf(p + "turn_type" to type, p + "turn_distance" to m) + more.associate { p + it.first to it.second }

    @Test fun turnWithDistanceRoadAndLanes() {
        // Three lanes: left; straight + right (use); right (use)
        val lanes = intArrayOf(2 shl 1, 1 or (5 shl 1) or (1 shl 5), 1 or (5 shl 1)).contentToString()
        val r = Route.parse(step("next_", "TR", 420, "turn_name" to " E67 Kaunas ", "turn_lanes" to lanes), 9000)!!
        assertEquals(Turn.RIGHT, r.step!!.turn)
        assertEquals(420, r.step!!.metres)
        assertEquals("E67 Kaunas", r.step!!.road)
        assertEquals(listOf(Lane(false, listOf(Turn.LEFT)), Lane(true, listOf(Turn.RIGHT, Turn.STRAIGHT)), Lane(true, listOf(Turn.RIGHT))), r.step!!.lanes)
        assertNull(r.then)
    }

    @Test fun roundaboutHasExitAndAngle() {
        val s = Route.parse(step("next_", "RNDB3", 90, "turn_angle" to -88f), 500)!!.step!!
        assertEquals(Turn.ROUNDABOUT, s.turn)
        assertEquals(3, s.exit)
        assertEquals(-88f, s.angle, 0f)
        assertEquals(12, Route.parse(step("next_", "RNLB12", 90), 500)!!.step!!.exit)
    }

    @Test fun secondTurnOnlyWhenItFollowsAtOnce() {
        fun two(m: Int) = Route.parse(step("next_", "TL", 100) + step("after_next", "TSHR", m), 5000)!!.then
        assertEquals(Turn.SHARP_RIGHT, two(80)!!.turn)
        assertNull(two(1200))
    }

    @Test fun lastStretchAndNoRoute() {
        assertNull(Route.parse(null, 100))
        assertNull(Route.parse(emptyMap(), 0))
        val end = Route.parse(emptyMap(), 740)!!
        assertNull(end.step)
        assertEquals(740, end.leftMetres)
        assertEquals(Turn.STRAIGHT, Route.parse(step("next_", "SOMETHING", 50), 100)!!.step!!.turn)
        assertTrue(Route.lanes("[]").isEmpty())
        assertTrue(Route.lanes(null).isEmpty())
    }

    private fun route(m: Int, left: Int) = Route.parse(step("next_", "TR", m), left)

    @Test fun movingDistancesAreTrusted() {
        val f = Follow()
        for (s in 0..60) { // 36 km/h, the distances go down
            f.moved(10f, 1000L * s)
            assertFalse(f.lost(route(700 - 10 * s, 5000 - 10 * s), 36))
        }
    }

    @Test fun frozenOsmAndIsNoticed() {
        fun metresUntilLost(kmh: Int): Int {
            val f = Follow(); var t = 0L
            f.moved(kmh / 3.6f, t); f.lost(route(700, 5000), kmh)
            var n = 0
            while (!f.lost(route(700, 5000), kmh)) { t += 1000; f.moved(kmh / 3.6f, t); n++ }
            // Trusted again as soon as the distances move
            assertFalse(f.lost(route(690, 4990), kmh))
            return (n * kmh / 3.6f).toInt()
        }
        assertTrue(metresUntilLost(50) in 150..165)
        assertTrue(metresUntilLost(130) in 216..255)
    }

    @Test fun standingOrNoRouteIsNotLost() {
        val f = Follow()
        for (s in 0..600) { f.moved(0f, 1000L * s); assertFalse(f.lost(route(700, 5000), 0)) }
        for (s in 601..700) { f.moved(20f, 1000L * s); assertFalse(f.lost(null, 72)) }
        // After a long GPS gap one fix adds no more than 3 s of driving
        f.lost(route(700, 5000), 72); f.moved(20f, 900_000L)
        assertFalse(f.lost(route(700, 5000), 72))
    }

    @Test fun distanceText() {
        val want = mapOf(4 to "0 m", 87 to "90 m", 299 to "300 m", 420 to "400 m", 974 to "950 m", 976 to "1.0 km", 1449 to "1.4 km",
            9949 to "9.9 km", 9950 to "10 km", 124_400 to "124 km")
        want.forEach { (m, s) -> assertEquals(s, Distance.text(m)) }
        assertTrue(Distance.near(300, 50))
        assertFalse(Distance.near(350, 50))
        assertTrue(Distance.near(430, 130))
    }
}
