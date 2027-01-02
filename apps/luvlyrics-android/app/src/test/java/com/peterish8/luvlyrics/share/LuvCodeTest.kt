package com.peterish8.luvlyrics.share

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

class LuvCodeTest {
    private val song = LuvPayload.SongCode("B4-hLCKJ")
    private val list = LuvPayload.ListCode("abcd2345")
    private fun levels(p: LuvPayload) = LuvCode.encode(p)!!
    private fun row(text: String) = text.split(',').map(String::toInt).toIntArray()

    @Test fun `draws the same bars as the website`() {
        mapOf(
            song to "0,5,1,5,2,2,0,3,7,3,0,4,7,2,7,0,0,1,6,1,6,3,7,4,0",
            LuvPayload.SongCode("AAAAAAAA") to "0,5,1,7,6,3,5,5,7,0,3,0,7,2,0,3,7,2,4,1,6,3,1,4,0",
            LuvPayload.SongCode("z_9-QmXa") to "0,4,6,2,3,6,0,7,2,7,4,1,7,3,7,5,3,6,3,2,2,0,2,0,0",
            list to "0,6,1,7,6,3,5,4,3,1,3,3,7,5,0,4,3,3,5,0,5,1,7,2,0",
            LuvPayload.ListCode("zzzzzzzz") to "0,6,1,7,5,0,4,2,2,5,7,4,7,7,6,1,7,2,4,1,1,1,6,6,0",
            LuvPayload.ListCode("aaaaaaaa") to "0,6,1,7,6,3,5,5,7,0,3,0,7,2,0,3,7,2,5,3,1,2,6,5,0",
        ).forEach { (p, expected) -> assertArrayEquals(row(expected), levels(p)); assertEquals(p, LuvCode.decodeLevels(row(expected))) }
    }

    @Test fun `only an 8 character id or share code is drawn`() {
        assertNull(LuvCode.encode(LuvPayload.SongCode("short")))
        assertNull(LuvCode.encode(LuvPayload.SongCode("has space")))
        assertNull(LuvCode.encode(LuvPayload.ListCode("abcd234")))
        assertNull(LuvCode.encode(LuvPayload.ListCode("abcd2340")))
        assertEquals(song, LuvCode.of("saavn:B4-hLCKJ"))
        assertEquals(list, LuvCode.of("list:ABCD2345"))
        assertNull(LuvCode.of("gaana:12345678"))
    }

    @Test fun `a YouTube song has a longer code that reads back`() {
        for (id in listOf("dQw4w9WgXcQ", "9bZkp7q19f0", "___________".dropLast(1) + "8", "AAAAAAAAAAA")) {
            val p = LuvPayload.YouTubeCode(id); val bars = levels(p)
            assertEquals(LuvCode.LONG_COUNT, bars.size)
            assertEquals(p, LuvCode.decodeLevels(bars))
            assertEquals(p, LuvCode.of("yt:$id"))
        }
        assertNull(LuvCode.encode(LuvPayload.YouTubeCode("tooshort")))
        // No real id ends in a character that carries more than four bits.
        assertNull(LuvCode.encode(LuvPayload.YouTubeCode("dQw4w9WgXcB")))
    }

    @Test fun `one bar read a step off is repaired and noise is refused`() {
        val levels = levels(song)
        for (bar in intArrayOf(3, 11, 20)) {
            val off = levels.copyOf(); off[bar] = if (off[bar] == 7) 6 else off[bar] + 1
            assertEquals(song, LuvCode.decodeLevels(off))
        }
        assertNull(LuvCode.decodeLevels(IntArray(25) { if (it % 12 == 0) levels[it] else 7 - levels[it] }))
        assertNull(LuvCode.decodeLevels(levels.copyOfRange(1, 25)))
    }

    @Test fun `heights in any unit become levels through the reference bars`() {
        val levels = levels(list)
        assertArrayEquals(levels, LuvCode.levelsFromHeights(DoubleArray(25) { 12 + levels[it] * 9.5 + if (levels[it] % 2 == 1) 1.2 else -1.1 }))
        assertNull(LuvCode.levelsFromHeights(DoubleArray(25) { 10.0 }))
    }

    @Test fun `CRC matches its check value`() {
        val bits = "123456789".flatMap { c -> (7 downTo 0).map { (c.code shr it) and 1 } }.toIntArray()
        assertEquals(0x29b1, LuvCode.crc16(bits))
    }

    @Test fun `reads a code from a photo`() {
        val scenes = mapOf(
            "sharp" to Scene(1.6),
            "small" to Scene(1.1, blur = true),
            "blurred and noisy" to Scene(2.0, blur = true, noise = 25),
            "tilted" to Scene(2.0, tilt = Math.toRadians(2.0), blur = true, noise = 10),
            "upside down" to Scene(1.8, upsideDown = true, blur = true),
            "portrait" to Scene(1.5, portrait = true, blur = true),
            "dark bars on a light card" to Scene(1.6, bar = 20, card = 230, page = 120, blur = true),
            "busy background" to Scene(1.7, clutter = true, blur = true, noise = 12),
            "a lit card in a dark room" to Scene(1.2, bar = 250, card = 120, page = 12, margin = 220, blur = true, noise = 6),
            "a pale card in a dark room" to Scene(1.2, bar = 255, card = 190, page = 10, margin = 220, blur = true, noise = 6),
            "uneven light" to Scene(1.6, shade = .55, blur = true, noise = 10),
            "uneven light, dark room" to Scene(1.3, bar = 250, card = 110, page = 15, margin = 180, shade = .5, blur = true, noise = 8),
        )
        for ((name, scene) in scenes) assertEquals(name, song, LuvCode.decodeImage(photograph(levels(song), scene)))
        assertEquals(list, LuvCode.decodeImage(photograph(levels(list), Scene(1.6, blur = true, noise = 15))))
        // The 31 bars of a YouTube song stand closer, and are read through the same scenes.
        val video = LuvPayload.YouTubeCode("dQw4w9WgXcQ")
        for ((name, scene) in scenes) assertEquals(name, video, LuvCode.decodeImage(photograph(levels(video), scene)))
    }

