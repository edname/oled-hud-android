package io.github.edname.oledhud.link

import org.junit.Assert.*
import org.junit.Test

class WazeTextTest {
    @Test fun distances() {
        for ((s, m) in mapOf("200 m" to 200, "Po 1,2 km sukite" to 1200, "In 0.5 mi" to 805, "500 ft" to 152, "300m" to 300)) assertEquals(s, m, WazeText.metres(s))
        for (s in listOf("Waze", "12 min", "10:45", "5 minutes", "3 mln", "A1")) assertNull(s, WazeText.metres(s))
    }

    @Test fun turns() {
        for ((s, t) in mapOf("Sukite dešinėn" to "TR", "Turn left" to "TL", "Keep right" to "KR", "Laikykitės kairės" to "KL", "big_direction_right" to "TR",
            "Exit right" to "KR", "At the roundabout, take the 2nd exit" to "RNDB", "Žiede sukite į 3 išvažiavimą" to "RNDB", "Apsisukite" to "TU",
            "Slight left" to "TSLL", "Sharp right" to "TSHR")) assertEquals(s, t, WazeText.turn(s))
        for (s in listOf("Waze", "Važiuokite tiesiai", "Keep left, then right", "Bright street", "Navigation is on")) assertNull(s, WazeText.turn(s))
    }

    @Test fun wholeNotification() {
        assertEquals(Nav("TR", 0, 200, "Savanorių pr."), WazeText.parse(listOf("200 m", "Sukite dešinėn", "Savanorių pr."), emptyList()))
        assertEquals(Nav("RNDB", 2, 350, ""), WazeText.parse(listOf("In 350 m at the roundabout take the 2nd exit"), emptyList()))
        assertEquals("TL", WazeText.parse(listOf("1.5 km", "A1"), listOf("big_direction_left"))!!.turn)
        assertNull(WazeText.parse(listOf("Waze", "Navigation is on. Tap to open"), listOf("notification_icon")))
        assertNull(WazeText.parse(listOf("200 m", "Savanorių pr."), emptyList()))
    }
}
