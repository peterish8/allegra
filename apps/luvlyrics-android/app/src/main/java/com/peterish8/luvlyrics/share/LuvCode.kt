package com.peterish8.luvlyrics.share

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** What a code's bars carry. */
sealed interface LuvPayload {
    /** A JioSaavn song by its 8-character id. */
    data class SongCode(val id: String) : LuvPayload
    /** A public playlist by its 8-character share code. */
    data class ListCode(val code: String) : LuvPayload
    /** A YouTube song by its 11-character id. */
    data class YouTubeCode(val id: String) : LuvPayload
}

/** One byte a pixel, row by row (0 black to 255 white). */
class GreyImage(val data: ByteArray, val width: Int, val height: Int)

/**
 * LuvLyrics codes: an exact port of packages/shared/luvCode.ts, so the website, the old app and this one read each other's.
 * 25 bars of 8 heights. Bars 0, 12 and 24 are short, tall, short references. The other 22 carry kind (2 bits), body (48)
 * and CRC-16 (16), whitened so zeros never draw a flat row, each height Gray-coded so a bar misread by one costs one bit.
 * A YouTube id needs 64 bits, so its code is the same drawing with 31 bars (references 0, 15 and 30). Only this app has those.
 */
object LuvCode {
    const val BAR_COUNT = 25
    const val LONG_COUNT = 31
    const val LEVELS = 8
    private const val BODY_BITS = 48
    private const val LONG_BODY_BITS = 64
    private const val ID_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
    private const val SHARE_ALPHABET = "abcdefghjkmnpqrstuvwxyz23456789"

    private fun isReference(bar: Int, count: Int) = bar == 0 || bar == count / 2 || bar == count - 1
    private fun bodyBits(count: Int) = if (count == LONG_COUNT) LONG_BODY_BITS else BODY_BITS

    /** The code a share sheet was given: "saavn:<id>", "yt:<id>" or "list:<code>". */
    fun of(code: String?): LuvPayload? = when {
        code == null -> null
        code.startsWith("saavn:") -> LuvPayload.SongCode(code.removePrefix("saavn:"))
        code.startsWith("list:") -> LuvPayload.ListCode(code.removePrefix("list:").lowercase())
        code.startsWith("yt:") -> LuvPayload.YouTubeCode(code.removePrefix("yt:"))
        else -> null
    }?.takeIf { encode(it) != null }

    private fun push(out: IntArray, from: Int, value: Long, count: Int) { for (i in 0 until count) out[from + i] = ((value shr (count - 1 - i)) and 1L).toInt() }
    private fun read(bits: IntArray, from: Int, count: Int): Long { var v = 0L; for (i in 0 until count) v = v * 2 + bits[from + i]; return v }

    /** CRC-16/CCITT-FALSE over a bit list. */
    fun crc16(bits: IntArray, count: Int = bits.size): Int {
        var crc = 0xffff
        for (i in 0 until count) { val top = (crc shr 15) and 1; crc = (crc shl 1) and 0xffff; if (top xor bits[i] != 0) crc = crc xor 0x1021 }
        return crc
    }

    /** The fixed whitening sequence: a 7-bit LFSR, x^7 + x^6 + 1. */
    private val whiten = IntArray((LONG_COUNT - 3) * 3).also { out ->
        var state = 0x5d
        for (i in out.indices) { val bit = ((state shr 6) xor (state shr 5)) and 1; out[i] = state and 1; state = ((state shl 1) or bit) and 0x7f }
    }

    private fun toGray(n: Int) = n xor (n shr 1)
    private fun fromGray(g: Int): Int { var n = g; var shift = g shr 1; while (shift != 0) { n = n xor shift; shift = shift shr 1 }; return n }

    /** Kind and body as one number each, or null when the payload cannot be drawn. */
    private fun body(p: LuvPayload): Pair<Int, Long>? {
        val (kind, text, alphabet) = when (p) {
            is LuvPayload.SongCode -> Triple(0, p.id, ID_ALPHABET)
            is LuvPayload.ListCode -> Triple(1, p.code.lowercase(), SHARE_ALPHABET)
            is LuvPayload.YouTubeCode -> return youTube(p.id)?.let { 2 to it }
        }
        if (text.length != 8) return null
        var value = 0L
        for (c in text) { val at = alphabet.indexOf(c); if (at < 0) return null; value = value * alphabet.length + at }
        return kind to value
    }

