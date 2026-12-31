package com.peterish8.luvlyrics.play

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.peterish8.luvlyrics.core.Radio
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.core.verdict
import com.peterish8.luvlyrics.data.Api
import com.peterish8.luvlyrics.data.ApiProblem
import com.peterish8.luvlyrics.data.Settings
import com.peterish8.luvlyrics.taste.TasteStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Keeps the music going when the listener's own queue is about to end. It only ever fills the places marked as its own, and it
 * learns from what is finished and what is skipped while it plays.
 */
class Autoplay(private val scope: CoroutineScope, private val api: Api, private val player: Player, private val taste: TasteStore, private val settings: Settings) {
    /** The listener's switch. */
    var on = true
    /** Why each pick is there, by ref. */
    var why by mutableStateOf<Map<String, String>>(emptyMap()); private set
    private var radio: Radio? = null
    private val asked = HashSet<String>()
    /** Songs the listener took out. They do not come back in this radio. */
    private val dropped = HashSet<String>()

    /** Starts over from [s]: "Go to radio". */
    fun from(s: Song) { begin(s); player.play(s, "${s.name} radio") }
    private fun begin(s: Song) { radio = Radio(s); asked.clear(); dropped.clear(); why = emptyMap() }

    fun fill() {
        // Another device or a room keeps its own queue.
        if (!on || player.outside != null || player.ownRepeat != Repeat.Off || player.ownRest.count { !it.auto } > 1) return
        val seed = player.ownQueue.lastOrNull { !it.auto }?.song ?: return
        // Another list was started: a new radio, from its last song.
        val r = radio?.takeIf { it.seed.ref == seed.ref } ?: run { if (seed.onPhone) return; begin(seed); radio!! }
        val near = r.refillSeed; if (!asked.add(near.ref)) return rank(r)
        scope.launch { try { val p = api.radio(near, settings.languages); if (radio === r) { r.taste(taste.blend(p.artists, p.languages)); p.bySource.forEach { (k, v) -> r.add(v, k, near) }; rank(r) } } catch (_: ApiProblem) { asked -= near.ref } }
    }
    fun heard(l: Listen) { val r = radio ?: return; r.record(l.song, verdict(l.heardSec, l.exit, l.positionSec, l.song.duration.toDouble())); if (r.needsMore) fill() else rank(r) }
    /** The familiarity setting moved: what is lined up is chosen again. */
    fun again() { radio?.let(::rank) }
    fun drop(s: Song) { dropped += s.ref }
    fun forget() { radio = null; asked.clear(); dropped.clear(); why = emptyMap() }

    private fun rank(r: Radio) {
        if (player.outside != null) return; val now = player.ownSong ?: return; val own = player.ownRest.filter { !it.auto }.map { it.song }
        val picks = r.next(15, own.mapTo(HashSet()) { it.ref } + dropped + now.ref, own.lastOrNull() ?: now, settings.adventure); if (picks.isEmpty()) return
        why = why + picks.associate { it.song.ref to it.why }
        if (player.ownRest.filter { it.auto }.map { it.song.ref } != picks.map { it.song.ref }) player.radio(picks.map { it.song })
    }
}
