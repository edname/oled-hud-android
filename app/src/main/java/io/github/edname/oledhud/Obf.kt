package io.github.edname.oledhud

import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.sinh
import kotlin.math.tan

/** OsmAnd coordinates: Mercator plane, the world is 2^31 wide. */
object Geo {
    private const val WORLD = 2147483648.0
    private const val EQUATOR_M = 40075016.686

    fun x(lon: Double) = ((lon + 180) / 360 * WORLD).toInt()
    fun y(lat: Double): Int {
        val r = Math.toRadians(lat)
        return ((1 - ln(tan(r) + 1 / cos(r)) / PI) / 2 * WORLD).toInt()
    }
    fun lon(x: Int) = x / WORLD * 360 - 180
    fun lat(y: Int) = Math.toDegrees(atan(sinh(PI * (1 - 2 * y / WORLD))))
    /** Metres per unit at this latitude. */
    fun metres(y: Int) = EQUATOR_M * cos(Math.toRadians(lat(y))) / WORLD
}

/** A piece of one OSM road. Limits in km/h, 0 is unknown. */
class Road(
    val id: Long, val x: IntArray, val y: IntArray, val highway: String,
    /** 1: forward only, -1: backward only, 0: both ways. */
    val oneway: Int,
    val forward: Int, val backward: Int, val conditional: List<String>,
    /** From the map of Lithuania: its road rules and guesses apply only there. */
    val lithuania: Boolean = false,
)

/**
 * Reader for the road part of OsmAnd map files (.obf). Format: OBF.proto (OsmAndRoutingIndex).
 * OsmAnd downloads and updates the file, here it is only read. Only the list of blocks and the last used
 * blocks are kept in memory. Use from one thread.
 */
class Obf(val file: File) : Closeable {
    private class Rules {
        val tags = ArrayList<String>()
        val values = ArrayList<String>()
        fun put(id: Int, tag: String, value: String) {
            if (id !in 0..1_000_000) throw IOException("corrupt tags")
            while (tags.size <= id) { tags.add(""); values.add("") }
            tags[id] = tag
            values[id] = value
        }
    }

    private class Block(val rules: Rules, val left: Int, val right: Int, val top: Int, val bottom: Int, val at: Long)

    private val raf = RandomAccessFile(file, "r")
    private val size = raf.length()
    private val blocks = ArrayList<Block>()
    private val lithuania = file.name.startsWith("Lithuania", true)
    // Bounds of the whole file: a phone on a long trip can hold dozens of maps
    private var west = Int.MAX_VALUE
    private var east = Int.MIN_VALUE
    private var north = Int.MAX_VALUE
    private var south = Int.MIN_VALUE
    private val cache = object : LinkedHashMap<Block, List<Road>>(64, 0.75f, true) {
        override fun removeEldestEntry(e: MutableMap.MutableEntry<Block, List<Road>>?) = size > 48
    }
    var created = 0L
        private set
    val blockCount get() = blocks.size

    init {
        try { readFile() } catch (e: Throwable) { raf.close(); throw e }
    }

    override fun close() = raf.close()

    /** All roads whose blocks touch the box (some may be further away). */
    fun roads(left: Int, right: Int, top: Int, bottom: Int): List<Road> {
        if (west > right || east < left || north > bottom || south < top) return emptyList()
        val out = ArrayList<Road>()
        for (b in blocks) {
            if (b.left > right || b.right < left || b.top > bottom || b.bottom < top) continue
            out += cache.getOrPut(b) { readBlock(b) }
        }
        return out
    }

    /** All roads of the file, block by block; for checks only. */
    fun forEach(f: (Road) -> Unit) = blocks.forEach { b -> readBlock(b).forEach(f) }

    fun ruleTags(): Set<String> = blocks.map { it.rules }.distinct().flatMap { r -> r.tags.zip(r.values).map { "${it.first}=${it.second}" } }.toSet()

    // --- File header and tree of blocks

