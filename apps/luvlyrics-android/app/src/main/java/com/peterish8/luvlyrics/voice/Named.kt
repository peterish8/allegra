package com.peterish8.luvlyrics.voice

import java.nio.ByteBuffer

/**
 * Which words of a sentence are the song and which are only talk around it: "I want this song Hukum" is about Hukum. A very small
 * model of 8 kB, made by tools/voice/train.py, that reads each word with its neighbours. It runs here on the phone in well under a
 * millisecond, and what was said goes nowhere for it.
 */
object Named {
    private const val SIZE = 8192
    private class Model(val turn: IntArray, val weight: ByteArray)
    private val model: Model? by lazy { runCatching { Named::class.java.getResourceAsStream("/ears.bin")!!.use { it.readBytes() }.let { b -> require(b.size == 8 + SIZE); val head = ByteBuffer.wrap(b); Model(IntArray(4) { head.short.toInt() }, b.copyOfRange(8, b.size)) } }.getOrNull() }

    /** The words of [said] that name something, or nothing when it is all talk. [said] is in the form of [com.peterish8.luvlyrics.core.Words.key]. */
    fun of(said: String): String { val w = said.split(' ').filter { it.isNotEmpty() }; val m = model ?: return said; if (w.isEmpty()) return ""
        return tag(m, w).let { on -> w.filterIndexed { i, _ -> on[i] } }.joinToString(" ") }

    /** The likeliest row of talk and song, looked at as a whole and not word by word. */
    private fun tag(m: Model, w: List<String>): BooleanArray { val n = w.size; val from = Array(n) { IntArray(2) }; var a = 0; var b = score(m, w, 0)
        for (i in 1 until n) { val s = score(m, w, i); val t = m.turn; val aa = a + t[0]; val ba = b + t[2]; val ab = a + t[1]; val bb = b + t[3]; from[i][0] = if (ba > aa) 1 else 0; from[i][1] = if (bb > ab) 1 else 0; a = maxOf(aa, ba); b = maxOf(ab, bb) + s }
        val on = BooleanArray(n); var k = if (b > a) 1 else 0; for (i in n - 1 downTo 0) { on[i] = k == 1; k = from[i][k] }; return on }
    private fun score(m: Model, w: List<String>, i: Int): Int { val t = w[i]; var sum = 0
        fun at(k: Int) = if (k < 0) "<" else if (k >= w.size) ">" else w[k]
        fun add(f: String) { sum += m.weight[bucket(f)] }
        // The same features in the same words as tools/voice/train.py.
        add("b"); add("w$t"); add("p" + at(i - 1)); add("n" + at(i + 1)); add("q" + at(i - 2)); add("m" + at(i + 2)); add("pw" + at(i - 1) + "|" + t); add("wn" + t + "|" + at(i + 1)); add("pn" + at(i - 1) + "|" + at(i + 1)); add("pp" + at(i - 2) + "|" + at(i - 1)); add("nn" + at(i + 1) + "|" + at(i + 2))
        add("i${minOf(i, 4)}"); add("e${minOf(w.size - 1 - i, 4)}"); add("l${minOf(w.size, 6)}"); add("s" + t.takeLast(3)); add("a" + t.take(3)); return sum }
    private fun bucket(f: String): Int { var h = 0x811C9DC5.toInt(); for (b in f.encodeToByteArray()) h = (h xor (b.toInt() and 255)) * 16777619; return (h xor (h ushr 15)) and (SIZE - 1) }
}
