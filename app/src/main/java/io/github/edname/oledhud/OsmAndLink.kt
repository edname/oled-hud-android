package io.github.edname.oledhud

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.os.Parcel
import android.os.SystemClock
import android.util.Log

/**
 * Route from OsmAnd running on the same phone, through its public interface (AIDL V2, getAppInfo).
 * OsmAnd plans and guides the route, the HUD only asks what the next turn is.
 */
class OsmAndLink(private val c: Context) {
    companion object {
        private val PACKAGES = arrayOf("net.osmand", "net.osmand.plus")
        private const val SERVICE = "net.osmand.aidl.OsmandAidlServiceV2"
        private const val INTERFACE = "net.osmand.aidlapi.IOsmAndAidlInterface"
        /** Number of getAppInfo in the interface; the same in 5.4 and 5.5, new methods are added at the end. */
        private const val GET_APP_INFO = 79
        private const val ROUTE_POLL_MS = 700L
        private const val IDLE_POLL_MS = 3_000L
        private const val STALE_MS = 5_000L
    }

    enum class State { OFF, NO_APP, CONNECTING, DENIED, NO_ROUTE, ROUTE }

    // Main thread only
    var state = State.OFF
        private set
    private var route: Route? = null
    private var routeAt = 0L
    private var changed: (() -> Unit)? = null
    private var bound = false
    private var triedAt = 0L
    private val main = Handler(Looper.getMainLooper())

    private val thread = HandlerThread("osmand").apply { start() }
    private val worker = Handler(thread.looper)
    @Volatile private var service: IBinder? = null

    val app: String? get() = PACKAGES.firstOrNull { c.packageManager.getLaunchIntentForPackage(it) != null }
    fun route(now: Long) = if (now - routeAt > STALE_MS) null else route

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(n: ComponentName, b: IBinder) {
            service = b
            worker.removeCallbacks(poll)
            worker.post(poll)
        }
        override fun onServiceDisconnected(n: ComponentName) {
            service = null
            route = null
            set(State.CONNECTING)
        }
    }

    private val poll = object : Runnable {
        override fun run() {
            val b = service ?: return
            var r: Route? = null
            var s: State? = null
            try {
                val info = ask(b)
                r = info?.let(::read)
                s = if (info == null) State.DENIED else if (r == null) State.NO_ROUTE else State.ROUTE
            } catch (e: Exception) {
                Log.w(PowerService.TAG, "OsmAnd: $e")
            }
            main.post {
                if (!bound) return@post
                if (s != null) { route = r; routeAt = SystemClock.elapsedRealtime(); set(s) }
            }
            worker.postDelayed(this, if (r != null) ROUTE_POLL_MS else IDLE_POLL_MS)
        }
    }

    fun start(onChange: () -> Unit) {
        changed = onChange
        val t = SystemClock.elapsedRealtime()
        if (bound || state == State.NO_APP && t - triedAt < 30_000) return
        triedAt = t
        val p = app ?: return set(State.NO_APP)
        // WAIVE_PRIORITY: the HUD alone need not keep OsmAnd in memory; while guiding it stays alive by itself.
        bound = c.bindService(Intent(SERVICE).setPackage(p), connection, Context.BIND_AUTO_CREATE or Context.BIND_WAIVE_PRIORITY)
        if (!bound) c.unbindService(connection)
        set(if (bound) State.CONNECTING else State.NO_APP)
    }

    fun stop() {
        if (bound) c.unbindService(connection)
        bound = false
        service = null
        route = null
        worker.removeCallbacks(poll)
        state = State.OFF
    }

    fun close() {
        stop()
        thread.quitSafely()
    }

    private fun set(s: State) {
        if (state == s) return
        state = s
        Log.i(PowerService.TAG, "OsmAnd: $s")
        changed?.invoke()
    }

    /** Null: OsmAnd does not share data with this app. */
    private fun ask(b: IBinder): Bundle? {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        try {
            data.writeInterfaceToken(INTERFACE)
            check(b.transact(GET_APP_INFO, data, reply, 0)) { "unknown interface" }
            reply.readException()
            return if (reply.readInt() == 0) null else reply.readBundle(javaClass.classLoader)
        } finally {
            reply.recycle()
            data.recycle()
        }
    }

    @Suppress("DEPRECATION")
    private fun read(info: Bundle): Route? {
        val t = info.getBundle("turnInfo") ?: return null
        return Route.parse(t.keySet().associateWith { t.get(it) }, info.getInt("leftDistance"))
    }

    /** OsmAnd 5.5+ has a permission dialog; in older versions access is allowed in its own settings. */
    fun requestIntent(): Intent = Intent("net.osmand.aidl.REQUEST_PERMISSIONS").setPackage(app).putExtra("groups", arrayOf("location"))

    fun open() {
        val i = app?.let { c.packageManager.getLaunchIntentForPackage(it) } ?: return
        try { c.startActivity(i) } catch (e: ActivityNotFoundException) { Log.w(PowerService.TAG, "OsmAnd: $e") }
    }
}
