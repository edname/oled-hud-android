package io.github.edname.oledhud

import org.junit.Assert.*
import org.junit.Test

class CarNewsTest {
    private fun turn(more: String) = CarNews.parse("""{"v":1,"src":"waze","on":true,$more}""")

    @Test fun turnIsRead() {
        val n = turn(""""turn":"TR","m":420,"left":9000,"road":" Žalioji St """ + "\"")!!
        assertFalse(n.test)
        assertEquals(Route(Step(Turn.RIGHT, 0, 90f, 420, "Žalioji St", emptyList()), null, 9000), n.route)
        val r = turn(""""turn":"RNDB","exit":3,"angle":-90,"m":0""")!!.route!!.step!!
        assertEquals(3, r.exit)
        assertEquals(-90f, r.angle, 0f)
    }

    @Test fun activeWithoutUsableTurn() {
        for (s in listOf(""""m":100""", """"turn":"XX","m":100""", """"turn":"TR"""", """"turn":"TR","m":-5""", """"turn":"TR","m":99999999""")) {
            val n = turn(s)!!
            assertTrue(n.on)
            assertNull(s, n.route)
        }
        assertFalse(CarNews.parse("""{"v":1,"src":"waze","on":false,"turn":"TR","m":5}""")!!.on)
    }

    @Test fun pictures() {
        val c = turn(""""still":7,"arrow":"QQ==","dist":"Qg==","street":"Qw=="""" + "")!!.card!!
        assertEquals(CarNews.Card("QQ==", "Qg==", "Qw==", 7), c)
        assertTrue(c.frozen(50))
        assertFalse(c.frozen(0))
        assertFalse(c.copy(still = 5).frozen(50))
        assertFalse(c.alert)
        assertNull(turn(""""arrow":"QQ=="""")!!.card)
        val a = turn(""""alertIcon":"QQ==","alertText":"Qg=="""" + "")!!.card!!
        assertTrue(a.alert && a.arrow == null)
        assertNull(turn(""""alertIcon":"QQ=="""")!!.card)
        assertNull(turn(""""turn":"TR","m":5""")!!.card)
    }

    @Test fun foreignMessagesAreIgnored() {
        for (s in listOf("", "hello", "[]", "{}", """{"v":2,"on":true}""", """{"v":1,"src":"waze","raw":"x"}""", "{\"v\":1")) assertNull(s, CarNews.parse(s))
        assertTrue(CarNews.parse("""{"v":1,"src":"demo","on":true,"turn":"TL","m":5}""")!!.test)
    }

    @Test fun coarseFarDistanceIsNotLost() {
        val f = Follow(); val far = turn(""""turn":"TR","m":10000""")!!.route; val near = turn(""""turn":"TR","m":400""")!!.route
        fun drive(r: Route?): Int { var n = 0; f.lost(null, 0); f.lost(r, 90, true); while (!f.lost(r, 90, true)) f.moved(25f, 1000L * (++n)); return n * 25 }
        assertTrue(drive(far) in 1000..1050)
        val g = Follow(); g.moved(0f, 0); g.lost(near, 90, true)
        var n = 0
        while (!g.lost(near, 90, true)) g.moved(25f, 1000L * (++n))
        assertTrue(n * 25 in 150..175)
    }
}
