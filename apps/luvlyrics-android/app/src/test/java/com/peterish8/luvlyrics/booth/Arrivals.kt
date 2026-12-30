package com.peterish8.luvlyrics.booth

import androidx.compose.runtime.MutableState
import com.peterish8.luvlyrics.App
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.data.Brought
import com.peterish8.luvlyrics.data.ImportFile
import com.peterish8.luvlyrics.data.ImportFile.Match
import com.peterish8.luvlyrics.data.ImportFile.Track
import com.peterish8.luvlyrics.data.Importer.Step
import com.peterish8.luvlyrics.data.SpotifyLink
import com.peterish8.luvlyrics.update.Notes
import com.peterish8.luvlyrics.update.Release
import com.peterish8.luvlyrics.update.Updates
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The pages for music, listens and versions that come in, in states that need an account or a published build:
 * "import:preview", "import:match", "import:review", "import:done", "import:spotify", "import:off", "brainz:on", "brainz:again", "update:found". "paste:one/two" is a list with a song on each line.
 */
object Arrivals {
    fun run(app: App, k: String, v: String, all: List<Song>): Boolean { when (k) { "import" -> bring(app, v, all); "update" -> update(app, v); "paste" -> com.peterish8.luvlyrics.ui.ListJob.text = com.peterish8.luvlyrics.ui.filled(v.replace('/', '\n')); "brainz" -> { put(app.brainz, "name", "booth"); put(app.brainz, "needsToken", v == "again") }; else -> return false }; return true }

    private fun track(s: Song) = Track(s.title, s.artist)
    private fun key(t: Track) = ImportFile.key(t.title, t.artist)
    private fun bring(app: App, v: String, all: List<Song>) {
        val job = app.importer; put(app.account, "owner", "booth"); job.look(); app.spotify.look()
        val rows = all.take(14).associateBy { key(track(it)) }; val gone = Track("A song only my cousin has", "Nobody")
        fun found(n: Int) = rows.entries.take(n).withIndex().associate { (i, e) -> e.key to Match(e.value, i % 5 == 3, i % 5 != 3) } + (key(gone) to Match(null, false, false))
        job.javaClass.getDeclaredField("tracks").apply { isAccessible = true }.set(job, rows.mapValues { track(it.value) } + (key(gone) to gone))
        when (v) {
            "preview" -> { put(job, "bundle", ImportFile.Bundle("spotify-export", all.map(::track), listOf("மழை நேரம்", "Late drive home", "Gym").mapIndexed { i, n -> ImportFile.Listed(n, "l$i", all.drop(i).take(9 + i).map(::track)) }, skipped = 3)); put(job, "lists", setOf("l0", "l1")); put(job, "step", Step.Preview) }
            "match" -> { put(job, "total", 1204); put(job, "step", Step.Matching); app.scope.launch { for (i in 1..14) { put(job, "results", found(i)); put(job, "done", i * 71); delay(260) } } }
            "review" -> { put(job, "results", found(14)); put(job, "step", Step.Review) }
            "done" -> { put(job, "results", found(14)); put(job, "brought", Brought(0, 412, 7)); put(job, "step", Step.Done) }
            "off" -> put(app.spotify, "status", SpotifyLink.Status(false, false, false, emptyMap()))
            "spotify" -> app.spotify.let { put(it, "status", SpotifyLink.Status(true, true, true, mapOf("s1" to 5L))); put(it, "selected", setOf("s0", "s1"))
                put(it, "sources", listOf("Liked Songs", "Late drive home", "மழை நேரம்", "Old one").mapIndexed { i, n -> SpotifyLink.Source("s$i", n, 40 * (i + 1), false, if (i == 0) null else all[i].art(150), i == 0, i == 3) }) }
        }
    }
    private fun update(app: App, v: String) { val u = app.updates
        put(u, "latest", Release("2.1.0", 9, "0", 19_400_000, "", listOf(Notes("2.1.0", "4 January", listOf("The words follow your finger", "Downloads carry on after a flight")), Notes("2.0.0", "30 December", listOf("A new app, made for Android from the first line")))))
        put(u, "step", Updates.Step.entries.first { it.name.equals(v, true) }); if (v == "loading") app.scope.launch { for (i in 0..100) { progress(u, i / 100f); delay(30) } }
    }
    private fun progress(u: Updates, at: Float) { u.javaClass.getDeclaredField("progress\$delegate").apply { isAccessible = true }.get(u).let { (it as androidx.compose.runtime.MutableFloatState).floatValue = at } }

    /** Sets what a class keeps to itself: a state that the booth cannot reach by touching. */
    @Suppress("UNCHECKED_CAST") private fun put(of: Any, name: String, v: Any?) { (of.javaClass.getDeclaredField("$name\$delegate").apply { isAccessible = true }.get(of) as MutableState<Any?>).value = v }
}
