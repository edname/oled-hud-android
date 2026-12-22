package io.github.edname.oledhud

import android.content.Context

/** Settings. Brightness, size, position and colour per mode; brightness also per day / night. */
class Prefs(c: Context) {
    companion object {
        const val AUTO = "auto"
        val COLORS = intArrayOf(
            0xFFFFFFFF.toInt(), 0xFF00E676.toInt(), 0xFF40C4FF.toInt(),
            0xFFFFC400.toInt(), 0xFFFF5252.toInt(),
        )
    }

    private val p = c.getSharedPreferences("hud", Context.MODE_PRIVATE)
    private fun set(key: String, v: Int) = p.edit().putInt(key, v).apply()

    /** "auto" or a Mode name. */
    var modeChoice: String
        get() = p.getString("mode", AUTO)!!
        set(v) = p.edit().putString("mode", v).apply()

    var autoNight: Boolean
        get() = p.getBoolean("autoNight", true)
        set(v) = p.edit().putBoolean("autoNight", v).apply()

    /** Go dark when the ignition is off. Off by default: the HUD is always lit. */
    var autoSleep: Boolean
        get() = p.getBoolean("autoSleep", false)
        set(v) = p.edit().putBoolean("autoSleep", v).apply()

    /** Show the speed limit from the OsmAnd map. */
    var showLimit: Boolean
        get() = p.getBoolean("showLimit", true)
        set(v) = p.edit().putBoolean("showLimit", v).apply()

    /** Show the route guided by OsmAnd. */
    var showRoute: Boolean
        get() = p.getBoolean("showRoute", true)
        set(v) = p.edit().putBoolean("showRoute", v).apply()

    /** Show the turns sent by OLED HUD Link on the main phone. Off by default: it uses the local network. */
    var showCar: Boolean
        get() = p.getBoolean("showCar", false)
        set(v) = p.edit().putBoolean("showCar", v).apply()

    var filesAsked: Boolean
        get() = p.getBoolean("filesAsked", false)
        set(v) = p.edit().putBoolean("filesAsked", v).apply()

    /** In windshield mode the phone lies with its other side towards the glass. */
    var glassTurned: Boolean
        get() = p.getBoolean("glassTurned", false)
        set(v) = p.edit().putBoolean("glassTurned", v).apply()

    fun brightness(m: Mode, night: Boolean) = p.getInt("br_${m}_$night", when {
        !night -> 100
        m == Mode.GLASS -> 45
        else -> 25
    }).coerceIn(Brightness.least(m == Mode.GLASS), 100)
    fun setBrightness(m: Mode, night: Boolean, v: Int) = set("br_${m}_$night", v.coerceIn(Brightness.least(m == Mode.GLASS), 100))

    fun size(m: Mode) = p.getInt("size_$m", 100)
    fun setSize(m: Mode, v: Int) = set("size_$m", v)

    /** Offset, -100 to 100 % of the free space. */
    fun posX(m: Mode) = p.getInt("x_$m", 0)
    fun setPosX(m: Mode, v: Int) = set("x_$m", v)
    fun posY(m: Mode) = p.getInt("y_$m", 0)
    fun setPosY(m: Mode, v: Int) = set("y_$m", v)

    fun color(m: Mode) = p.getInt("color_$m", if (m == Mode.GLASS) COLORS[1] else COLORS[0])
    fun setColor(m: Mode, v: Int) = set("color_$m", v)
}
