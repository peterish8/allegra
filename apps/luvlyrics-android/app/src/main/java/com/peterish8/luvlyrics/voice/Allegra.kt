package com.peterish8.luvlyrics.voice

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.peterish8.luvlyrics.App
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.core.Words
import com.peterish8.luvlyrics.data.ApiProblem
import com.peterish8.luvlyrics.play.Repeat
import com.peterish8.luvlyrics.taste.Mood
import com.peterish8.luvlyrics.ui.Deck
import com.peterish8.luvlyrics.ui.Kind
import com.peterish8.luvlyrics.ui.Place
import com.peterish8.luvlyrics.ui.Sheet
import com.peterish8.luvlyrics.ui.Tab
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Allegra, by voice. The phone's own speech recogniser turns sound into words; the sound is never kept and neither is the
 * sentence. The music starts first and anything Allegra says comes after, so an answer never holds up a song.
 */
class Allegra(private val app: App) {
    enum class State { Idle, Listening, Working, Done, Trouble }
    var state by mutableStateOf(State.Idle); private set
    /** The words so far, while listening. */
    var words by mutableStateOf(""); private set
    var reply by mutableStateOf(""); private set
    /** How loud the voice is, 0 to 1. */
    var level by mutableFloatStateOf(0f); private set
    private var ear: SpeechRecognizer? = null; private var voice: TextToSpeech? = null; private var close: Job? = null; private var wasPlaying = false; private var waiting: SpeechRecognizer? = null

    val able: Boolean get() = SpeechRecognizer.isRecognitionAvailable(app)
    /** Listening for the name is only offered where the phone can do it without sending sound anywhere. */
    val wakeAble: Boolean get() = Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(app)

