package io.github.edname.oledhud

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Speed limit from the map that OsmAnd keeps and updates on the phone. The file is only read, no connection needed.
 * Reading runs on its own thread, results are handed back to the main one.
 */
class OsmMaps(private val c: Context) {
    private companion object {
        const val RESCAN_MS = 60_000L
        /** An older result is no longer shown. */
        const val STALE_MS = 4_000L
        val PACKAGES = arrayOf("net.osmand", "net.osmand.plus")
        val NOT_ROADS = arrayOf("world_", ".wiki.", ".srtm", ".travel.", ".live.", ".nautical", ".depth")
    }

    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val busy = AtomicBoolean()

    // Worker thread only
    private var maps = emptyList<Obf>()
    private var signature: String? = null
    private var scanned = 0L
    private val matcher = RoadMatcher()

    // Main thread only
    var ready = false
        private set
    var status = c.getString(R.string.map_not_checked)
        private set
    private var limit: Limit? = null
    private var limitAt = 0L

    fun allowed() = c.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
    fun limit(now: Long) = if (now - limitAt > STALE_MS) null else limit

    /** [l] null: only check the files. */
    fun update(l: Location?, done: () -> Unit) {
        if (!allowed()) {
            ready = false
            limit = null
            status = c.getString(R.string.map_no_permission)
            return
        }
        if (worker.isShutdown) return // the last GPS message can arrive after the screen was closed
        if (!busy.compareAndSet(false, true)) return
        worker.execute {
            var found: Limit? = null
            var text: String? = null
            try {
                text = rescan()
                if (l != null) found = find(l)
            } catch (e: Exception) {
                // OsmAnd may have just replaced the file: open it again.
                Log.w(PowerService.TAG, "map: $e")
                closeAll()
                text = c.getString(R.string.map_unreadable)
            }
            val any = maps.isNotEmpty()
            val at = l?.let { it.elapsedRealtimeNanos / 1_000_000 }
            main.post {
                busy.set(false)
                ready = any
                text?.let { status = it }
                if (at != null) { limit = found; limitAt = at }
                done()
            }
        }
    }

    fun close() {
        worker.execute { closeAll() }
        worker.shutdown()
    }

    private fun closeAll() {
        maps.forEach { it.close() }
        maps = emptyList()
        signature = null
        matcher.reset()
    }

    private fun files(): List<File> {
        @Suppress("DEPRECATION")
        val sd = Environment.getExternalStorageDirectory()
        val dirs = PACKAGES.map { File(sd, "Android/data/$it/files") } + File(sd, "osmand")
        return dirs.flatMap { listOf(it, File(it, "roads")) }
            .flatMap { it.listFiles()?.toList() ?: emptyList() }
            .filter { f -> val n = f.name.lowercase(); n.endsWith(".obf") && NOT_ROADS.none { it in n } }
            // Full and roads-only map of the same region: the newer one is enough.
            .groupBy { it.name.lowercase().substringBefore('.') }.values.map { g -> g.maxByOrNull { it.lastModified() }!! }
            .sortedBy { it.path }
    }

    private fun rescan(): String? {
        val t = SystemClock.elapsedRealtime()
        if (signature != null && t - scanned < RESCAN_MS) return null
        scanned = t
        val files = files()
        val s = files.joinToString { "${it.path} ${it.length()} ${it.lastModified()}" }
        if (s == signature) return null
        closeAll()
        val open = ArrayList<Obf>()
        val bad = ArrayList<String>()
        for (f in files) {
            try {
                val o = Obf(f)
                if (o.blockCount == 0) o.close() else open += o
            } catch (e: Exception) {
                Log.w(PowerService.TAG, "${f.name}: $e")
                bad += f.name
            }
        }
        maps = open
        signature = s
        Log.i(PowerService.TAG, "maps ${open.map { it.file.name }}, bad $bad, ${SystemClock.elapsedRealtime() - t} ms")
        if (open.isEmpty()) return if (bad.isEmpty()) c.getString(R.string.map_missing) else c.getString(R.string.map_unreadable)
        val day = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT)
        val names = open.take(6).joinToString { "${it.file.name.substringBefore('.').replace('_', ' ')} ${day.format(Date(it.created))}" }
        return c.getString(R.string.map_list, open.size, names + if (open.size > 6) "…" else "")
    }

    private fun find(l: Location): Limit? {
        val x = Geo.x(l.longitude)
        val y = Geo.y(l.latitude)
        val accuracy = if (l.hasAccuracy()) l.accuracy else 20f
        // No GPS bearing while standing: the last road stays.
        if (l.hasBearing() && l.speed >= RoadMatcher.MIN_SPEED) {
            val q = matcher.reach(y, accuracy)
            matcher.update(maps.flatMap { it.roads(x - q, x + q, y - q, y + q) }, x, y, l.bearing, accuracy)
        }
        val m = matcher.current ?: return null
        val now = Calendar.getInstance()
        val t = Moment(now.get(Calendar.MONTH) + 1, (now.get(Calendar.DAY_OF_WEEK) + 5) % 7 + 1,
            now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE))
        return Limits.of(m.road, m.forward, t, m.road.lithuania)
    }
}
