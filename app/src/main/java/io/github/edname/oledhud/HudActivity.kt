package io.github.edname.oledhud

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.GnssStatus
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.BatteryManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.Toast
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * The HUD screen. Swipe up / down: brightness, long press: settings.
 * GPS and sensors run only while the screen is visible and awake.
 */
class HudActivity : Activity(), SensorEventListener, LocationListener {
    lateinit var prefs: Prefs
    private lateinit var hud: HudView
    private lateinit var panel: SettingsPanel
    private lateinit var awake: AwakeRule
    private val handler = Handler(Looper.getMainLooper())
    private val sensors by lazy { getSystemService(SensorManager::class.java) }
    private val gps by lazy { getSystemService(LocationManager::class.java) }

    private val tilt = Tilt()
    private val ambient = Ambient()
    private var fix: Location? = null
    private val follow = Follow()
    private val followCar = Follow()
    private var satellites: Int? = null
    private val gnss = object : GnssStatus.Callback() {
        override fun onSatelliteStatusChanged(s: GnssStatus) {
            satellites = (0 until s.satelliteCount).count { s.getCn0DbHz(it) > 0f }
        }
    }
    lateinit var osmand: OsmAndLink
        private set
    lateinit var car: CarLink
        private set
    lateinit var maps: OsmMaps
        private set
    private var measuring = false
    private var gpsOn = false
    private var toastUntil = 0L
    private var startedAt = 0L
    private var hot: String? = null

    private fun now() = SystemClock.elapsedRealtime()

    val mode: Mode
        get() = if (prefs.modeChoice == Prefs.AUTO) tilt.mode else Mode.valueOf(prefs.modeChoice)
    val night: Boolean
        get() = prefs.autoNight && ambient.night

