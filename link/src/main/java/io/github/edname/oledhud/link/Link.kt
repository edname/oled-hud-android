package io.github.edname.oledhud.link

import android.os.SystemClock
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetSocketAddress
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import org.json.JSONObject

/**
 * The connection to OLED HUD. Every 2 s the HUD says "azhud" to the gateway of its Wi-Fi (this phone when it shares its
 * hotspot) and gets the answer the same way. No address to type in, and nothing is sent unless somebody asks.
 */
object Link {
    const val PORT = 47801
    private const val HELLO = "azhud"
    /** For development: also send the raw Waze notification, see docs/how-it-works.md. */
    private const val HELLO_RAW = "azhud raw"
    private const val CLIENT_MS = 10_000L

    private val clients = ConcurrentHashMap<InetSocketAddress, Long>()
    private val rawClients = ConcurrentHashMap.newKeySet<InetSocketAddress>()
    private val out = Executors.newSingleThreadExecutor()
    @Volatile private var socket: DatagramSocket? = null
    @Volatile var error: String? = null
        private set
    @Volatile private var lastRaw: String? = null

    fun huds(): List<String> {
        val t = SystemClock.elapsedRealtime()
        clients.entries.removeAll { t - it.value > CLIENT_MS }
        rawClients.retainAll(clients.keys)
        return clients.keys.mapNotNull { it.address?.hostAddress }
    }

    @Synchronized fun start() {
        if (socket?.isClosed == false) return
        val s = try {
            DatagramSocket(null).apply { reuseAddress = true; bind(InetSocketAddress(PORT)) }
        } catch (e: Exception) { error = "$e"; return }
        socket = s
        error = null
        Thread({
            val p = DatagramPacket(ByteArray(64), 64)
            while (!s.isClosed) try {
                p.length = 64
                s.receive(p)
                // Local addresses only: nobody on the mobile internet gets an answer.
                val hello = String(p.data, 0, p.length)
                if (!p.address.isSiteLocalAddress || hello != HELLO && hello != HELLO_RAW) continue
                val a = InetSocketAddress(p.address, p.port)
                clients[a] = SystemClock.elapsedRealtime()
                if (hello == HELLO_RAW && rawClients.add(a)) lastRaw?.let { send(it, listOf(a)) }
            } catch (e: Exception) { if (!s.isClosed) { error = "$e"; s.close() } }
        }, "link").apply { isDaemon = true }.start()
    }

    fun send(m: JSONObject) {
        huds()
        send(m.put("v", 1).toString(), clients.keys)
    }

    fun sendRaw(m: JSONObject) {
        val text = m.put("v", 1).toString()
        lastRaw = text
        huds()
        send(text, rawClients)
    }

    private fun send(text: String, to: Collection<InetSocketAddress>) {
        val s = socket ?: return
        val b = text.toByteArray()
        for (a in to) out.execute {
            try { s.send(DatagramPacket(b, b.size, a)); error = null } catch (e: Exception) { error = "$e" }
        }
    }
}
