package io.github.edname.oledhud

import android.content.Context
import android.net.wifi.WifiManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.SocketTimeoutException
import org.json.JSONObject

/** The turn from the main phone (Waze). [route] null: navigating, but no turn yet. [test]: sent by the test button. */
data class CarNews(val on: Boolean, val route: Route?, val test: Boolean, val card: Card? = null) {
    /**
     * The turn as pictures cut out of the car screen: base64 images, white on black.
     * [still]: for how many seconds the map has not moved. While driving that means the picture is frozen.
     */
    data class Card(val arrow: String?, val dist: String?, val street: String?, val still: Int, val alertIcon: String? = null, val alertText: String? = null) {
        val alert get() = alertIcon != null && alertText != null
        fun frozen(speedKmh: Int?) = still >= 6 && (speedKmh ?: 0) >= 20
    }

    companion object {
        const val PORT = 47800
        const val MAX_BYTES = 20_000
        private const val MAX_M = 1_000_000

        /**
         * One UDP message: {"v":1,"src":"waze","on":true,"turn":"RNDB","exit":3,"angle":-90,"m":420,"left":9000,"road":"Main St"}
         * "turn" uses the codes of OsmAnd ([Turn.code]). Null: not a message for us, it is skipped.
         */
        fun parse(s: String): CarNews? {
            val j = try { JSONObject(s) } catch (_: Exception) { return null }
            if (j.optInt("v") != 1 || !j.has("on")) return null
            val test = j.optString("src") != "waze"
            if (!j.optBoolean("on", false)) return CarNews(false, null, test)
            fun picture(k: String) = j.optString(k).ifEmpty { null }
            val card = Card(picture("arrow"), picture("dist"), picture("street"), j.optInt("still").coerceAtLeast(0), picture("alertIcon"), picture("alertText"))
            if (card.arrow != null && card.dist != null || card.alert) return CarNews(true, null, test, card)
            val turn = Turn.entries.firstOrNull { it.code == j.optString("turn") }
            val m = j.optInt("m", -1)
            if (turn == null || m !in 0..MAX_M) return CarNews(true, null, test)
            val angle = if (turn.round) j.optDouble("angle", 0.0).toFloat().takeIf { it in -360f..360f } ?: 0f else turn.angle
            val step = Step(turn, j.optInt("exit").coerceIn(0, 20), angle, m, j.optString("road").trim().take(80), emptyList())
            return CarNews(true, Route(step, null, j.optInt("left").coerceIn(0, 100 * MAX_M)), test)
        }
    }
}

/**
 * Turns from OLED HUD Link on the main phone (the "link" module). Every 2 s this phone says hello to the gateway of its
 * Wi-Fi, which is the main phone when it shares its hotspot, and the answer comes back the same way.
 * No address to type in, and nothing goes beyond the local network.
 */
class CarLink(private val c: Context) {
    private companion object {
        /** Sent every second; a few lost messages do not hide the turn yet. */
        const val STALE_MS = 5_000L
        const val HELLO_PORT = 47801
        const val HELLO_MS = 2_000
        val HELLO = "azhud".toByteArray()
    }

    private val main = Handler(Looper.getMainLooper())
    private var socket: DatagramSocket? = null
    private var news: CarNews? = null
    private var newsAt = 0L
    private var triedAt = -60_000L

    /** Null: nothing comes in, or the main phone is not navigating. */
    fun news(now: Long) = news?.takeIf { it.on && now - newsAt <= STALE_MS }

    fun start(onChange: () -> Unit) {
        val t = SystemClock.elapsedRealtime()
        if (socket != null || t - triedAt < 10_000) return
        triedAt = t
        val s = try {
            DatagramSocket(null).apply { reuseAddress = true; bind(InetSocketAddress(CarNews.PORT)); soTimeout = HELLO_MS }
        } catch (e: Exception) {
            Log.w(PowerService.TAG, "link: $e")
            return
        }
        socket = s
        Thread({ listen(s, onChange) }, "link").start()
    }

    private fun listen(s: DatagramSocket, onChange: () -> Unit) {
        val p = DatagramPacket(ByteArray(CarNews.MAX_BYTES), CarNews.MAX_BYTES)
        var helloAt = -60_000L
        while (!s.isClosed) {
            val t = SystemClock.elapsedRealtime()
            if (t - helloAt >= HELLO_MS) { helloAt = t; hello(s) }
            val text = try {
                p.length = CarNews.MAX_BYTES
                s.receive(p)
                String(p.data, 0, p.length, Charsets.UTF_8)
            } catch (_: SocketTimeoutException) {
                continue
            } catch (e: Exception) {
                if (!s.isClosed) { Log.w(PowerService.TAG, "link: $e"); s.close() }
                break
            }
            val n = CarNews.parse(text) ?: continue
            main.post {
                if (socket !== s) return@post
                val fresh = n != news
                news = n
                newsAt = SystemClock.elapsedRealtime()
                if (fresh) onChange()
            }
        }
        main.post { if (socket === s) stop() }
    }

    private fun hello(s: DatagramSocket) {
        try {
            @Suppress("DEPRECATION")
            val g = c.applicationContext.getSystemService(WifiManager::class.java).dhcpInfo?.gateway ?: 0
            if (g == 0) return
            val to = InetAddress.getByAddress(ByteArray(4) { (g shr 8 * it).toByte() })
            s.send(DatagramPacket(HELLO, HELLO.size, to, HELLO_PORT))
        } catch (_: Exception) {} // no network; tried again in 2 s
    }

    fun stop() {
        socket?.close()
        socket = null
        news = null
    }
}