    private val power = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            if (i.action == Intent.ACTION_BATTERY_CHANGED) {
                awake.power(i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0, now())
                val t = i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10
                hot = if (t >= 45) getString(R.string.warn_hot, t) else null
                refresh()
            }
        }
    }

    private val tick = object : Runnable {
        override fun run() {
            refresh()
            handler.postDelayed(this, 500)
        }
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        prefs = Prefs(this)
        awake = AwakeRule(PowerService.charging(this), now(), prefs.autoSleep)
        maps = OsmMaps(this)
        osmand = OsmAndLink(this)
        car = CarLink(this)
        hud = HudView(this)
        panel = SettingsPanel(this) { refresh() }
        setContentView(FrameLayout(this).apply {
            addView(hud, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            addView(panel.view, panel.params())
        })
        gestures()
        PowerService.start(this)
        if (!hasGps()) askGps()
        else if (prefs.showLimit && !maps.allowed() && !prefs.filesAsked) askFiles()
    }

    fun hasGps() = checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    fun askGps() = requestPermissions(
        arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION), 1)

    fun askFiles() = requestPermissions(arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE), 2)

    override fun onRequestPermissionsResult(code: Int, names: Array<out String>, res: IntArray) {
        super.onRequestPermissionsResult(code, names, res)
        // Asked by itself only until answered, then there is a button in settings. Empty list: dismissed without an answer.
        if (code == 2 && res.isNotEmpty()) prefs.filesAsked = true
        scanMaps()
        refresh()
        panel.rebuild()
    }

    override fun onNewIntent(i: Intent?) {
        super.onNewIntent(i)
        touched()
    }

    override fun onStart() {
        super.onStart()
        startedAt = now()
        awake.power(PowerService.charging(this), now())
        touched()
        registerReceiver(power, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        handler.post(tick)
        scanMaps()
    }

    private fun scanMaps() = maps.update(null) { refresh(); panel.rebuild() }

    /** Permission dialog inside OsmAnd (5.5+). */
    fun askRoute() {
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(osmand.requestIntent(), 3)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, R.string.osmand_plugin_path, Toast.LENGTH_LONG).show()
            osmand.open()
        }
    }

    override fun onDestroy() {
        maps.close()
        osmand.close()
        super.onDestroy()
    }

    override fun onStop() {
        handler.removeCallbacks(tick)
        unregisterReceiver(power)
        // So that the screen has the system brightness from the moment it turns on (Brightness.WAKE_MS).
        light(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE)
        measure(false)
        osmand.stop()
        car.stop()
        super.onStop()
    }

    @Suppress("DEPRECATION")
    override fun onWindowFocusChanged(has: Boolean) {
        super.onWindowFocusChanged(has)
        if (has) window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
            View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
            View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
    }

    /** Back closes the settings; it does not leave the HUD. */
    @Deprecated("Deprecated in Java")
    @SuppressLint("GestureBackNavigation")
    override fun onBackPressed() {
        if (panel.open) panel.show(false)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun gestures() {
        var startLevel = 0
        val g = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean {
                startLevel = prefs.brightness(mode, night)
                return true
            }

            override fun onScroll(e1: MotionEvent?, e2: MotionEvent, dx: Float, dy: Float): Boolean {
                val from = e1 ?: return false
                val d = if (hud.turned) e2.y - from.y else from.y - e2.y
                if (abs(d) < abs(from.x - e2.x)) return false
                val v = (startLevel + 100 * d / hud.height).roundToInt().coerceIn(Brightness.least(mode == Mode.GLASS), 100)
                prefs.setBrightness(mode, night, v)
                hud.toast = getString(R.string.toast_brightness, v)
                toastUntil = now() + 1_500
                panel.rebuild()
                refresh()
                return true
            }

            override fun onSingleTapUp(e: MotionEvent): Boolean {
                if (panel.open) panel.show(false)
                return true
            }

            override fun onLongPress(e: MotionEvent) = panel.show(true)
        })
        hud.setOnTouchListener { _, e ->
            touched()
            refresh()
            g.onTouchEvent(e)
        }
    }

    private fun shownSpeed(t: Long): Int? {
        val f = fix ?: return null
        return Speed.shown(if (f.hasSpeed()) f.speed else null, t - f.elapsedRealtimeNanos / 1_000_000)
    }

    fun setAutoSleep(on: Boolean) {
        prefs.autoSleep = on
        touched() // so that the screen does not go dark at once when enabled on battery
        awake.autoSleep = on
    }

    private fun touched() = now().let { awake.touch(it, searching = shownSpeed(it) == null) }

    private fun refresh() {
        val t = now()
        val on = awake.awake(t)
        if (on == hud.asleep) Log.i(PowerService.TAG, if (on) "awake" else "asleep")
        measure(on)
        if (on && prefs.showRoute) osmand.start { refresh(); panel.rebuild() } else osmand.stop()
        if (on && prefs.showCar) car.start { refresh(); panel.rebuild() } else car.stop()
        if (!on && panel.open) panel.show(false)

        val m = mode
        val level = prefs.brightness(m, night)
        hud.apply {
            asleep = !on
            mode = m
            turned = if (m == Mode.GLASS) prefs.glassTurned else tilt.upsideDown
            this.level = level
            colorArgb = prefs.color(m)
            sizePct = prefs.size(m)
            posX = prefs.posX(m)
            posY = prefs.posY(m)
            speed = shownSpeed(t)
            val r = osmand.route(t)
            val lost = follow.lost(r, speed)
            // While Waze navigates, OsmAnd turns stay hidden: two different routes would confuse.
            val n = car.news(t)
            val carLost = followCar.lost(n?.route, speed, coarse = true) || n?.card?.frozen(speed) == true
            card = n?.card.takeUnless { carLost }
            route = if (n != null) n.route.takeUnless { carLost } else r.takeUnless { lost }
            warning = hot ?: when {
                n != null && carLost -> getString(R.string.warn_waze)
                n != null && n.test -> getString(R.string.warn_test)
                n == null && lost -> getString(R.string.warn_lagging)
                else -> null
            }
            limitSpace = prefs.showLimit && maps.ready
            limit = if (limitSpace) maps.limit(t) else null
            hint = when {
                !hasGps() -> getString(R.string.hint_no_permission)
                !gpsOn -> getString(R.string.hint_location_off)
                else -> satellites?.let { resources.getQuantityString(R.plurals.hint_searching, it, it) } ?: getString(R.string.hint_searching)
            }
            if (t > toastUntil) toast = null
            notice = getString(R.string.notice_osmand).takeIf { osmand.state == OsmAndLink.State.DENIED && (speed ?: 0) == 0 && !panel.open }
            minute = t / 60_000
            invalidate()
        }
        panel.turn(hud.turned)

        val keep = WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        if (on) window.addFlags(keep) else window.clearFlags(keep)
        light(when {
            t - startedAt < Brightness.WAKE_MS -> WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            on -> Brightness.screen(level)
            else -> 0.0f
        })
    }

    private fun light(want: Float) {
        if (window.attributes.screenBrightness != want) window.attributes = window.attributes.apply { screenBrightness = want }
    }

    // --- Measurements

    private fun measure(on: Boolean) {
        if (on != measuring) {
            measuring = on
            if (on) {
                for (type in intArrayOf(Sensor.TYPE_ACCELEROMETER, Sensor.TYPE_LIGHT)) {
                    sensors.getDefaultSensor(type)?.let { sensors.registerListener(this, it, SensorManager.SENSOR_DELAY_UI) }
                }
            } else sensors.unregisterListener(this)
        }
        val wantGps = on && hasGps() && gps.isProviderEnabled(LocationManager.GPS_PROVIDER)
        if (wantGps != gpsOn) {
            if (wantGps) startGps() else {
                gps.removeUpdates(this)
                gps.unregisterGnssStatusCallback(gnss)
                satellites = null
            }
            gpsOn = wantGps
        }
    }

    @SuppressLint("MissingPermission") // checked in measure()
    private fun startGps() {
        gps.registerGnssStatusCallback(gnss, handler)
        gps.requestLocationUpdates(LocationManager.GPS_PROVIDER, 200L, 0f, this, Looper.getMainLooper())
    }

    override fun onLocationChanged(l: Location) {
        val lost = shownSpeed(now()) == null
        fix = l
        for (f in arrayOf(follow, followCar)) f.moved(if (l.hasSpeed()) l.speed else 0f, l.elapsedRealtimeNanos / 1_000_000)
        if (lost && shownSpeed(now()) != null) {
            Log.i(PowerService.TAG, "GPS fix, satellites $satellites")
            awake.found(now())
        }
        if (prefs.showLimit) maps.update(l) { refresh() }
        refresh()
    }

    // Android 8-9 calls these, but its interface has no default implementations yet.
    @Deprecated("Deprecated in Java")
    override fun onStatusChanged(p: String?, s: Int, e: Bundle?) {}
    override fun onProviderEnabled(p: String) {}
    override fun onProviderDisabled(p: String) {}

    override fun onSensorChanged(e: SensorEvent) {
        val changed = when (e.sensor.type) {
            Sensor.TYPE_ACCELEROMETER -> tilt.add(e.values[0], e.values[1], e.values[2], now())
            Sensor.TYPE_LIGHT -> ambient.add(e.values[0], now())
            else -> false
        }
        if (changed) {
            Log.i(PowerService.TAG, "mode $mode, night $night, upside down ${tilt.upsideDown}")
            panel.rebuild()
            refresh()
        }
    }

    override fun onAccuracyChanged(s: Sensor?, a: Int) {}
}
