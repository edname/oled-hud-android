package io.github.edname.oledhud.link

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.content.ComponentName
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONObject

class MainActivity : Activity() {
    private lateinit var status: TextView
    private val handler = Handler(Looper.getMainLooper())
    private var demo = -1

    private val tick = object : Runnable {
        override fun run() {
            if (demo >= 0) {
                val on = demo > 0
                Link.send(JSONObject().put("src", "test").put("on", on).put("turn", "TR").put("m", demo).put("road", getString(R.string.test)))
                demo = if (on) (demo - 20).coerceAtLeast(0) else -1
            }
            show()
            handler.postDelayed(this, 1_000)
        }
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        status = TextView(this).apply { textSize = 17f; setTextIsSelectable(true) }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            val d = (16 * resources.displayMetrics.density).toInt()
            setPadding(d, d, d, d)
            addView(status)
        }
        fun button(s: String, f: () -> Unit) = box.addView(Button(this).apply { text = s; isAllCaps = false; setOnClickListener { f() } }, LinearLayout.LayoutParams(MATCH_PARENT, -2))
        button(getString(R.string.allow)) { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
        button(getString(R.string.app_info)) { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))) }
        button(getString(R.string.send_test)) { demo = 300 }
        setContentView(ScrollView(this).apply { addView(box) })
        // Only so that the notification with the Stop button can be seen; it works without it too.
        if (Build.VERSION.SDK_INT >= 33 && b == null) requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 1)
    }

    override fun onStart() {
        super.onStart()
        Link.start()
        LinkService.start(this)
        if (WazeListener.allowed(this) && !WazeListener.connected)
            NotificationListenerService.requestRebind(ComponentName(this, WazeListener::class.java))
        handler.post(tick)
    }

    override fun onStop() {
        handler.removeCallbacks(tick)
        demo = -1
        super.onStop()
    }

    private fun show() {
        val huds = Link.huds()
        val nav = WazeListener.nav
        status.text = listOfNotNull(
            if (huds.isEmpty()) getString(R.string.hud_none) else getString(R.string.hud_found, huds.joinToString()),
            getString(if (LinkService.running) R.string.background_on else R.string.background_off),
            getString(if (!WazeListener.allowed(this)) R.string.access_no else if (WazeListener.connected) R.string.access_yes else R.string.access_wait),
            if (Link.fromCar()) getString(R.string.from_car) else nav?.let { getString(R.string.turn, it.turn, it.metres, it.road) } ?: getString(R.string.turn_none),
            Link.error?.let { getString(R.string.error, it) },
            "\n" + getString(R.string.last, WazeListener.seen ?: getString(R.string.last_none)),
        ).joinToString("\n")
    }
}
