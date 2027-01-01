package io.github.edname.oledhud

import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Pure logic without Android classes, tested on the JVM (LogicTest). */

enum class Mode { DIRECT, GLASS }

/** User brightness 1-100 %. Below [DIM_FROM] the screen is already at its darkest, so the colours themselves are dimmed. */
object Brightness {
    const val DIM_FROM = 20
    private const val MIN_SCREEN = 0.01f
    private const val MIN_COLOR = 0.12f

    /** The lowest level offered. At 1 % the HUD looked switched off in the car; a reflection in glass needs more light. */
    fun least(glass: Boolean) = if (glass) 30 else 12

    /**
     * How long a screen that just turned on keeps the system brightness. With adaptive brightness on, a Samsung Galaxy S8
     * waits for the light sensor before it removes the black layer of its screen-off animation. If the window sets its own
     * brightness by then, the sensor sometimes never starts and the screen stays black although the HUD runs.
     */
    const val WAKE_MS = 2_500L

    /** WindowManager.LayoutParams.screenBrightness. A square curve looks more even to the eye. */
    fun screen(level: Int): Float {
        val l = level.coerceIn(1, 100)
        if (l <= DIM_FROM) return MIN_SCREEN
        val t = (l - DIM_FROM) / (100f - DIM_FROM)
        return MIN_SCREEN + (1f - MIN_SCREEN) * t * t
    }

    /** Colour multiplier 0.12-1. */
    fun color(level: Int): Float {
        val l = level.coerceIn(1, 100)
        if (l >= DIM_FROM) return 1f
        return MIN_COLOR + (1f - MIN_COLOR) * (l - 1) / (DIM_FROM - 1f)
    }

    fun dim(argb: Int, k: Float): Int {
        fun c(shift: Int) = (((argb ushr shift) and 0xff) * k).roundToInt().coerceIn(0, 255) shl shift
        return (0xff shl 24) or c(16) or c(8) or c(0)
    }
}

object Speed {
    const val STALE_MS = 3_000L
    private const val STANDING_KMH = 2.5f

    /** Speed to show in km/h, or null when there is no GPS data or it is old. GPS drifts while standing, so 0 is shown. */
    fun shown(metersPerSecond: Float?, ageMs: Long): Int? {
        if (metersPerSecond == null || ageMs > STALE_MS) return null
        val kmh = metersPerSecond * 3.6f
        return if (kmh < STANDING_KMH) 0 else kmh.roundToInt()
    }
}

/**
 * Phone position from the accelerometer: lying flat is windshield mode, raised is direct mode.
 * Braking and turning tilt the measured "down" for a moment, so values are filtered, the two thresholds
 * differ, and a new position must last for [HOLD_MS].
 */
class Tilt(var mode: Mode = Mode.DIRECT, var upsideDown: Boolean = false) {
    companion object {
        private const val TAU_MS = 1_500f
        private const val HOLD_MS = 1_500L
        private const val FLAT_BELOW = 22.0
        private const val RAISED_ABOVE = 38.0
        private const val SIDE = 4f
    }

    private var x = 0f
    private var y = 0f
    private var z = 0f
    private var last = 0L
    private var pending: Mode? = null
    private var pendingSince = 0L

    /** Angle between the screen and the horizontal, 0 = lying face up. */
    fun angle(): Double {
        val g = sqrt(x * x + y * y + z * z)
        return if (g < 1f) 90.0 else Math.toDegrees(acos((z / g).coerceIn(-1f, 1f).toDouble()))
    }

    /** Returns true if [mode] or [upsideDown] changed. */
    fun add(ax: Float, ay: Float, az: Float, atMs: Long): Boolean {
        if (last == 0L) {
            x = ax; y = ay; z = az
            last = atMs
            val a = angle()
            val m = if (a < (FLAT_BELOW + RAISED_ABOVE) / 2) Mode.GLASS else Mode.DIRECT
            val u = if (m == Mode.DIRECT && abs(x) > SIDE) x < 0 else upsideDown
            val changed = m != mode || u != upsideDown
            mode = m
            upsideDown = u
            return changed
        }
        val k = 1f - exp(-(atMs - last).coerceAtLeast(0) / TAU_MS)
        last = atMs
        x += (ax - x) * k; y += (ay - y) * k; z += (az - z) * k

        var changed = false
        val a = angle()
        val want = when {
            a < FLAT_BELOW -> Mode.GLASS
            a > RAISED_ABOVE -> Mode.DIRECT
            else -> mode
        }
        if (want == mode) pending = null
        else if (pending != want) { pending = want; pendingSince = atMs }
        else if (atMs - pendingSince >= HOLD_MS) { mode = want; pending = null; changed = true }

        // Which way up it stands: Android "landscape" is when the x axis points up (x > 0).
        if (mode == Mode.DIRECT && a > RAISED_ABOVE && abs(x) > SIDE && (x < 0) != upsideDown) {
            upsideDown = x < 0
            changed = true
        }
        return changed
    }
}

/** Day / night from the light sensor. Street lamps and bridges must not make the brightness flicker, hence a delay and two thresholds. */
class Ambient(var night: Boolean = false) {
    companion object {
        private const val NIGHT_LUX = 10f
        private const val DAY_LUX = 60f
        private const val HOLD_MS = 6_000L
    }

    private var since = 0L

    fun add(lux: Float, atMs: Long): Boolean {
        val want = if (lux < NIGHT_LUX) true else if (lux > DAY_LUX) false else night
        if (want == night) { since = 0L; return false }
        if (since == 0L) since = atMs
        if (atMs - since < HOLD_MS) return false
        night = want
        since = 0L
        return true
    }
}

/**
 * When the HUD is lit. By default always, until the user locks the phone.
 * With [autoSleep]: after power is lost it waits a little (USB drops for a moment while cranking), then goes dark;
 * a HUD opened on battery goes dark after a few minutes.
 */
class AwakeRule(private var charging: Boolean, now: Long, var autoSleep: Boolean) {
    companion object {
        const val POWER_LOST_MS = 10_000L
        const val ON_BATTERY_MS = 120_000L
        /** While there is no GPS fix: the first one outdoors can take several minutes. */
        const val SEARCH_MS = 600_000L
    }

    private var sleepAt = if (charging) Long.MAX_VALUE else now + SEARCH_MS

    fun power(connected: Boolean, now: Long) {
        if (connected == charging) return
        charging = connected
        sleepAt = if (connected) Long.MAX_VALUE else now + POWER_LOST_MS
    }

    /** Screen touched or app opened. */
    fun touch(now: Long, searching: Boolean) {
        if (!charging) sleepAt = maxOf(sleepAt, now + if (searching) SEARCH_MS else ON_BATTERY_MS)
    }

    /** GPS fix just found, the longer search time is not needed. Never extends the time after power loss. */
    fun found(now: Long) {
        if (!charging) sleepAt = minOf(sleepAt, now + ON_BATTERY_MS)
    }

    fun awake(now: Long) = !autoSleep || now < sleepAt
}

/** OLED burn-in protection: the picture moves around a small circle, one step a minute. */
object Orbit {
    private val STEPS = arrayOf(0 to 0, 1 to 0, 1 to 1, 0 to 1, -1 to 1, -1 to 0, -1 to -1, 0 to -1, 1 to -1)
    fun offset(minute: Long): Pair<Int, Int> = STEPS[(minute % STEPS.size).toInt()]
}