    @Test fun `a picture with no code reads as nothing`() {
        val random = Rng(3)
        assertNull(LuvCode.decodeImage(GreyImage(ByteArray(320 * 200) { (random.next() * 255).roundToInt().toByte() }, 320, 200)))
        assertNull(LuvCode.decodeImage(GreyImage(ByteArray(320 * 200) { (if ((it % 320) % 8 < 4) 240 else 30).toByte() }, 320, 200)))
        assertNull(LuvCode.decodeImage(GreyImage(ByteArray(10), 5, 2)))
    }

    @Test fun `every bar stays inside the box with the mark on the left`() {
        val layout = LuvCode.layout(levels(song))
        assertEquals(25, layout.bars.size)
        for (b in layout.bars) assertTrue(b.x > layout.cx + layout.r && b.x + b.width <= LuvCode.WIDTH && b.y >= 0 && b.y + b.height <= LuvCode.HEIGHT)
        assertNotNull(Regex("^M [\\d.]+ [\\d.]+ C").find(layout.heart))
    }

    private class Rng(private var seed: Long) { fun next(): Double { seed = (seed * 1664525 + 1013904223) % 4294967296; return seed / 4294967296.0 } }

    private class Scene(
        val scale: Double, val tilt: Double = 0.0, val noise: Int = 0, val blur: Boolean = false, val bar: Int = 245, val card: Int = 70, val page: Int = 150,
        val margin: Int = 60, val clutter: Boolean = false, val upsideDown: Boolean = false, val portrait: Boolean = false, val shade: Double = 0.0,
    )

    /** Draws the code as a phone camera sees it: a card on a page, optionally tilted, blurred and noisy. */
    private fun photograph(levels: IntArray, s: Scene): GreyImage {
        val layout = LuvCode.layout(levels)
        val cw = LuvCode.WIDTH * s.scale; val ch = LuvCode.HEIGHT * s.scale
        val width = (cw + s.margin * 2).roundToInt(); val height = (ch + s.margin * 2).roundToInt()
        val c = cos(-s.tilt); val n = sin(-s.tilt); val random = Rng(7)
        fun inBar(u: Double, v: Double) = layout.bars.any { b ->
            if (u < b.x || u > b.x + b.width) return@any false
            val r = b.width / 2; val top = b.y + r; val bottom = b.y + b.height - r
            if (v in top..bottom) return@any true
            val end = if (v < top) top else bottom
            (u - b.x - r) * (u - b.x - r) + (v - end) * (v - end) <= r * r
        }
        val data = IntArray(width * height)
        for (y in 0 until height) for (x in 0 until width) {
            val dx = x - width / 2.0; val dy = y - height / 2.0
            var u = (dx * c - dy * n + cw / 2) / s.scale; var v = (dx * n + dy * c + ch / 2) / s.scale
            if (s.upsideDown) { u = LuvCode.WIDTH - u; v = LuvCode.HEIGHT - v }
            var grey = s.page
            if (s.clutter && (x / 9 + y / 13) % 5 == 0) grey = 200
            if (u >= 0 && u <= LuvCode.WIDTH && v >= 0 && v <= LuvCode.HEIGHT)
                grey = if (inBar(u, v) || (u - layout.cx) * (u - layout.cx) + (v - layout.cy) * (v - layout.cy) <= layout.r * layout.r) s.bar else s.card
            if (s.shade != 0.0) grey = (grey * (1 - s.shade * (x.toDouble() / width))).roundToInt()
            data[y * width + x] = grey
        }
        val out = if (!s.blur) data else IntArray(data.size) { at ->
            val x = at % width; val y = at / width; var sum = 0; var count = 0
            for (j in -1..1) for (i in -1..1) if (x + i in 0 until width && y + j in 0 until height) { sum += data[(y + j) * width + x + i]; count++ }
            (sum.toDouble() / count).roundToInt()
        }
        if (s.noise != 0) for (i in out.indices) out[i] = (out[i] + ((random.next() * 2 - 1) * s.noise).roundToInt()).coerceIn(0, 255)
        if (!s.portrait) return GreyImage(ByteArray(out.size) { out[it].toByte() }, width, height)
        // Turned a quarter: the code runs down the frame.
        val turned = ByteArray(out.size)
        for (y in 0 until height) for (x in 0 until width) turned[x * height + (height - 1 - y)] = out[y * width + x].toByte()
        return GreyImage(turned, height, width)
    }
}
