package com.peterish8.luvlyrics.play

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.peterish8.luvlyrics.core.Radio
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.core.Verdict
import com.peterish8.luvlyrics.core.verdict
import com.peterish8.luvlyrics.data.Api
import com.peterish8.luvlyrics.data.ApiProblem
import com.peterish8.luvlyrics.data.Settings
import com.peterish8.luvlyrics.taste.TasteStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
    /** The radio does its sums here, one after the other, never on the thread that draws and that tells the sound to stop. */
    private val work = Dispatchers.Default.limitedParallelism(1)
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
        scope.launch { val near = withContext(work) { r.refillSeed }; if (radio !== r) return@launch; if (!asked.add(near.ref)) return@launch rank(r)
            try { val p = api.radio(near, settings.languages); if (radio === r) { val liked = taste.blend(p.artists, p.languages); withContext(work) { r.taste(liked); p.bySource.forEach { (k, v) -> r.add(v, k, near) } }; rank(r) } } catch (_: ApiProblem) { asked -= near.ref } }
    }
    /** Called while the sound is being stopped or changed, so nothing is worked out here: that would hold up the pause itself. */
    fun heard(l: Listen) { val r = radio ?: return; val v = verdict(l.heardSec, l.exit, l.positionSec, l.song.duration.toDouble())
        scope.launch { val more = withContext(work) { r.record(l.song, v); r.needsMore }; if (radio !== r) return@launch; if (more) fill() else if (v != Verdict.Paused) rank(r) } }
    /** The familiarity setting moved: what is lined up is chosen again. */
    fun again() { radio?.let { r -> scope.launch { rank(r) } } }
    fun drop(s: Song) { dropped += s.ref }
    fun forget() { radio = null; asked.clear(); dropped.clear(); why = emptyMap() }

    private suspend fun rank(r: Radio) {
        if (radio !== r || player.outside != null) return; val now = player.ownSong ?: return; val own = player.ownRest.filter { !it.auto }.map { it.song }; val out = own.mapTo(HashSet()) { it.ref } + dropped + now.ref; val far = settings.adventure
        val picks = withContext(work) { r.next(15, out, own.lastOrNull() ?: now, far) }
        // The song, the queue or what was taken out changed meanwhile: these picks were for something else.
        if (player.ownSong?.ref != now.ref || player.ownRest.filter { !it.auto }.map { it.song } != own || !out.containsAll(dropped)) return rank(r)
        if (radio !== r || player.outside != null || picks.isEmpty()) return
        why = why + picks.associate { it.song.ref to it.why }
        if (player.ownRest.filter { it.auto }.map { it.song.ref } != picks.map { it.song.ref }) player.radio(picks.map { it.song })
    }
}
