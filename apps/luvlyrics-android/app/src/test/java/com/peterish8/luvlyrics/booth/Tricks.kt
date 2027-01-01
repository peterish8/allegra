package com.peterish8.luvlyrics.booth

import com.peterish8.luvlyrics.App
import com.peterish8.luvlyrics.core.Exit
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.play.Listen
import com.peterish8.luvlyrics.ui.Deck
import com.peterish8.luvlyrics.ui.Flight
import com.peterish8.luvlyrics.ui.Kind
import com.peterish8.luvlyrics.ui.Place
import kotlinx.coroutines.launch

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
            // One flat colour over the whole cover and a title that fits nowhere: "bright:white", "bright:ffee00".
            "bright" -> { val c = mapOf("white" to "ffffff", "yellow" to "ffe600", "lime" to "b6ff1a", "black" to "000000")[v] ?: v; val file = java.io.File(app.filesDir, "flat-$v.svg")
                file.writeText("""<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 500 500"><rect width="500" height="500" fill="#$c"/></svg>""")
                val all = songs(app); app.player.play(listOf(all[1].copy(title = "Everything We Never Said on the Last Train Home", artist = "The Very Long Name Orchestra of the Northern Coast", artwork = "file://${file.path}")) + all.drop(2).take(12), 0, "Made for you")
                // Sound runs far too fast here, so the song is held at one second.
                app.player.pause(); app.player.seek(47f) }
            // A song the server does not have, alone in the queue.
            "dead" -> { app.settings.autoplay(false); app.autoplay.on = false; app.player.play(songs(app)[1].copy(ref = "saavn:nowhere", stream = "/api/stream/nowhere")) }
            // The phone's own battery saver.
            "saving" -> { val on = v == "1"; org.robolectric.Shadows.shadowOf(app.getSystemService(android.os.PowerManager::class.java)).setIsPowerSaveMode(on); app.sendBroadcast(android.content.Intent(android.os.PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)) }
            // The room as it is that far into a sleep timer.
            "night" -> app.player.javaClass.getDeclaredMethod("setNight", Float::class.java).apply { isAccessible = true }.invoke(app.player, v.toFloat())
            // Another cover for the song that plays, as if it had been picked: a number is a song of the catalogue.
            "recover" -> { val s = app.player.song!!; app.say("Cover changed", app.library.cover(s, songs(app)[v.toInt()].art(500))) }
            // Words in other letters for the song that plays: "tamil", "hindi", or "none" for words without times.
            "words" -> { val l = when (v) { "tamil" -> listOf("நிலவின் பாடல் கேட்கிறேன்", "உன் கண்கள் பேசும் நேரம்", "காதல் மழை பொழியும் இரவில்", "தேன்மொழி நீ என் வானம்"); "hindi" -> listOf("दिल का दरवाज़ा खुला है", "तेरी यादों की बारिश में", "चलो आज कहीं दूर चलें", "रात भर बातें करें"); else -> listOf("First line without a time", "second one, a little longer than the first", "third", "and a fourth to end it") }
                val text = List(24) { i -> (if (v == "none") "" else "[%02d:%02d.00] ".format(java.util.Locale.US, i * 4 / 60, i * 4 % 60)) + l[i % 4] }.joinToString("\n"); app.words.choose(app.player.song!!, com.peterish8.luvlyrics.core.Lyrics.parse(text, "You")) }
            "radio" -> app.player.radio(songs(app).drop(10).take(v.toInt()))
            "toggle" -> app.player.toggle()
            "seek" -> app.player.seek(v.toFloat())
            "next" -> { app.player.next(); if (v == "still") { app.player.pause(); app.player.seek(20f) } }
            "deck" -> app.nav.deck(Deck.valueOf(v))
            "go" -> app.nav.push(Place(Kind.valueOf(v.substringBefore('=')), v.substringAfter('=', ""), v.substringAfter('=', "")))
            // What stands in a page's place when it broke. The breaking itself is tried in ui/TroubleTest.kt.
            "tripped" -> { app.nav.push(Place(Kind.valueOf(v))); app.trouble.met(app.nav) { } }
            // The records room with only so many covers: "shelf:3".
            "shelf" -> app.nav.push(Place(Kind.Records, "few", "A short shelf", songs(app).distinctBy { it.artwork }.take(v.toInt())))
            // Covers nearly white, yellow and lime: played, and in a playlist called "bright".
            "brights" -> { val all = listOf("fff", "fff04a", "c8ff3d", "ffe9f2").mapIndexed { i, c -> val f = java.io.File(app.filesDir, "bright$i.svg"); f.writeText("<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 500 500'><rect width='500' height='500' fill='#$c'/><circle cx='330' cy='180' r='90' fill='#000' opacity='.12'/><rect x='60' y='330' width='380' height='14' fill='#000' opacity='.1'/></svg>")
                songs(app)[i].copy(ref = "saavn:bright$i", artwork = "file://${f.path}") }; app.library.create("bright", all); app.player.play(all, v.toIntOrNull() ?: 0, "bright") }
            // A playlist of so many songs, opened: "hand:1". "hand:0" has songs without a picture.
            "hand" -> { val n = v.toInt(); val all = songs(app).distinctBy { it.artwork }; app.nav.push(Place(Kind.Mix, "", if (n == 0) "No covers" else "$n in the hand", if (n == 0) all.take(3).map { it.copy(ref = it.ref + "x", artwork = "") } else all.take(n))) }
            "backing" -> app.nav.backing = v.toFloat()
            "added" -> { val p = app.library.playlists!!.first { it.name == v }; val s = songs(app)[4]; app.say("Added to ${p.name}", com.peterish8.luvlyrics.ui.Sight(p.id, p.name, from = androidx.compose.ui.geometry.Rect(700f, 500f, 820f, 620f), flies = s.art(150))) { } }
            "share" -> (app.player.song ?: songs(app).first()).let { app.share.song(it.copy(ref = "saavn:aRZbUYD7")) } // the invented songs have no code of their own
            // The picture made for sending, beside the booth's own.
            "sent" -> java.io.File(app.cacheDir, "share").listFiles().orEmpty().forEach { it.copyTo(java.io.File(System.getenv("BOOTH_OUT"), "sent.png"), true) }
            // This computer says it has a camera, so the page asks for it.
            "eye" -> org.robolectric.Shadows.shadowOf(app.packageManager).setSystemFeature(android.content.pm.PackageManager.FEATURE_CAMERA_ANY, true)
            "back" -> app.nav.back()
            // The home screen widget in every size, on a wallpaper of two greys, beside the booth's own pictures.
            "widget" -> app.scope.launch { for ((w, h) in listOf(110 to 50, 180 to 56, 300 to 56, 150 to 160, 200 to 170, 280 to 120, 330 to 190, 330 to 250)) { val d = app.resources.displayMetrics.density; val pw = (w * d).toInt(); val ph = (h * d).toInt(); val pad = (8 * d).toInt()
                val face = com.peterish8.luvlyrics.widget.WidgetSync.sample(app, w, h).apply(app, android.widget.FrameLayout(app)); face.measure(android.view.View.MeasureSpec.makeMeasureSpec(pw, android.view.View.MeasureSpec.EXACTLY), android.view.View.MeasureSpec.makeMeasureSpec(ph, android.view.View.MeasureSpec.EXACTLY)); face.layout(0, 0, pw, ph)
                val b = android.graphics.Bitmap.createBitmap(pw + 2 * pad, ph + 2 * pad, android.graphics.Bitmap.Config.ARGB_8888); val c = android.graphics.Canvas(b); c.drawColor(0xFF6B7078.toInt()); c.translate(pad.toFloat(), pad.toFloat()); face.draw(c); java.io.File(System.getenv("BOOTH_OUT"), "$v-${w}x$h.png").outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) } } }
            "pins" -> app.settings.pinned(app.library.playlists.orEmpty().take(4).map { it.id })
            "say" -> app.say(v)
            // Downloads in every state, as rows of the table: nothing is fetched here.
            "coming" -> app.scope.launch { val jobs = app.db.jobs(); songs(app).take(5).forEachIndexed { i, s -> app.db.songs().learn(listOf(s)); jobs.put(com.peterish8.luvlyrics.data.DownloadRow(s.ref, listOf("running", "running", "paused", "failed", "queued")[i], if (i < 3) 30L + 20 * i else 0, 100, if (i == 3) "This song can’t be downloaded right now" else null, i.toLong())) } }
            // Some songs are on the phone.
            "kept" -> app.scope.launch { songs(app).drop(5).take(v.toIntOrNull() ?: 6).forEach { app.db.songs().learn(listOf(it)); app.db.songs().file(it.ref, "file:///none/${it.ref}", 4_000_000, null) } }
            // "net:offline=1" shapes the mock server's network. Only on a server of your own: the one on :9099 is shared.
            "net" -> { check(":9099" !in com.peterish8.luvlyrics.BuildConfig.API_URL) { "the server on :9099 is shared" }; Thread { java.net.URL("${com.peterish8.luvlyrics.BuildConfig.API_URL}/__net?$v").readText() }.apply { start(); join(2_000) } }
            "offline" -> App::class.java.getDeclaredMethod("setOnline", Boolean::class.java).apply { isAccessible = true }.invoke(app, v != "1")
            "cover" -> app.nav.show(com.peterish8.luvlyrics.ui.Sheet.CoverPick(songs(app)[v.toIntOrNull() ?: 0]))
            "version" -> app.nav.show(com.peterish8.luvlyrics.ui.Sheet.Versions(songs(app)[v.toIntOrNull() ?: 0]))
            // Allegra without a microphone: "ear:words" listens with an invented loudness, "ear" alone in silence, "hear:play leo" does what was said.
            "ear" -> { val a = app.allegra; fun set(name: String, v: Any, type: Class<*>) { a.javaClass.getDeclaredMethod(name, type).apply { isAccessible = true }.invoke(a, v) }
                set("setState", com.peterish8.luvlyrics.voice.Allegra.State.Listening, com.peterish8.luvlyrics.voice.Allegra.State::class.java); set("setWords", v, String::class.java); app.scope.launch(app.uiClock) { var t = 0; while (v.isNotEmpty() && t < 240) { androidx.compose.runtime.withFrameNanos { }; t++; set("setLevel", (.5f + .5f * kotlin.math.sin(t * .31f)) * (.35f + .65f * kotlin.math.abs(kotlin.math.sin(t * .07f))), Float::class.java) } } }
            "hear" -> { app.nav.show(com.peterish8.luvlyrics.ui.Sheet.Voice); app.allegra.act(v) }
            "menu" -> app.nav.show(com.peterish8.luvlyrics.ui.Sheet.SongMenu(songs(app)[v.toIntOrNull() ?: 0]))
            "undo" -> app.say(v) { }
            "wheel" -> app.settings.wheel(v == "1")
            "full" -> app.settings.coverFull(v == "1")
            // A film poster: its own large name at the foot, where a phone that is not tall puts the song's name over the wheel.
            "poster" -> { val drawn = "<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 500 500'><rect width='500' height='500' fill='#6f8c86'/><rect y='330' width='500' height='170' fill='#3a4442'/><text x='20' y='475' font-size='110' font-weight='bold' fill='#ffffff'>POSTER</text></svg>"
                app.player.play(listOf(songs(app)[1].copy(ref = "saavn:poster", title = "Soul of Doctor", artist = "Anirudh Ravichander", artwork = "data:image/svg+xml;base64," + android.util.Base64.encodeToString(drawn.toByteArray(), android.util.Base64.NO_WRAP))), 0, "poster"); app.player.pause() }
            "calm" -> app.settings.lessMotion(v == "1")
            else -> check(People.run(app, k, v, songs(app)) || Arrivals.run(app, k, v, songs(app))) { "unknown trick $k" }
        }
    }
}
