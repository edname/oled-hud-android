package io.github.edname.oledhud.link

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.Icon
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.RemoteViews
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject

/**
 * Reads the notification of Waze only. Android offers the notifications of every app; all others are dropped in the first
 * line below: not read, not stored, not sent. Waze texts are not stored either.
 */
class WazeListener : NotificationListenerService() {
    companion object {
        private const val WAZE = "com.waze"
        /** For tests over adb: cmd notification post. The HUD marks such turns as TEST. */
        private const val SHELL = "com.android.shell"
        private const val MAX_RAW = 1_100

        @Volatile var connected = false
            private set
        @Volatile var seen: String? = null
            private set
        @Volatile var nav: Nav? = null
            private set

        fun allowed(c: Context) = Settings.Secure.getString(c.contentResolver, "enabled_notification_listeners").orEmpty()
            .split(':').any { ComponentName.unflattenFromString(it)?.packageName == c.packageName }
    }

    private val handler = Handler(Looper.getMainLooper())
    private var key: String? = null
    private var src = "waze"
    private var lastRaw = ""

    private val repeat = object : Runnable {
        override fun run() {
            sendNav()
            handler.postDelayed(this, 1_000)
        }
    }

    override fun onListenerConnected() {
        connected = true
        Link.start()
        handler.removeCallbacks(repeat)
        handler.post(repeat)
        try { activeNotifications?.forEach(::onNotificationPosted) } catch (_: SecurityException) {}
    }

    override fun onListenerDisconnected() {
        connected = false
        handler.removeCallbacks(repeat)
    }

    override fun onDestroy() {
        connected = false
        handler.removeCallbacks(repeat)
        super.onDestroy()
    }

    override fun onNotificationPosted(n: StatusBarNotification) {
        if (n.packageName != WAZE && n.packageName != SHELL) return
        val from = if (n.packageName == WAZE) "waze" else "test"
        val texts = LinkedHashSet<String>()
        val icons = LinkedHashSet<String>()
        val raw = JSONObject()
        try { describe(n, texts, icons, raw) } catch (e: Exception) { raw.put("error", "$e") }
        record(raw, from)
        val v = WazeText.parse(texts.toList(), icons.toList())
        // Waze can have several notifications; another one without a turn does not end the navigation.
        if (v == null && key != null && n.key != key) return
        seen = (texts + icons).joinToString("\n")
        key = n.key
        src = from
        val had = nav != null
        nav = v
        if (v != null) sendNav() else if (had) sendOff()
    }

    override fun onNotificationRemoved(n: StatusBarNotification) {
        if (n.key != key) return
        key = null
        nav = null
        sendOff()
    }

    private fun sendOff() = Link.send(JSONObject().put("src", src).put("on", false))

    private fun sendNav() {
        val v = nav ?: return
        Link.send(JSONObject().put("src", src).put("on", true).put("turn", v.turn).put("exit", v.exit).put("m", v.metres).put("road", v.road))
    }

    private fun record(raw: JSONObject, from: String) {
        val s = raw.toString()
        if (s == lastRaw) return
        lastRaw = s
        Link.sendRaw(JSONObject().put("src", from).put("raw", s.take(MAX_RAW)))
    }

    // --- Everything visible in the notification

    private fun describe(n: StatusBarNotification, texts: MutableSet<String>, icons: MutableSet<String>, raw: JSONObject) {
        val x = n.notification
        raw.put("id", n.id).put("ch", x.channelId).put("cat", x.category)
        fun text(v: CharSequence?) { v?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { texts += it.take(200) } }
        for (k in arrayOf(Notification.EXTRA_TITLE, Notification.EXTRA_TEXT, Notification.EXTRA_BIG_TEXT, Notification.EXTRA_SUB_TEXT, Notification.EXTRA_INFO_TEXT))
            text(x.extras.getCharSequence(k))
        text(x.tickerText)
        raw.put("large", icon(x.getLargeIcon(), icons)).put("small", icon(x.smallIcon, icons))
        @Suppress("DEPRECATION")
        for (v in arrayOf("view" to x.contentView, "big" to x.bigContentView, "up" to x.headsUpContentView)) v.second?.let { raw.put(v.first, views(it, texts)) }
        raw.put("texts", JSONArray(texts.toList()))
        raw.put("extras", bundle(x.extras, 0))
    }

    private fun icon(i: Icon?, icons: MutableSet<String>): String? {
        if (i == null) return null
        if (i.type == Icon.TYPE_RESOURCE) {
            val name = try { createPackageContext(i.resPackage, 0).resources.getResourceEntryName(i.resId) } catch (_: Exception) { return "res ${i.resId}" }
            icons += name
            return name
        }
        return "type ${i.type} " + picture(i.loadDrawable(this))
    }

    /** A 16×16 black and white outline of the picture in hex, to recognise the arrows later. */
    private fun picture(d: Drawable?): String {
        if (d == null) return "none"
        val b = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
        val old = d.copyBounds()
        d.setBounds(0, 0, 16, 16)
        d.draw(Canvas(b))
        d.bounds = old
        val px = IntArray(256).also { b.getPixels(it, 0, 16, 0, 0, 16, 16) }
        val solid = px.all { Color.alpha(it) > 128 }
        val on = px.map { if (solid) Color.red(it) + Color.green(it) + Color.blue(it) > 384 else Color.alpha(it) > 128 }
        return on.chunked(4).joinToString("") { q -> q.fold(0) { a, v -> a * 2 + if (v) 1 else 0 }.toString(16) }
    }

    private fun views(r: RemoteViews, texts: MutableSet<String>): JSONArray {
        val out = JSONArray()
        fun walk(v: View) {
            if (v.visibility != View.VISIBLE) return
            val id = try { v.resources.getResourceEntryName(v.id) } catch (_: Exception) { "" }
            when (v) {
                is TextView -> v.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { texts += it.take(200); out.put("$id=${it.take(100)}") }
                is ImageView -> if (v.drawable != null) out.put("$id:${picture(v.drawable)}")
                is ViewGroup -> for (i in 0 until v.childCount) walk(v.getChildAt(i))
            }
        }
        try { walk(r.apply(this, null)) } catch (e: Exception) { out.put("$e".take(120)) }
        return out
    }

    @Suppress("DEPRECATION")
    private fun bundle(b: Bundle, depth: Int): JSONObject = JSONObject().apply {
        for (k in b.keySet()) when (val v = try { b.get(k) } catch (_: Exception) { null }) {
            null -> {}
            is Bundle -> if (depth < 3) put(k, bundle(v, depth + 1))
            is Boolean, is Int, is Long -> put(k, v)
            is CharSequence -> put(k, v.toString().take(200))
            else -> put(k, v.javaClass.simpleName)
        }
    }
}