    private fun bytes(at: Long, n: Int): ByteArray {
        if (n < 0 || at < 0 || at + n > size) throw IOException("corrupt file: $at + $n")
        return ByteArray(n).also { raf.seek(at); raf.readFully(it) }
    }

    private fun window(at: Long) = Cursor(bytes(at, minOf(64L, size - at).toInt()))

    private fun readFile() {
        var at = 0L
        while (at < size) {
            val c = window(at)
            val tag = c.varint()
            val start: Long
            val len: Long
            when (tag and 7) {
                0 -> { val v = c.varlong(); if (tag ushr 3 == 18) created = v; start = at + c.p; len = 0 }
                1 -> { start = at + c.p; len = 8 }
                2 -> { val n = c.varint(); start = at + c.p; len = n.toLong() }
                5 -> { start = at + c.p; len = 4 }
                6 -> { val n = c.fixedLength(); start = at + c.p; len = n.toLong() }
                else -> throw IOException("unknown field $tag at $at")
            }
            if (len < 0 || start + len > size) throw IOException("corrupt file at $at")
            if (tag ushr 3 == 9) readRouting(start, start + len)
            at = start + len
        }
    }

    private fun readRouting(from: Long, to: Long) {
        val rules = Rules()
        var nextRule = 1
        var at = from
        while (at < to) {
            val c = window(at)
            val tag = c.varint()
            val fixed = tag and 7 == 6
            if (!fixed && tag and 7 != 2) throw IOException("unknown road field $tag")
            val len = if (fixed) c.fixedLength() else c.varint()
            val start = at + c.p
            when (tag ushr 3) {
                2 -> {
                    val r = Cursor(bytes(start, len))
                    var id = nextRule++
                    var t = ""
                    var v = ""
                    while (r.more()) {
                        val f = r.varint()
                        when (f ushr 3) {
                            3 -> t = r.string()
                            5 -> v = r.string()
                            7 -> id = r.varint()
                            else -> r.skip(f)
                        }
                    }
                    rules.put(id, t, v)
                }
                3 -> { val b = bytes(start, len); readBox(Cursor(b), start, rules, 0, 0, 0, 0) }
                5 -> return // only the blocks follow, they are read on demand
            }
            at = start + len
        }
    }

    private fun readBox(c: Cursor, base: Long, rules: Rules, l0: Int, r0: Int, t0: Int, b0: Int) {
        val here = base + c.p
        var l = l0
        var r = r0
        var t = t0
        var b = b0
        var data = 0
        while (c.more()) {
            val f = c.varint()
            when (f ushr 3) {
                1 -> l = l0 + c.sint()
                2 -> r = r0 + c.sint()
                3 -> t = t0 + c.sint()
                4 -> b = b0 + c.sint()
                5 -> data = c.fixedLength()
                7 -> {
                    val end = c.fixedLength() + c.p
                    readBox(Cursor(c.a, c.p, end), base, rules, l, r, t, b)
                    c.p = end
                }
                else -> c.skip(f)
            }
        }
        if (data > 0) {
            blocks += Block(rules, l, r, t, b, here + data)
            west = minOf(west, l); east = maxOf(east, r); north = minOf(north, t); south = maxOf(south, b)
        }
    }

    // --- One block of roads

    private fun readBlock(b: Block): List<Road> {
        val w = window(b.at)
        val len = w.varint()
        val c = Cursor(bytes(b.at + w.p, len))
        val ids = ArrayList<Long>()
        val raw = ArrayList<Road>()
        while (c.more()) {
            val f = c.varint()
            when (f ushr 3) {
                5 -> {
                    val t = c.sub()
                    var id = 0L
                    while (t.more()) {
                        val g = t.varint()
                        if (g ushr 3 == 1) { id += t.slong(); ids += id } else t.skip(g)
                    }
                }
                6 -> readRoad(c.sub(), b)?.let { raw += it }
                else -> c.skip(f)
            }
        }
        return raw.map { r -> Road(ids.getOrElse(r.id.toInt()) { -1L }, r.x, r.y, r.highway, r.oneway, r.forward, r.backward, r.conditional, lithuania) }
    }

