package io.github.edname.oledhud

import kotlin.math.roundToInt

/** Turn types as coded by OsmAnd (TurnType). [angle] is clockwise from straight ahead. */
enum class Turn(val code: String, val number: Int, val angle: Float) {
    STRAIGHT("C", 1, 0f),
    LEFT("TL", 2, -90f), SLIGHT_LEFT("TSLL", 3, -45f), SHARP_LEFT("TSHL", 4, -135f),
    RIGHT("TR", 5, 90f), SLIGHT_RIGHT("TSLR", 6, 45f), SHARP_RIGHT("TSHR", 7, 135f),
    KEEP_LEFT("KL", 8, -30f), KEEP_RIGHT("KR", 9, 30f),
    U_LEFT("TU", 10, -180f), U_RIGHT("TRU", 11, 180f), OFF_ROUTE("OFFR", 12, 0f),
    ROUNDABOUT("RNDB", 13, 0f), ROUNDABOUT_LEFT("RNLB", 14, 0f);

    val round get() = this == ROUNDABOUT || this == ROUNDABOUT_LEFT

    companion object {
        fun of(number: Int) = entries.firstOrNull { it.number == number } ?: STRAIGHT
    }
}

/** One lane: whether to use it and where it leads (main direction first). */
data class Lane(val use: Boolean, val turns: List<Turn>)

data class Step(val turn: Turn, val exit: Int, val angle: Float, val metres: Int, val road: String, val lanes: List<Lane>)

/** [step] null: no more turns, [leftMetres] to the destination. [then]: the following turn if it comes right after the first. */
data class Route(val step: Step?, val then: Step?, val leftMetres: Int) {
    companion object {
        private const val SOON_AFTER_M = 300

        /** [turns] are the OsmAnd "turnInfo" fields. Null when there is no route. */
        fun parse(turns: Map<String, Any?>?, leftMetres: Int): Route? {
            if (turns == null || leftMetres <= 0) return null
            val next = step(turns, "next_")
            return Route(next, if (next == null) null else step(turns, "after_next")?.takeIf { it.metres <= SOON_AFTER_M }, leftMetres)
        }

        private fun step(m: Map<String, Any?>, p: String): Step? {
            val metres = m[p + "turn_distance"] as? Int ?: return null
            val code = m[p + "turn_type"] as? String ?: return null
            if (metres <= 0) return null
            val turn = Turn.entries.firstOrNull { it.code == code.trimEnd { c -> c.isDigit() } } ?: Turn.STRAIGHT
            val angle = if (turn.round) (m[p + "turn_angle"] as? Float ?: 0f) else turn.angle
            return Step(turn, code.takeLastWhile { it.isDigit() }.toIntOrNull() ?: 0, angle, metres,
                (m[p + "turn_name"] as? String).orEmpty().trim(), lanes(m[p + "turn_lanes"] as? String))
        }

        /** "[2, 3, 4]": bit 0 is "use this lane"; bits 1-4, 5-9 and 10+ are up to three directions. */
        fun lanes(s: String?): List<Lane> = s.orEmpty().trim('[', ']').split(',').mapNotNull { it.trim().toIntOrNull() }.map { v ->
            val t = listOf((v shr 1) and 15, (v shr 5) and 31, v shr 10).filter { it != 0 }
            Lane(v and 1 == 1, if (t.isEmpty()) listOf(Turn.STRAIGHT) else t.map(Turn::of).distinct())
        }
    }
}

/**
 * Does the navigation still follow the trip: its distances have to change while the car moves.
 * The "lastKnownLocation" of OsmAnd is no good for this. It freezes while OsmAnd is in the background, although the
 * turns stay correct (seen on a real drive, up to 3.6 km apart).
 */
class Follow {
    private companion object {
        const val MAX_FIX_MS = 3_000L
    }

    private var last: Pair<Int?, Int>? = null
    private var driven = 0f
    private var fixAt = 0L

    /** A new GPS fix: [speed] in m/s, [at] is its time in ms. */
    fun moved(speed: Float, at: Long) {
        driven += speed * (at - fixAt).coerceIn(0, MAX_FIX_MS) / 1000f
        fixAt = at
    }

    /**
     * True: driven too far since the distances last changed to believe them.
     * [coarse]: the source rounds the distance to a far turn (Waze), so another 10 % of it is allowed.
     */
    fun lost(r: Route?, speedKmh: Int?, coarse: Boolean = false): Boolean {
        val now = r?.let { it.step?.metres to it.leftMetres }
        if (now == null || now != last) driven = 0f
        last = now
        return driven > maxOf(150f, (speedKmh ?: 0) / 3.6f * 6, if (coarse) (r?.step?.metres ?: 0) / 10f else 0f)
    }
}

object Distance {
    /** Steps of 10 m when near, coarser when far, so that the number does not flicker. */
    fun text(m: Int, point: Char = '.'): String = when {
        m < 300 -> "${(m / 10f).roundToInt() * 10} m"
        m < 975 -> "${(m / 50f).roundToInt() * 50} m"
        m < 9_950 -> "${(m / 100f).roundToInt().let { "${it / 10}$point${it % 10}" }} km"
        else -> "${(m / 1000f).roundToInt()} km"
    }

    /** Time to get ready: 300 m or 12 s left, whichever comes first. */
    fun near(m: Int, speedKmh: Int?) = m <= maxOf(300, ((speedKmh ?: 0) / 3.6f * 12).toInt())
}
