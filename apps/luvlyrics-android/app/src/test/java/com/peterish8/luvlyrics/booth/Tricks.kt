package com.peterish8.luvlyrics.booth

import com.peterish8.luvlyrics.App
import com.peterish8.luvlyrics.core.Exit
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.play.Listen
import com.peterish8.luvlyrics.ui.Deck
import com.peterish8.luvlyrics.ui.Flight
import com.peterish8.luvlyrics.ui.Kind
import com.peterish8.luvlyrics.ui.Place

/** Shortcuts for the booth to states that take long to reach by hand: "app:seed", "app:go:Stats", "app:play:3". Songs are the invented ones. */
object Tricks {
    private fun songs(app: App): List<Song> = (app.discover.forYou + app.discover.trending).distinctBy { it.ref }
    fun run(app: App, what: String) { val k = what.substringBefore(':'); val v = what.substringAfter(':', "")
        when (k) {
            // A library somebody has lived in: a month of plays, likes, playlists of many sizes.
            "seed" -> { val all = songs(app); check(all.size > 20) { "the catalogue has not arrived yet" }; val now = System.currentTimeMillis(); val lib = app.library
                for (i in 0 until 160) { val s = all[(i * i + i * 3) % minOf(all.size, 24)]; lib.heard(Listen(s, now - (i * 4L + i % 3) * 3_600_000L, s.duration * .9, s.duration * .9, Exit.Ended, "Made for you")) }
                all.take(14).forEach(lib::toggleLike); lib.save(all.take(20)); lib.create("night drive", all.drop(3).take(16)); lib.create("for amma", all.drop(8).take(5)); lib.create("gym", all.drop(12).take(9)); lib.create("மழை நேரம்", all.drop(1).take(3)); lib.create("a playlist with quite a long name for one row", all.drop(5).take(2)); lib.create("empty one") }
            "play" -> { val all = songs(app); app.player.play(all, v.toIntOrNull() ?: 0, "Made for you") }
            "pause" -> app.player.pause()
            // Nothing makes a sound here, so songs end at once. This one starts over instead of making way, which a film needs.
            "one" -> app.player.changeRepeat(com.peterish8.luvlyrics.play.Repeat.One)
            // A light to the mini player from "x,y" on the screen, as a heart sends it.
            "ray" -> { val (x, y) = v.split(",").map { it.toFloat() }; Flight.light(androidx.compose.ui.geometry.Offset(x, y)) }
            "deck" -> app.nav.deck(Deck.valueOf(v))
            "go" -> app.nav.push(Place(Kind.valueOf(v.substringBefore('=')), v.substringAfter('=', ""), v.substringAfter('=', "")))
            // What stands in a page's place when it broke. The breaking itself is tried in ui/TroubleTest.kt.
            "tripped" -> { app.nav.push(Place(Kind.valueOf(v))); app.trouble.met(app.nav) { } }
            "say" -> app.say(v)
            "undo" -> app.say(v) { }
            "wheel" -> app.settings.wheel(v == "1")
            "calm" -> app.settings.lessMotion(v == "1")
            else -> check(People.run(app, k, v, songs(app))) { "unknown trick $k" }
        }
    }
}