    /** An 11-character YouTube id is 64 bits: ten characters of six, and a last one that only ever has four. */
    private fun youTube(id: String): Long? {
        if (id.length != 11) return null
        val at = IntArray(11) { ID_ALPHABET.indexOf(id[it]) }
        if (at.any { it < 0 } || at[10] % 4 != 0) return null
        var value = 0L
        for (i in 0 until 10) value = (value shl 6) or at[i].toLong()
        return (value shl 4) or (at[10] / 4).toLong()
    }

    /** The bar heights (0..7), 25 of them or 31, or null when the payload cannot be drawn. */
    fun encode(payload: LuvPayload): IntArray? {
        val (kind, value) = body(payload) ?: return null
        val count = if (kind == 2) LONG_COUNT else BAR_COUNT; val body = bodyBits(count)
        val bits = IntArray((count - 3) * 3)
        push(bits, 0, kind.toLong(), 2); push(bits, 2, value, body)
        push(bits, 2 + body, crc16(bits, 2 + body).toLong(), 16)
        var cursor = 0
        return IntArray(count) { bar ->
            if (isReference(bar, count)) { if (bar == count / 2) LEVELS - 1 else 0 }
            else { var g = 0; repeat(3) { g = g * 2 + (bits[cursor] xor whiten[cursor]); cursor++ }; fromGray(g) }
        }
    }

    private fun attempt(levels: IntArray): LuvPayload? {
        val count = levels.size; val body = bodyBits(count)
        val bits = IntArray((count - 3) * 3); var cursor = 0
        for (bar in 0 until count) if (!isReference(bar, count)) { push(bits, cursor, toGray(levels[bar]).toLong(), 3); cursor += 3 }
        for (i in bits.indices) bits[i] = bits[i] xor whiten[i]
        if (crc16(bits, 2 + body) != read(bits, 2 + body, 16).toInt()) return null
        val kind = read(bits, 0, 2).toInt()
        if (count == LONG_COUNT) {
            if (kind != 2) return null
            val value = read(bits, 2, body)
            return LuvPayload.YouTubeCode(String(CharArray(11) { ID_ALPHABET[if (it == 10) (value and 15).toInt() * 4 else ((value ushr (58 - it * 6)) and 63).toInt()] }))
        }
        return when (kind) {
            0 -> LuvPayload.SongCode(String(CharArray(8) { ID_ALPHABET[read(bits, 2 + it * 6, 6).toInt()] }))
            1 -> {
                var value = read(bits, 2, BODY_BITS); val base = SHARE_ALPHABET.length
                val out = CharArray(8)
                for (i in 7 downTo 0) { out[i] = SHARE_ALPHABET[(value % base).toInt()]; value /= base }
                // Anything left over is a number no share code reaches.
                if (value != 0L) null else LuvPayload.ListCode(String(out))
            }
            else -> null
        }
    }

    /** 25 or 31 levels to the payload, repairing one bar read a step too high or low. */
    fun decodeLevels(levels: IntArray): LuvPayload? {
        if (levels.size != BAR_COUNT && levels.size != LONG_COUNT) return null
        attempt(levels)?.let { return it }
        val work = levels.copyOf()
        for (bar in levels.indices) {
            if (isReference(bar, levels.size)) continue
            for (step in intArrayOf(-1, 1)) {
                val original = work[bar]; val next = original + step
                if (next < 0 || next >= LEVELS) continue
                work[bar] = next; val repaired = attempt(work); work[bar] = original
                if (repaired != null) return repaired
            }
        }
        return null
    }

    /** Measured bar heights (any unit) to levels, set by the three reference bars. */
    fun levelsFromHeights(heights: DoubleArray): IntArray? {
        if (heights.size != BAR_COUNT && heights.size != LONG_COUNT) return null
        val low = (heights.first() + heights.last()) / 2; val high = heights[heights.size / 2]
        if (!(high > low * 1.8)) return null
        return IntArray(heights.size) { min(LEVELS - 1, max(0, round((heights[it] - low) / (high - low) * (LEVELS - 1)))) }
    }

    /* ---------- drawing ---------- */

    const val WIDTH = 400.0
    const val HEIGHT = 100.0
    private const val BARS_FROM = 104.0
    private const val BARS_TO = 380.0
    private const val BAR_MAX = 64.0

    /** A rounded bar; its corner radius is half its width. */
    class Bar(val x: Double, val y: Double, val width: Double, val height: Double)
    /** The mark (a disc with a heart cut out, as SVG path data) and the bars, in a 400 x 100 box. */
    class Layout(val cx: Double, val cy: Double, val r: Double, val heart: String, val bars: List<Bar>)

