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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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
    /** What she found, with the next best beside it. It stays on the sheet, so a wrong guess is one touch from the right one. */
    class Card(val picks: List<Song>, val did: Did); enum class Did { Offers, Plays, Queued, Downloads }
    var card by mutableStateOf<Card?>(null); private set
    /** The words to look for by hand, when she found nothing or can't hear. */
    var ask by mutableStateOf(""); private set
    /** "I want this song": she has asked which one and listens for its name. */
    var asked by mutableStateOf(false); private set
    /** The microphone is being held down: she listens until the finger lifts, however long the pause. */
    var holding = false; private var work: Job? = null
    private var ear: SpeechRecognizer? = null; private var voice: TextToSpeech? = null; private var close: Job? = null; private var wasPlaying = false; private var waiting: SpeechRecognizer? = null

    val able: Boolean get() = SpeechRecognizer.isRecognitionAvailable(app)
    /** Listening for the name is only offered where the phone can do it without sending sound anywhere. */
    val wakeAble: Boolean get() = Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(app)

    fun listen() {
        close?.cancel(); sleepName(); voice?.stop(); work?.cancel(); words = ""; reply = ""; level = 0f; card = null; ask = ""
        if (!able) { state = State.Trouble; reply = "This phone has no speech recognition. You can type instead."; return }
        // Its own music would drown the listener out.
        wasPlaying = app.player.sounding; if (wasPlaying) app.player.hush(); state = State.Listening
        ear?.destroy(); ear = SpeechRecognizer.createSpeechRecognizer(app).also { it.setRecognitionListener(Hearing()); it.startListening(ask(partial = true)) }
    }
    /** Finished talking: what was heard so far is what was asked. */
    fun release() { holding = false; if (state == State.Listening) ear?.stopListening() }
    /** The listener changed their mind. Whatever was being looked for is dropped, so nothing starts to play after the sheet has gone. */
    fun stop() { holding = false; work?.cancel(); ear?.cancel(); ear?.destroy(); ear = null; if (state == State.Listening) carryOn(); state = State.Idle; close?.cancel(); wake() }
    /** Nothing said, nothing found. What was there stays until then, so a sheet that is leaving doesn't change on its way. */
    fun fresh() { state = State.Idle; asked = false; words = ""; reply = ""; level = 0f; card = null; ask = "" }
    /** The sheet was touched: it no longer leaves by itself. */
    fun stay() { close?.cancel() }
    private fun carryOn() { if (wasPlaying && !app.player.sounding) app.player.here { toggle() }; wasPlaying = false }
    private fun ask(partial: Boolean) = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM).putExtra(RecognizerIntent.EXTRA_LANGUAGE, tag()).putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, partial).putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5).apply { if (holding) for (k in listOf(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS)) putExtra(k, 8_000L) }
    private fun tag() = when (app.settings.voiceLanguage) { "ta" -> "ta-IN"; "hi" -> "hi-IN"; else -> "en-IN" }

    private inner class Hearing : RecognitionListener {
        override fun onRmsChanged(rms: Float) { level = ((rms + 2) / 12).coerceIn(0f, 1f) }
        override fun onPartialResults(b: Bundle?) { first(b)?.let { words = it } }
        override fun onResults(b: Bundle?) { ear?.destroy(); ear = null; val said = first(b); if (said == null) trouble("I didn’t catch that. Try again.") else act(said, b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty().drop(1)) }
        override fun onError(e: Int) { ear?.destroy(); ear = null
            trouble(when (e) { SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "I didn’t catch that. Try again."; SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Listening needs a connection on this phone. You can type instead."; SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "LuvLyrics isn’t allowed to use the microphone."
                SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> "This phone can’t hear that language yet. Choose another below."; else -> "Listening stopped. Try again." }) }
        override fun onReadyForSpeech(b: Bundle?) = Unit; override fun onBeginningOfSpeech() = Unit; override fun onBufferReceived(b: ByteArray?) = Unit; override fun onEndOfSpeech() { level = 0f }; override fun onEvent(t: Int, b: Bundle?) = Unit
        private fun first(b: Bundle?) = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim()?.ifEmpty { null }
    }
    private fun trouble(text: String) { state = State.Trouble; reply = text; carryOn() }

    /** Does what [said] asks. Also used for typed requests. [others] is what the phone thinks it may have been instead. */
    fun act(said: String, others: List<String> = emptyList()) {
        // She asked for the name, so what comes now is the name, unless it is plainly something else.
        val answer = asked; asked = false; words = said; state = State.Working; val order = Ears.hear(said).let { if (answer && (it is Order.Feel || it is Order.Find)) Order.Play(said) else it }; val p = app.player; val nav = app.nav
        val moves = order is Order.Play || order is Order.Feel || order == Order.Radio || order == Order.Any || order == Order.Which
        // Everything that does not start something new lets the music that was on come back first.
        val wasOn = wasPlaying; if (!moves && order != Order.Pause) carryOn() else wasPlaying = false
        when (order) {
            Order.Next -> { p.next(); done("Next one") }; Order.Back -> { p.back(); done("Going back") }; Order.Pause -> { if (p.playing) p.pause(); done("Paused") }; Order.Resume -> { if (!p.playing) p.toggle(); done(if (p.song == null) "There’s nothing to play yet" else "Playing") }
            Order.Again -> { p.seek(0f); if (!p.playing) p.toggle(); done("From the top") }; Order.Shuffle -> { p.changeShuffle(true); done("Shuffled") }; Order.RepeatOne -> { p.changeRepeat(Repeat.One); done("On repeat") }
            Order.Like -> { val s = p.song; if (s == null) done("Nothing is playing") else { if (!app.library.isLiked(s)) app.library.toggleLike(s); done("Added to Liked songs") } }
            Order.Lyrics -> { if (p.song == null) done("Nothing is playing") else { finish(); nav.deck(Deck.Lyrics) } }
            Order.What -> done(p.song?.let { "This is ${it.name} by ${it.by}" } ?: "Nothing is playing")
            Order.Radio -> { val s = p.song; if (s == null) done("Play a song first") else { app.autoplay.from(s); done("More like ${s.name}") } }
            is Order.Sleep -> { p.sleepIn(order.minutes); done("I’ll pause in ${order.minutes} minutes") }
            is Order.Open -> { finish(); when (order.place) { "library" -> nav.open(Tab.Library); "luvs" -> nav.open(Tab.Luvs); "search" -> nav.open(Tab.Search); "downloads" -> { nav.open(Tab.Library); nav.push(Place(Kind.Downloads)) }; else -> nav.push(Place(Kind.Settings)) } }
            is Order.Find -> { finish(); nav.open(Tab.Search); app.search.run(order.query) }
            is Order.Play -> { val names = (listOf(order.query) + Ears.readings(said) + others.flatMap(Ears::readings)).distinct(); fetch { val (l, sure) = find(names); if (l.isEmpty()) lost(order.query) else if (sure) { p.play(l.first(), "Allegra"); done("Playing ${l.first().name}", Card(l, Did.Plays)) } else { carryOn(); done("Is it this one?", Card(l, Did.Offers)) } } }
            // She asks once. If the answer names nothing either, the listener is shown how to say it.
            Order.Which -> if (answer) trouble("Say the song’s name, like “play Hukum”.") else { val on = wasOn; listen(); if (state == State.Listening) { asked = true; wasPlaying = wasPlaying || on } }
            Order.Any -> { val l = app.discover.forYou.ifEmpty { app.library.liked.orEmpty() }.shuffled(); if (l.isEmpty()) trouble("There’s nothing to pick from yet. Say a song’s name.") else { p.play(l, 0, "Made for you"); done("Some music for you", Card(l.take(4), Did.Plays)) } }
            is Order.Queue -> fetch { val (l, _) = find(listOf(order.query)); if (l.isEmpty()) lost(order.query) else { p.addToQueue(l.take(1)); done("${l.first().name} is in the queue", Card(l, Did.Queued)) } }
            is Order.Download -> fetch { val (l, _) = find(listOf(order.query)); if (l.isEmpty()) lost(order.query) else { app.downloads.add(l.take(1)); done("Downloading ${l.first().name}", Card(l, Did.Downloads)) } }
            is Order.Feel -> fetch { feel(order) }
            Order.Nothing -> trouble("I didn’t catch that. Try again.")
        }
    }
    private fun fetch(run: suspend () -> Unit) { work?.cancel(); work = app.scope.launch { try { run() } catch (e: ApiProblem) { trouble(if (e.offline) "You’re offline. I can still play what you’ve downloaded." else e.text) } } }
    private fun show(q: String) { carryOn(); finish(); app.nav.open(Tab.Search); app.search.run(q) }
    private fun lost(q: String) { ask = q; trouble("I couldn’t find “$q”") }

    /**
     * The songs that [names] may mean, the likeliest first, and whether that one is clearly it. The first name is what she thinks was
     * asked for; the others are the same sentence read or heard differently. Words that were heard a little wrong still find their song.
     */
    private suspend fun find(names: List<String>): Pair<List<Song>, Boolean> = coroutineScope {
        val all = (app.library.songs.orEmpty() + app.library.liked.orEmpty() + app.library.downloaded).distinctBy { it.ref }.filter { app.online || it.onPhone || it.ref in app.library.files }; val latin = Latin::of
        val own = withContext(Dispatchers.Default) { Picks.near(all, names, latin) }
        // Her own song starts at once: asking the catalog must not hold it up.
        if (own.firstOrNull()?.let { it.fit >= Picks.SURE } == true) return@coroutineScope Picks.sort(own, names, latin)
        // The likeliest three are asked for together, so the third costs no more time than the first.
        val asks = names.take(3).map { q -> async { try { app.api.search(q, 10) } catch (e: ApiProblem) { if (q == names[0] && own.isEmpty()) throw e; emptyList() } } }.awaitAll().flatten()
        val first = withContext(Dispatchers.Default) { Picks.sort(own + Picks.near(asks, names, latin, .3f), names, latin) }
        if (first.second || first.first.isNotEmpty() && Near.fit(first.first[0], names[0], latin) > .6f) return@coroutineScope first
        // Nothing comes near. The catalog may know the song by its strongest words alone.
        val short = Words.of(latin(names[0])).filter { it.length > 2 }.sortedByDescending { it.length }.take(2).joinToString(" "); val more = if (short.isEmpty() || short == names[0]) emptyList() else runCatching { app.api.search(short, 10) }.getOrElse { if (it is ApiProblem) emptyList() else throw it }
        withContext(Dispatchers.Default) { Picks.sort(own + Picks.near(asks + more, names, latin, 0f), names, latin) }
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

    private fun done(text: String, found: Card? = null) { state = State.Done; reply = text; card = found; if (app.settings.spokenReplies) speak(text); close?.cancel()
        // Choices wait for an answer. Something that is done needs only a moment to be read, a little longer with a way to change it.
        if (found?.did != Did.Offers) close = app.scope.launch { delay(if (found == null) 2_200 else 6_000); finish() } }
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

/** Tamil and Hindi letters as English ones, so a song that was said in one script is found in the other. Older phones cannot do this. */
internal object Latin { private val turn by lazy { if (Build.VERSION.SDK_INT >= 29) runCatching { android.icu.text.Transliterator.getInstance("Any-Latin; Latin-ASCII") }.getOrNull() else null }
    fun of(t: String): String = if (Build.VERSION.SDK_INT < 29 || t.all { it.code < 0x250 }) t else turn?.let { synchronized(it) { it.transliterate(t) } } ?: t }

/** Which songs answer a spoken request. */
object Picks {
    /** From here on it is the song, not only one like it. */
    const val SURE = .84f
    class Found(val song: Song, val fit: Float)
    /** How well the best reading of the sentence fits. A later reading has to fit better than the first to win. */
    private fun fit(s: Song, names: List<String>, latin: (String) -> String): Float { var top = 0f; names.forEachIndexed { i, n -> top = maxOf(top, Near.fit(s, n, latin) - .02f * minOf(i, 4)) }; return top }
    /** Those of [songs] that come near one of [names], the nearest first. */
    fun near(songs: List<Song>, names: List<String>, latin: (String) -> String = { it }, least: Float = .72f): List<Found> = songs.map { Found(it, fit(it, names, latin)) }.filter { it.fit >= least }.sortedByDescending { it.fit }
    /** One main answer and the next best, never the same recording twice. Whoever stands first in [found] wins when two fit alike: the listener's own, then the catalog's own order. */
    fun sort(found: List<Found>, names: List<String>, latin: (String) -> String = { it }, most: Int = 6): Pair<List<Song>, Boolean> { val out = ArrayList<Found>()
        for (f in found.sortedByDescending { kotlin.math.round(it.fit * 25) }) if (out.size < most && out.none { Words.sameRecording(it.song, f.song) }) out += f
        return out.map { it.song } to ((out.firstOrNull()?.fit ?: 0f) >= SURE) }
}