    private fun readRoad(c: Cursor, b: Block): Road? {
        var id = 0
        var xs = IntArray(0)
        var ys = IntArray(0)
        var highway = ""
        var oneway = 0
        var both = 0
        var fwd = 0
        var back = 0
        var cond: List<String> = emptyList()
        while (c.more()) {
            val f = c.varint()
            when (f ushr 3) {
                1 -> {
                    val p = c.sub()
                    var n = 0
                    xs = IntArray(16)
                    ys = IntArray(16)
                    var x = b.left shr SHIFT
                    var y = b.top shr SHIFT
                    while (p.more()) {
                        x += p.sint()
                        y += p.sint()
                        if (n == xs.size) { xs = xs.copyOf(n * 2); ys = ys.copyOf(n * 2) }
                        xs[n] = x shl SHIFT
                        ys[n++] = y shl SHIFT
                    }
                    xs = xs.copyOf(n)
                    ys = ys.copyOf(n)
                }
                7 -> {
                    val p = c.sub()
                    while (p.more()) {
                        val i = p.varint()
                        val v = b.rules.values.getOrElse(i) { "" }
                        when (b.rules.tags.getOrElse(i) { "" }) {
                            "highway" -> highway = v
                            "oneway" -> oneway = when (v) { "yes", "1", "true" -> 1; "-1", "reverse" -> -1; else -> 0 }
                            "junction", "roundabout" -> if (v == "roundabout" || v == "yes") oneway = 1
                            "maxspeed" -> both = kmh(v)
                            "maxspeed:forward" -> fwd = kmh(v)
                            "maxspeed:backward" -> back = kmh(v)
                            "maxspeed:conditional" -> cond = cond + v
                        }
                    }
                }
                12 -> id = c.varint()
                else -> c.skip(f)
            }
        }
        if (highway.isEmpty() || xs.size < 2) return null
        return Road(id.toLong(), xs, ys, highway, oneway, if (fwd > 0) fwd else both, if (back > 0) back else both, cond)
    }

    private fun kmh(v: String): Int {
        val n = v.takeWhile { it.isDigit() }.toIntOrNull() ?: return 0
        return if (v.contains("mph")) (n * 1.609).toInt() else n
    }

    private class Cursor(val a: ByteArray, var p: Int = 0, private val end: Int = a.size) {
        init { if (p < 0 || end < p || end > a.size) throw IOException("corrupt file") }

        fun more() = p < end
        private fun byte(): Int {
            if (p >= end) throw IOException("corrupt file")
            return a[p++].toInt() and 0xff
        }
        fun varlong(): Long {
            var v = 0L
            var s = 0
            while (s < 64) {
                val b = byte()
                v = v or ((b and 0x7f).toLong() shl s)
                if (b < 0x80) return v
                s += 7
            }
            throw IOException("corrupt number")
        }
        fun varint() = varlong().toInt()
        fun slong(): Long { val v = varlong(); return (v ushr 1) xor -(v and 1) }
        fun sint() = slong().toInt()
        /** OsmAnd fixed 4-byte length (files over 2 GB are not supported). */
        fun fixedLength(): Int {
            val v = (byte() shl 24) or (byte() shl 16) or (byte() shl 8) or byte()
            if (v < 0) throw IOException("file too large")
            return v
        }
        fun sub(): Cursor {
            val n = varint()
            if (n < 0 || n > end - p) throw IOException("corrupt file")
            return Cursor(a, p, p + n).also { p += n }
        }
        fun string() = sub().let { String(a, it.p, it.end - it.p, Charsets.UTF_8) }
        fun skip(tag: Int) {
            when (tag and 7) {
                0 -> varlong()
                1 -> p += 8
                2 -> sub()
                5 -> p += 4
                6 -> { val n = fixedLength(); p += n }
                else -> throw IOException("unknown field $tag")
            }
            if (p > end || p < 0) throw IOException("corrupt file")
        }
    }

    private companion object { const val SHIFT = 4 }
}