    private fun heart(cx: Double, cy: Double, size: Double): String {
        val s = size / 2; val top = cy - s * .55
        return "M $cx ${cy + s * .85} " +
            "C ${cx - s * .3} ${cy + s * .55} ${cx - s} ${cy + s * .1} ${cx - s} ${top + s * .35} " +
            "C ${cx - s} ${top - s * .15} ${cx - s * .45} ${top - s * .35} $cx ${top + s * .1} " +
            "C ${cx + s * .45} ${top - s * .35} ${cx + s} ${top - s * .15} ${cx + s} ${top + s * .35} " +
            "C ${cx + s} ${cy + s * .1} ${cx + s * .3} ${cy + s * .55} $cx ${cy + s * .85} Z"
    }

    fun layout(levels: IntArray): Layout {
        val cy = HEIGHT / 2; val pitch = (BARS_TO - BARS_FROM) / levels.size; val wide = pitch * .52
        return Layout(52.0, cy, 30.0, heart(52.0, cy + 1, 30.0), levels.mapIndexed { i, level ->
            val height = wide + (BAR_MAX - wide) * level / (LEVELS - 1)
            Bar(BARS_FROM + i * pitch + (pitch - wide) / 2, cy - height / 2, wide, height)
        })
    }

    /* ---------- reading pixels ---------- */

    /** JavaScript's Math.round, so both readers land on the same pixel. */
    private fun round(v: Double): Int = floor(v + .5).toInt()

    /** Otsu's threshold for a greyscale image. */
    private fun otsu(data: ByteArray): Int {
        val hist = IntArray(256); for (b in data) hist[b.toInt() and 255]++
        val total = data.size; var sum = 0.0; for (t in 0..255) sum += t.toDouble() * hist[t]
        var sumB = 0.0; var wB = 0; var best = 0.0; var threshold = 127
        for (t in 0..255) {
            wB += hist[t]; if (wB == 0) continue
            val wF = total - wB; if (wF == 0) break
            sumB += t.toDouble() * hist[t]
            val d = sumB / wB - (sum - sumB) / wF; val between = wB.toDouble() * wF * d * d
            if (between > best) { best = between; threshold = t }
        }
        return threshold
    }

    private fun transpose(img: GreyImage): GreyImage {
        val out = ByteArray(img.width * img.height)
        for (y in 0 until img.height) for (x in 0 until img.width) out[x * img.height + y] = img.data[y * img.width + x]
        return GreyImage(out, img.height, img.width)
    }

    /** Which pixels count as part of a bar. */
    private class Mask(val on: BooleanArray, val width: Int, val height: Int) { operator fun get(x: Int, y: Int) = on[y * width + x] }

    private fun lineY(y0: Int, slope: Double, mid: Double, x: Int) = round(y0 + slope * (x - mid))

    /** A held phone is rarely level: lines up to about ±4° are tried, level first. */
    private val SLOPES = doubleArrayOf(0.0, .018, -.018, .036, -.036, .054, -.054, .072, -.072)

    /** The bar's height through (x0, y0): walk up and down while it stays lit, following a slight tilt. */
    private fun extent(mask: Mask, x0: Int, y0: Int, reach: Int): Int {
        fun walk(dir: Int): Int {
            var x = x0; var y = y0; var steps = 0; var misses = 0
            while (steps < reach) {
                val ny = y + dir
                if (ny < 0 || ny >= mask.height) break
                val hit = when {
                    x >= 0 && x < mask.width && mask[x, ny] -> x
                    x - 1 >= 0 && x - 1 < mask.width && mask[x - 1, ny] -> x - 1
                    x + 1 >= 0 && x + 1 < mask.width && mask[x + 1, ny] -> x + 1
                    else -> -1
                }
                if (hit < 0) { if (++misses > 1) break; y = ny; steps++; continue }
                misses = 0; x = hit; y = ny; steps++
            }
            return steps - misses
        }
        return walk(-1) + walk(1) + 1
    }

