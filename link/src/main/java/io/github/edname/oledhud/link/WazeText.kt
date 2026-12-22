package io.github.edname.oledhud.link

import kotlin.math.roundToInt

/** [turn] is the OsmAnd turn code, which OLED HUD understands (Route.kt). */
data class Nav(val turn: String, val exit: Int, val metres: Int, val road: String)

/**
 * The turn from the texts and picture names of the Waze notification. Only clear words are accepted (English and
 * Lithuanian); if the turn is unclear the result is null and the HUD shows no arrow rather than a guessed one.
 */
object WazeText {
    private val DISTANCE = Regex("(\\d+(?:[.,]\\d+)?)\\s?(km|m|mi|miles?|ft|feet|yd)(?![\\p{L}\\d])", RegexOption.IGNORE_CASE)
    private val EXIT = Regex("(\\d+)\\s?-?\\s?(?:st|nd|rd|th|ą|ąjį|as|asis)?\\s+(?:exit|išvaž)|(?:exit|išvaž\\p{L}*)\\s+(\\d+)", RegexOption.IGNORE_CASE)

    fun metres(s: String): Int? {
        val (n, u) = DISTANCE.find(s)?.destructured ?: return null
        val v = n.replace(',', '.').toDoubleOrNull() ?: return null
        return (v * when (u.lowercase()) { "km" -> 1000.0; "m" -> 1.0; "ft", "feet" -> 0.3048; "yd" -> 0.9144; else -> 1609.344 }).roundToInt()
    }

    fun turn(text: String): String? {
        val s = " " + text.lowercase().replace('_', ' ').replace('-', ' ') + " "
        fun has(vararg w: String) = w.any { it in s }
        val left = has(" left", "kair")
        val right = has(" right", "dešin")
        if (has("roundabout", "žied")) return "RNDB"
        if (has("u turn", "uturn", "apsisuk")) return if (right) "TRU" else "TU"
        if (left == right) return null // neither side, or both
        return when {
            has("keep", "laiky", "exit", "išvaž", "merge", "ramp") -> if (left) "KL" else "KR"
            has("sharp", "stači") -> if (left) "TSHL" else "TSHR"
            has("slight", "šiek tiek", "bear") -> if (left) "TSLL" else "TSLR"
            else -> if (left) "TL" else "TR"
        }
    }

    /** [texts]: lines of the notification, [icons]: resource names of its pictures. */
    fun parse(texts: List<String>, icons: List<String>): Nav? {
        val at = texts.firstOrNull { metres(it) != null } ?: return null
        val how = icons.firstNotNullOfOrNull(::turn)
        val by = texts.firstOrNull { turn(it) != null }
        val turn = how ?: by?.let(::turn) ?: return null
        val exit = if (turn != "RNDB") 0 else texts.firstNotNullOfOrNull { t ->
            EXIT.find(t)?.groupValues?.drop(1)?.firstOrNull { it.isNotEmpty() }?.toIntOrNull() } ?: 0
        val road = texts.firstOrNull { it != at && it != by && metres(it) == null && it.any(Char::isLetter) && !it.equals("Waze", true) }.orEmpty()
        return Nav(turn, exit.coerceIn(0, 20), metres(at)!!, road.trim().take(80))
    }
}
