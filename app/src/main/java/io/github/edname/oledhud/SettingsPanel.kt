package io.github.edname.oledhud

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView

/** Settings on the right; the HUD stays visible on the left and changes at once. Never mirrored. */
@SuppressLint("SetTextI18n", "UseSwitchCompatOrMaterialCode")
class SettingsPanel(private val a: HudActivity, private val changed: () -> Unit) {
    private val box = LinearLayout(a).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(12), dp(16), dp(16))
    }
    val view = ScrollView(a).apply {
        setBackgroundColor(0xFF161616.toInt())
        addView(box)
        visibility = View.GONE
    }
    val open get() = view.visibility == View.VISIBLE
    private var dragging = false

    private fun dp(v: Int) = (v * a.resources.displayMetrics.density).toInt()
    private fun s(id: Int) = a.getString(id)
    fun params() = FrameLayout.LayoutParams(dp(360), MATCH_PARENT, Gravity.END)

    fun show(on: Boolean) {
        view.visibility = if (on) View.VISIBLE else View.GONE
        rebuild()
    }

    /** Phone standing the other way up: settings turn with the picture and stay on the right of the user. */
    fun turn(on: Boolean) {
        val r = if (on) 180f else 0f
        if (view.rotation == r) return
        view.rotation = r
        view.layoutParams = params().apply { gravity = if (on) Gravity.START else Gravity.END }
    }

    fun rebuild() {
        if (!open || dragging) return
        box.removeAllViews()
        val p = a.prefs
        val m = a.mode

        button(s(R.string.close)) { show(false) }

        title(s(R.string.mode))
        row(
            choice(s(R.string.mode_auto), p.modeChoice == Prefs.AUTO) { p.modeChoice = Prefs.AUTO },
            choice(s(R.string.mode_screen), p.modeChoice == Mode.DIRECT.name) { p.modeChoice = Mode.DIRECT.name },
            choice(s(R.string.mode_glass), p.modeChoice == Mode.GLASS.name) { p.modeChoice = Mode.GLASS.name },
        )

        val night = a.night
        title(s(if (m == Mode.GLASS) R.string.look_glass else R.string.look_screen))
        slider(s(if (night) R.string.brightness_night else R.string.brightness_day), Brightness.least(m == Mode.GLASS), 100, p.brightness(m, night)) { p.setBrightness(m, night, it) }
        slider(s(R.string.size), 40, 100, p.size(m)) { p.setSize(m, it) }
        slider(s(R.string.pos_x), -100, 100, p.posX(m)) { p.setPosX(m, it) }
        slider(s(R.string.pos_y), -100, 100, p.posY(m)) { p.setPosY(m, it) }
        colors(m)
        if (m == Mode.GLASS) switch(s(R.string.glass_turned), p.glassTurned) { p.glassTurned = it }
        switch(s(R.string.auto_night), p.autoNight) { p.autoNight = it }
        switch(s(R.string.auto_sleep), p.autoSleep) { a.setAutoSleep(it) }

        title(s(R.string.speed_limit))
        switch(s(R.string.show_limit), p.showLimit) { p.showLimit = it }
        if (p.showLimit) {
            if (!a.maps.allowed()) button(s(R.string.allow_maps)) { a.askFiles() }
            label(a.maps.status, 12f)
            label(s(R.string.limit_note), 12f)
        }

        title(s(R.string.waze))
        switch(s(R.string.show_waze), p.showCar) { p.showCar = it }
        if (p.showCar) label(s(if (a.car.news(SystemClock.elapsedRealtime()) != null) R.string.waze_on else R.string.waze_off), 12f)

        title(s(R.string.route))
        switch(s(R.string.show_route), p.showRoute) { p.showRoute = it }
        if (p.showRoute) {
            if (a.osmand.state == OsmAndLink.State.DENIED) button(s(R.string.allow_route)) { a.askRoute() }
            label(when (a.osmand.state) {
                OsmAndLink.State.NO_APP -> s(R.string.osmand_missing)
                OsmAndLink.State.DENIED -> s(R.string.osmand_denied)
                OsmAndLink.State.NO_ROUTE -> s(R.string.osmand_no_route)
                OsmAndLink.State.ROUTE -> s(R.string.osmand_route)
                else -> s(R.string.osmand_connecting)
            }, 12f)
            if (a.osmand.app != null) button(s(R.string.open_osmand)) { a.osmand.open() }
        }

        title(s(R.string.permissions))
        if (!a.hasGps()) button(s(R.string.allow_gps)) { a.askGps() }
        if (!a.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(a.packageName)) {
            button(s(R.string.allow_background)) {
                @SuppressLint("BatteryLife")
                val i = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${a.packageName}"))
                a.startActivity(i)
            }
        }
        if (Build.VERSION.SDK_INT >= 29 && !Settings.canDrawOverlays(a)) {
            button(s(R.string.allow_overlay)) {
                a.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${a.packageName}")))
            }
        }
        button(s(R.string.phone_settings)) { a.startActivity(Intent(Settings.ACTION_SETTINGS)) }
        label("${s(R.string.app_name)} ${a.packageManager.getPackageInfo(a.packageName, 0).versionName}", 12f)
    }

    private fun apply(f: () -> Unit) {
        f()
        changed()
        rebuild()
    }

    private fun label(s: String, size: Float) = TextView(a).apply {
        text = s
        textSize = size
        setTextColor(0xFFB0B0B0.toInt())
        setPadding(0, dp(8), 0, 0)
        box.addView(this)
    }

    private fun title(s: String) = label(s, 16f).apply { setTextColor(Color.WHITE); setPadding(0, dp(18), 0, dp(2)) }

    private fun button(s: String, f: () -> Unit) = box.addView(Button(a).apply {
        text = s
        isAllCaps = false
        setOnClickListener { f() }
    }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))

    private fun choice(s: String, on: Boolean, f: () -> Unit) = Button(a).apply {
        text = s
        isAllCaps = false
        alpha = if (on) 1f else 0.45f
        isSelected = on
        setOnClickListener { apply(f) }
    }

    private fun row(vararg v: View) = box.addView(LinearLayout(a).apply {
        v.forEach { addView(it, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)) }
    })

    private fun slider(name: String, min: Int, max: Int, value: Int, set: (Int) -> Unit) {
        val l = label("$name: $value", 14f)
        box.addView(SeekBar(a).apply {
            this.max = max - min
            progress = value - min
            contentDescription = name
            setPadding(dp(16), dp(10), dp(16), dp(10))
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar, v: Int, user: Boolean) {
                    if (!user) return
                    set(v + min)
                    l.text = "$name: ${v + min}"
                    changed()
                }
                override fun onStartTrackingTouch(s: SeekBar) { dragging = true }
                override fun onStopTrackingTouch(s: SeekBar) { dragging = false }
            })
        })
    }

    private fun switch(name: String, on: Boolean, set: (Boolean) -> Unit) = box.addView(Switch(a).apply {
        text = name
        isChecked = on
        setTextColor(0xFFD8D8D8.toInt())
        minHeight = dp(48)
        setOnCheckedChangeListener { _, v -> apply { set(v) } }
    })

    private fun colors(m: Mode) {
        label(s(R.string.color), 14f)
        val names = a.resources.getStringArray(R.array.colors)
        box.addView(LinearLayout(a).apply {
            Prefs.COLORS.forEachIndexed { i, c ->
                addView(View(a).apply {
                    contentDescription = names[i]
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(c)
                        if (c == a.prefs.color(m)) setStroke(dp(4), 0xFF1A73E8.toInt())
                    }
                    setOnClickListener { apply { a.prefs.setColor(m, c) } }
                }, LinearLayout.LayoutParams(dp(44), dp(44)).apply { marginEnd = dp(14); topMargin = dp(6) })
            }
        })
    }
}