    /** Tries every window of evenly spaced runs on one line, the longer code first. [starts] and [ends] are scratch space. */
    private fun readLine(mask: Mask, y0: Int, slope: Double, starts: IntArray, ends: IntArray): LuvPayload? {
        val mid = mask.width / 2.0; var runs = 0; var start = -1
        for (x in 0..mask.width) {
            val y = lineY(y0, slope, mid, x)
            val lit = x < mask.width && y >= 0 && y < mask.height && mask[x, y]
            if (lit && start < 0) start = x
            else if (!lit && start >= 0) { starts[runs] = start; ends[runs] = x; runs++; start = -1 }
        }
        fun centre(i: Int) = (starts[i] + ends[i]) / 2.0
        for (count in intArrayOf(LONG_COUNT, BAR_COUNT)) for (first in 0..runs - count) {
            // Cheap test first: the runs evenly spaced and each narrower than its spacing.
            val pitch = (centre(first + count - 1) - centre(first)) / (count - 1)
            if (pitch < 3) continue
            var even = true; var i = first
            while (i < first + count && even) {
                if (ends[i] - starts[i] > pitch * .9 || (i > first && abs(centre(i) - centre(i - 1) - pitch) > pitch * .35)) even = false
                i++
            }
            if (!even) continue
            val reach = round(pitch * 12)
            fun tall(bar: Int): Int { val x = round(centre(first + bar)); return extent(mask, x, lineY(y0, slope, mid, x), reach) }
            // The middle reference must stand well above both ends before the rest are measured.
            val a = tall(0); val b = tall(count / 2); val c = tall(count - 1)
            if (!(b > a * 1.8 && b > c * 1.8)) continue
            val heights = DoubleArray(count) { (if (it == 0) a else if (it == count / 2) b else if (it == count - 1) c else tall(it)).toDouble() }
            for (turned in 0..1) {
                if (turned == 1) heights.reverse()
                levelsFromHeights(heights)?.let(::decodeLevels)?.let { return it }
            }
        }
        return null
    }

    /** How far past its neighbourhood's average a pixel must be to count, so noise on flat ground does not. */
    private const val LOCAL_MARGIN = 6

    /** "On" against the light right around each pixel: a lit card in a dark room defeats one threshold for the whole frame. */
    private fun localMask(img: GreyImage, window: Int, bright: Boolean): Mask {
        val w = img.width; val on = BooleanArray(w * img.height); val sums = IntArray(w + 1); val half = max(2, window shr 1)
        for (y in 0 until img.height) {
            val row = y * w
            for (x in 0 until w) sums[x + 1] = sums[x] + (img.data[row + x].toInt() and 255)
            for (x in 0 until w) {
                val from = max(0, x - half); val to = min(w, x + half + 1)
                val mean = (sums[to] - sums[from]).toDouble() / (to - from); val grey = img.data[row + x].toInt() and 255
                on[row + x] = if (bright) grey > mean + LOCAL_MARGIN else grey < mean - LOCAL_MARGIN
            }
        }
        return Mask(on, w, img.height)
    }

    private fun globalMask(img: GreyImage, threshold: Int, bright: Boolean) =
        Mask(BooleanArray(img.width * img.height) { ((img.data[it].toInt() and 255) > threshold) == bright }, img.width, img.height)

    /**
     * Finds and reads a code: light bars on dark or dark on light, level or upside down, across or along the frame.
     * [budgetMs] keeps a camera frame with no code in it from holding the reader long.
     */
    fun decodeImage(img: GreyImage, budgetMs: Long? = null): LuvPayload? {
        if (img.width < BAR_COUNT * 3 || img.height < 8) return null
        val from = System.nanoTime()
        fun late() = budgetMs != null && (System.nanoTime() - from) / 1_000_000 > budgetMs
        for (turned in 0..1) {
            val view = if (turned == 0) img else transpose(img)
            val threshold = otsu(view.data)
            val windows = intArrayOf(max(15, (view.width / 20.0).roundToInt()), max(31, (view.width / 9.0).roundToInt()))
            // Each mask is built only when the ones before it found nothing.
            val sources = listOf({ globalMask(view, threshold, true) }, { globalMask(view, threshold, false) }) +
                windows.flatMap { w -> listOf({ localMask(view, w, true) }, { localMask(view, w, false) }) }
            val step = max(1, (view.height / 120.0).roundToInt())
            // From the middle outwards: a framed code usually sits near the centre.
            val mid = view.height / 2
            val starts = IntArray(view.width / 2 + 1); val ends = IntArray(view.width / 2 + 1)
            for (build in sources) {
                val mask = build()
                for (slope in SLOPES) {
                    if (late()) return null
                    var k = 0
                    while (k <= view.height) {
                        for (side in 0..(if (k == 0) 0 else 1)) {
                            val y = if (side == 0) mid - k else mid + k
                            if (y < 0 || y >= view.height) continue
                            readLine(mask, y, slope, starts, ends)?.let { return it }
                        }
                        k += step
                    }
                }
            }
        }
        return null
    }
}
