package io.github.edname.oledhud

import org.junit.Assert.*
import org.junit.Test

class LogicTest {
    @Test fun brightnessGoesFromAlmostBlackToFull() {
        assertEquals(1f, Brightness.screen(100), 0.001f)
        assertEquals(1f, Brightness.color(100), 0f)
        assertEquals(Brightness.screen(1), Brightness.screen(Brightness.DIM_FROM), 0f)
        for (l in 2..100) {
            assertTrue(Brightness.screen(l) >= Brightness.screen(l - 1))
            assertTrue(Brightness.color(l) >= Brightness.color(l - 1))
            // Every step changes something
            assertTrue(Brightness.screen(l) + Brightness.color(l) > Brightness.screen(l - 1) + Brightness.color(l - 1))
        }
        assertTrue("the lowest level is visible", Brightness.color(Brightness.least(false)) > 0.6f)
        assertTrue("more light for glass", Brightness.screen(Brightness.least(true)) > Brightness.screen(1))
        assertEquals(0xFF80402B.toInt(), Brightness.dim(0xFFFF8055.toInt(), 0.5f))
    }

    @Test fun speedIsHiddenWhenOldAndZeroWhenStanding() {
        assertEquals(50, Speed.shown(13.9f, 100))
        assertEquals(0, Speed.shown(0.5f, 100))
        assertNull(Speed.shown(13.9f, Speed.STALE_MS + 1))
        assertNull(Speed.shown(null, 0))
    }

    private fun Tilt.hold(x: Float, y: Float, z: Float, from: Long, ms: Long): Long {
        var t = from
        while (t < from + ms) { t += 60; add(x, y, z, t) }
        return t
    }

    @Test fun firstReadingDecidesAtOnce() {
        val t = Tilt()
        assertTrue(t.add(0f, 0f, 9.8f, 1000))
        assertEquals(Mode.GLASS, t.mode)
        val d = Tilt()
        d.add(-9f, 0f, 4f, 1000)
        assertEquals(Mode.DIRECT, d.mode)
        assertTrue(d.upsideDown)
    }

    @Test fun layingDownAndRaisingSwitchesMode() {
        val t = Tilt()
        t.add(8.5f, 0f, 4.9f, 1000)
        var now = t.hold(0f, 0f, 9.8f, 1000, 10_000)
        assertEquals(Mode.GLASS, t.mode)
        now = t.hold(8.5f, 0f, 4.9f, now, 10_000)
        assertEquals(Mode.DIRECT, t.mode)
        assertFalse(t.upsideDown)
        t.hold(-8.5f, 0f, 4.9f, now, 10_000)
        assertTrue(t.upsideDown)
    }

    @Test fun hardBrakingDoesNotSwitch() {
        val flat = Tilt()
        flat.add(0f, 0f, 9.8f, 1000)
        flat.hold(6f, 0f, 9.8f, 1000, 5_000) // ~0.6 g
        assertEquals(Mode.GLASS, flat.mode)
        val up = Tilt()
        up.add(8.5f, 0f, 4.9f, 1000) // 60°
        up.hold(6.6f, 0f, 8.2f, 1000, 5_000) // braking ~0.4 g
        assertEquals(Mode.DIRECT, up.mode)
    }

    @Test fun streetLampDoesNotEndNight() {
        val a = Ambient()
        assertFalse(a.add(2f, 1_000))
        assertTrue(a.add(2f, 7_500))
        assertTrue(a.night)
        a.add(100f, 8_000)
        a.add(5f, 9_000)
        assertFalse(a.add(100f, 14_500))
        assertTrue(a.night)
        assertTrue(a.add(100f, 21_000))
        assertFalse(a.night)
    }

    @Test fun engineCrankDoesNotTurnOff() {
        val r = AwakeRule(true, 0, autoSleep = true)
        assertTrue(r.awake(10_000_000))
        r.power(false, 1_000)
        assertTrue(r.awake(1_000 + AwakeRule.POWER_LOST_MS - 1))
        r.power(true, 5_000)
        assertTrue(r.awake(10_000_000))
        r.power(false, 20_000)
        assertFalse(r.awake(20_000 + AwakeRule.POWER_LOST_MS))
    }

    @Test fun onBatterySleepsByItselfAndTouchWakes() {
        val r = AwakeRule(false, 0, autoSleep = true)
        assertTrue(r.awake(AwakeRule.SEARCH_MS - 1)) // still searching for GPS
        assertFalse(r.awake(AwakeRule.SEARCH_MS))
        r.touch(1_000_000, searching = false)
        assertTrue(r.awake(1_000_001))
        r.power(false, 1_010_000) // a repeated message changes nothing
        assertTrue(r.awake(1_100_000))
        assertFalse(r.awake(1_000_000 + AwakeRule.ON_BATTERY_MS))
    }

    @Test fun neverSleepsByDefault() {
        val r = AwakeRule(true, 0, autoSleep = false)
        r.power(false, 1_000)
        assertTrue(r.awake(1_000_000_000))
        assertTrue(AwakeRule(false, 0, autoSleep = false).awake(1_000_000_000))
    }

    @Test fun foundGpsEndsLongSearch() {
        val r = AwakeRule(false, 0, autoSleep = true)
        r.found(100_000)
        assertTrue(r.awake(100_000 + AwakeRule.ON_BATTERY_MS - 1))
        assertFalse(r.awake(100_000 + AwakeRule.ON_BATTERY_MS))
        val car = AwakeRule(true, 0, autoSleep = true)
        car.touch(1_000, searching = true)
        car.power(false, 2_000)
        car.found(3_000) // still goes dark 10 s after ignition off
        assertFalse(car.awake(2_000 + AwakeRule.POWER_LOST_MS))
        assertTrue(car.awake(5_000))
    }

    @Test fun orbitStaysSmallAndMoves() {
        val seen = (0L until 9L).map { Orbit.offset(it) }
        assertEquals(9, seen.toSet().size)
        assertTrue(seen.all { it.first in -1..1 && it.second in -1..1 })
    }
}
