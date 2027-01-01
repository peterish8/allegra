package com.peterish8.luvlyrics.ui

import com.peterish8.luvlyrics.core.Song
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sin

/**
 * Where every card of a [Hand] lies, for any place between two cards. Offsets are counted in cards from the front one: 0 lies in
 * front, 1 is the next one on the right. From three cards on the hand goes round: after the last comes the first.
 */
internal object Deal {
    /** [song] is null for the playlist's own cover, which stands for the whole list. */
    class Card(val art: String, val song: Song?)
    class Pose(val x: Float, val y: Float, val turn: Float, val size: Float, val dark: Float, val seen: Float)

    const val TURN = 9.5f; const val SIDE = .285f; const val DROP = .032f
    /** How far to the side a card swings on its way to the front, so that it goes round the one it changes places with. */
    const val SWING = .36f

    /** The list's own cover and then every song that has a picture. A list with one picture throughout (an album) is one card. */
    fun cards(art: String, songs: List<Song>): List<Card> {
        val own = Card(art, songs.firstOrNull()?.takeIf { it.art(500) == art }); val rest = (if (own.song != null) songs.drop(1) else songs).filter { it.art(500).isNotEmpty() }
        return if (rest.all { it.art(500) == art }) listOf(own) else listOf(own) + rest.map { Card(it.art(500), it) }
    }

    fun round(n: Int) = n >= 3
    /** How far card [i] is from the front, by the shorter way round. */
    fun off(i: Int, at: Float, n: Int): Float { val d = i - at; return if (!round(n)) d else d - n * floor(d / n + .5f) }
    /** The card in front when the hand stands at [at]. */
    fun front(at: Float, n: Int): Int = if (n == 0) 0 else Math.floorMod(at.roundToInt(), n)
    /** Where the hand may stand. */
    fun hold(at: Float, n: Int): Float = if (round(n)) at else at.coerceIn(0f, (n - 1).coerceAtLeast(0).toFloat())
    /** Where a hand let go at [at] with [speed] (cards a second) comes to rest. */
    fun rest(at: Float, speed: Float, n: Int): Float = hold((at + (speed * .17f).coerceIn(-7f, 7f)).roundToInt().toFloat(), n)

    /** In parts of the card's side, and degrees. */
    fun pose(off: Float, n: Int): Pose { val far = abs(off); val swing = if (far < 1f) SWING * sin(PI.toFloat() * far) * sign(off) else 0f
        // A card that has to go to the other side has faded before it goes.
        val reach = if (round(n)) minOf(3.5f, n / 2f) else 3.5f
        return Pose(off * SIDE + swing, far * far * DROP, off * TURN, (1 - .075f * far).coerceAtLeast(.5f), (.16f * far).coerceAtMost(.7f), ((reach - far) / .5f).coerceIn(0f, 1f)) }
}