    fun listen() {
        close?.cancel(); sleepName(); voice?.stop(); words = ""; reply = ""; level = 0f
        if (!able) { state = State.Trouble; reply = "This phone has no speech recognition. You can type instead."; return }
        // Its own music would drown the listener out.
        wasPlaying = app.player.playing; if (wasPlaying) app.player.pause(); state = State.Listening
        ear?.destroy(); ear = SpeechRecognizer.createSpeechRecognizer(app).also { it.setRecognitionListener(Hearing()); it.startListening(ask(partial = true)) }
    }
    /** The listener changed their mind. */
    fun stop() { ear?.cancel(); ear?.destroy(); ear = null; if (state == State.Listening) carryOn(); state = State.Idle; close?.cancel(); wake() }
    private fun carryOn() { if (wasPlaying && !app.player.playing) app.player.toggle(); wasPlaying = false }
    private fun ask(partial: Boolean) = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM).putExtra(RecognizerIntent.EXTRA_LANGUAGE, tag()).putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, partial).putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
    private fun tag() = when (app.settings.voiceLanguage) { "ta" -> "ta-IN"; "hi" -> "hi-IN"; else -> "en-IN" }

    private inner class Hearing : RecognitionListener {
        override fun onRmsChanged(rms: Float) { level = ((rms + 2) / 12).coerceIn(0f, 1f) }
        override fun onPartialResults(b: Bundle?) { first(b)?.let { words = it } }
        override fun onResults(b: Bundle?) { ear?.destroy(); ear = null; val said = first(b); if (said == null) trouble("I didn’t catch that. Try again.") else act(said) }
        override fun onError(e: Int) { ear?.destroy(); ear = null
            trouble(when (e) { SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "I didn’t catch that. Try again."; SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Speech needs a connection on this phone. You can type instead."; SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "LuvLyrics isn’t allowed to use the microphone."
                SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> "This phone can’t hear that language yet. Choose another in settings."; else -> "Listening stopped. Try again." }) }
        override fun onReadyForSpeech(b: Bundle?) = Unit; override fun onBeginningOfSpeech() = Unit; override fun onBufferReceived(b: ByteArray?) = Unit; override fun onEndOfSpeech() { level = 0f }; override fun onEvent(t: Int, b: Bundle?) = Unit
        private fun first(b: Bundle?) = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim()?.ifEmpty { null }
    }
    private fun trouble(text: String) { state = State.Trouble; reply = text; carryOn() }

    /** Does what [said] asks. Also used for typed requests. */
    fun act(said: String) {
        words = said; state = State.Working; val order = Ears.hear(said); val p = app.player; val nav = app.nav
        val moves = order is Order.Play || order is Order.Feel || order == Order.Radio
        // Everything that does not start something new lets the music that was on come back first.
        if (!moves && order != Order.Pause) carryOn() else wasPlaying = false
        when (order) {
            Order.Next -> { p.next(); done("Next one") }; Order.Back -> { p.back(); done("Going back") }; Order.Pause -> { if (p.playing) p.pause(); done("Paused") }; Order.Resume -> { if (!p.playing) p.toggle(); done(if (p.song == null) "There’s nothing to play yet" else "Playing") }
            Order.Again -> { p.seek(0f); if (!p.playing) p.toggle(); done("From the top") }; Order.Shuffle -> { p.changeShuffle(true); done("Shuffled") }; Order.RepeatOne -> { while (p.repeat != Repeat.One) p.cycleRepeat(); done("On repeat") }
            Order.Like -> { val s = p.song; if (s == null) done("Nothing is playing") else { if (!app.library.isLiked(s)) app.library.toggleLike(s); done("Added to Liked songs") } }
            Order.Lyrics -> { if (p.song == null) done("Nothing is playing") else { finish(); nav.deck(Deck.Lyrics) } }
            Order.What -> done(p.song?.let { "This is ${it.name} by ${it.by}" } ?: "Nothing is playing")
            Order.Radio -> { val s = p.song; if (s == null) done("Play a song first") else { app.autoplay.from(s); done("More like ${s.name}") } }
            is Order.Sleep -> { p.sleepIn(order.minutes); done("I’ll pause in ${order.minutes} minutes") }
            is Order.Open -> { finish(); when (order.place) { "library" -> nav.open(Tab.Library); "luvs" -> nav.open(Tab.Luvs); "search" -> nav.open(Tab.Search); "downloads" -> { nav.open(Tab.Library); nav.push(Place(Kind.Downloads)) }; else -> nav.push(Place(Kind.Settings)) } }
            is Order.Find -> { finish(); nav.open(Tab.Search); app.search.run(order.query) }
            is Order.Play -> fetch { find(order.query)?.let { (s, sure) -> if (sure) { p.play(s, "Allegra"); done("Playing ${s.name} by ${s.by}") } else show(order.query) } ?: show(order.query) }
            is Order.Queue -> fetch { find(order.query)?.let { (s, _) -> p.addToQueue(listOf(s)); done("${s.name} is in the queue") } ?: show(order.query) }
            is Order.Download -> fetch { find(order.query)?.let { (s, _) -> app.downloads.add(listOf(s)); done("Downloading ${s.name}") } ?: show(order.query) }
            is Order.Feel -> fetch { feel(order) }
            Order.Nothing -> trouble("I didn’t catch that. Try again.")
        }
    }
    private fun fetch(run: suspend () -> Unit) { app.scope.launch { try { run() } catch (e: ApiProblem) { trouble(if (e.offline) "You’re offline. I can still play what you’ve downloaded." else e.text) } } }
    /** Not sure enough to play: the choices are shown instead. */
    private fun show(q: String) { carryOn(); finish(); app.nav.open(Tab.Search); app.search.run(q) }

    /** The best match, the listener's own songs first, and whether it is clearly the one. */
    private suspend fun find(q: String): Pair<Song, Boolean>? {
        val wanted = Words.of(q); if (wanted.isEmpty()) return null
        fun fits(s: Song) = Words.match(Words.of("${s.name} ${s.artist}"), wanted)
        (app.library.songs.orEmpty() + app.library.liked.orEmpty() + app.library.downloaded).filter { app.online || it.onPhone || it.ref in app.library.files }.firstOrNull { fits(it) && Words.of(it.name).any { w -> w in wanted } }?.let { return it to true }
        val found = app.api.search(q, 8); val best = found.firstOrNull { fits(it) } ?: return found.firstOrNull()?.let { it to false }; return best to true
    }
    private suspend fun feel(o: Order.Feel) {
        val language = o.language ?: app.settings.languages.firstOrNull() ?: app.taste.book?.languages?.maxByOrNull { it.value }?.takeIf { it.value > 2 }?.key; val m = o.mood
        val loved = if (o.query.isEmpty()) app.taste.moods.best(m)?.let { app.taste.book?.names?.get(it) } else null
        val found = app.api.search(listOfNotNull(o.query.ifEmpty { null }, language, m.ask, "songs").joinToString(" "), 40)
        // What has worked for this mood before leads, then the listener's taste decides the rest.
        val known = loved?.let { runCatching { app.api.search("$it ${m.ask}", 10) }.getOrNull() }.orEmpty()
        val list = app.taste.rank(known + found, 25).map { it.song }.sortedByDescending { app.taste.moods.worth(m, it.leadArtist).coerceIn(-2.0, 3.0) }
        if (list.isEmpty()) return show("${language.orEmpty()} ${m.ask}".trim())
        app.player.play(list, 0, m.label); done(warm(m))
    }
    private fun warm(m: Mood) = when (m) { Mood.Calm -> "Something calm for you"; Mood.Low -> "Here’s something gentle"; Mood.Heartbreak -> "These ones understand"; Mood.Happy -> "Here’s something bright"; Mood.Party -> "Turning it up"; Mood.Energy -> "Let’s go"; Mood.Focus -> "Quiet music to work to"; Mood.Sleep -> "Something soft. Sleep well"; Mood.Romance -> "Some love songs"; Mood.Drive -> "Music for the road"; Mood.Devotional -> "Devotional songs" }

    private fun done(text: String) { state = State.Done; reply = text; if (app.settings.spokenReplies) speak(text); close?.cancel(); close = app.scope.launch { delay(2_200); finish() } }
    private fun finish() { state = State.Idle; if (app.nav.sheet == Sheet.Voice) app.nav.show(null); wake() }

    /** Short, quiet, over the music. The engine starts by itself the first time and the answer is on screen either way. */
    private fun speak(text: String) {
        val v = voice; if (v != null) { v.speak(text, TextToSpeech.QUEUE_FLUSH, Bundle().apply { putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, .8f) }, "reply"); return }
        var made: TextToSpeech? = null; made = TextToSpeech(app) { ok -> if (ok == TextToSpeech.SUCCESS) { made?.language = Locale("en", "IN"); voice = made; if (state == State.Done) speak(text) } }
    }

    /* ---------- by name ---------- */

    /** Listens for "Allegra" while the app is open and the listener has asked for it. Nothing leaves the phone. */
    fun wake() {
        if (!app.settings.wakeWord || !wakeAble || !app.inFront || waiting != null || state != State.Idle || Build.VERSION.SDK_INT < 31) return
        waiting = SpeechRecognizer.createOnDeviceSpeechRecognizer(app).also { r -> r.setRecognitionListener(object : RecognitionListener {
            override fun onPartialResults(b: Bundle?) = check(b); override fun onResults(b: Bundle?) { check(b); again(400) }
            // Silence ends every attempt. It starts again after a rest, and gives up when the phone refuses.
            override fun onError(e: Int) { if (e == SpeechRecognizer.ERROR_NO_MATCH || e == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) again(600) else if (e == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) again(3_000) else sleepName() }
            private fun check(b: Bundle?) { if (b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty().any { NAME.containsMatchIn(it) } && waiting === r) { sleepName(); app.nav.show(Sheet.Voice) } }
            private fun again(ms: Long) { if (waiting === r) { r.destroy(); waiting = null; app.scope.launch { delay(ms); wake() } } }
            override fun onReadyForSpeech(b: Bundle?) = Unit; override fun onBeginningOfSpeech() = Unit; override fun onRmsChanged(v: Float) = Unit; override fun onBufferReceived(b: ByteArray?) = Unit; override fun onEndOfSpeech() = Unit; override fun onEvent(t: Int, b: Bundle?) = Unit
        }); r.startListening(ask(partial = true)) }
    }
    fun sleepName() { waiting?.destroy(); waiting = null }
    /** The app left the front: the microphone is off, whatever was going on. */
    fun away() { sleepName(); if (state == State.Listening) stop() }
    private companion object { val NAME = Regex("\\b(?:allegra|alegra|allegro)\\b|அலெக்ர|अलेग्र", RegexOption.IGNORE_CASE) }
}
