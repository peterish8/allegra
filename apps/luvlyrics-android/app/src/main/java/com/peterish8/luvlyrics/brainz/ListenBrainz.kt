package com.peterish8.luvlyrics.brainz

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.peterish8.luvlyrics.App
import com.peterish8.luvlyrics.BuildConfig
import com.peterish8.luvlyrics.core.Exit
import com.peterish8.luvlyrics.core.objects
import com.peterish8.luvlyrics.core.text
import com.peterish8.luvlyrics.data.body
import com.peterish8.luvlyrics.data.http
import com.peterish8.luvlyrics.play.Listen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** A listen waiting to be sent. [listenedAt] is in seconds since 1970, [nextAt] in milliseconds. */
data class Queued(val id: Long, val listenedAt: Long, val title: String, val artist: String, val album: String?, val duration: Int, val attempts: Int = 0, val nextAt: Long = 0) {
    fun json(): JSONObject = JSONObject().put("id", id).put("at", listenedAt).put("title", title).put("artist", artist).putOpt("album", album).put("duration", duration).put("attempts", attempts).put("nextAt", nextAt)
    companion object { fun of(o: JSONObject) = Queued(o.optLong("id"), o.optLong("at"), o.optString("title"), o.optString("artist"), o.text("album"), o.optInt("duration"), o.optInt("attempts"), o.optLong("nextAt")) }
}

/** What to do with a batch after ListenBrainz, or the network, answered. */
sealed interface Verdict { data object Sent : Verdict; data object BadToken : Verdict; data object Drop : Verdict; data class Retry(val seconds: Long) : Verdict }

/** The rules, with nothing of the phone in them. */
object Scrobble {
    const val BATCH = 50
    const val MAX_BATCHES = 6
    const val MAX_QUEUED = 1000
    const val MAX_AGE_MS = 30 * 86_400_000L
    private const val NAME_MAX = 300
    private val STEPS = longArrayOf(60, 300, 1_800, 7_200, 21_600)

    /** Longer than 30 s and heard for half of it or 4 minutes. A song of unknown length counts after 4 minutes. */
    fun qualifies(title: String, artist: String, duration: Int, heard: Double): Boolean {
        if (title.isBlank() || artist.isBlank() || !heard.isFinite()) return false
        if (duration <= 0) return heard >= 240
        return duration > 30 && heard >= minOf(duration / 2.0, 240.0)
    }

    fun body(listens: List<Queued>, version: String): JSONObject = JSONObject().put("listen_type", "import").put("payload", JSONArray().also { all ->
        for (l in listens) {
            val extra = JSONObject().put("media_player", "LuvLyrics").put("submission_client", "LuvLyrics")
            if (version.isNotEmpty()) extra.put("submission_client_version", version)
            if (l.duration > 0) extra.put("duration_ms", l.duration * 1000L)
            val about = JSONObject().put("artist_name", l.artist.take(NAME_MAX)).put("track_name", l.title.take(NAME_MAX)).put("additional_info", extra)
            if (!l.album.isNullOrEmpty()) about.put("release_name", l.album.take(NAME_MAX))
            all.put(JSONObject().put("listened_at", l.listenedAt).put("track_metadata", about))
        }
    })

    /** Seconds to wait after [attempts] failures, counting from one. The last step repeats. */
    fun wait(attempts: Int): Long = STEPS[attempts.coerceIn(1, STEPS.size) - 1]

    /** [status] is 0 when there was no answer. [reset] is the server's own "try again in". */
    fun verdict(status: Int, reset: Long?, attempts: Int): Verdict = when {
        status in 200..299 -> Verdict.Sent
        status == 401 -> Verdict.BadToken
        status == 429 -> Verdict.Retry((reset ?: wait(attempts + 1)).coerceIn(30, 21_600))
        status == 0 || status == 408 || status >= 500 -> Verdict.Retry(wait(attempts + 1))
        // Any other refusal is about the batch itself; sending it again cannot change that.
        else -> Verdict.Drop
    }

    /** ListenBrainz tokens are UUIDs: one line of a sensible length, or null. */
    fun token(raw: String): String? = raw.trim().takeIf { Regex("[A-Za-z0-9-]{16,64}").matches(it) }

    class Pass(val queue: List<Queued>, val badToken: Boolean)
    /** One pass over the queue, oldest first. It stops at the first batch that has to wait. */
    suspend fun pass(queue: List<Queued>, now: () -> Long, send: suspend (List<Queued>) -> Pair<Int, Long?>): Pass {
        var left = queue.filter { it.listenedAt * 1000 >= now() - MAX_AGE_MS }.sortedBy { it.listenedAt }
        for (turn in 0 until MAX_BATCHES) {
            val batch = left.filter { it.nextAt <= now() }.take(BATCH); if (batch.isEmpty()) break
            val (status, reset) = send(batch); val ids = batch.mapTo(HashSet()) { it.id }
            when (val v = verdict(status, reset, batch.maxOf { it.attempts })) {
                Verdict.Sent, Verdict.Drop -> left = left.filter { it.id !in ids }
                Verdict.BadToken -> return Pass(left, true)
                is Verdict.Retry -> { val at = now() + v.seconds * 1000; return Pass(left.map { if (it.id in ids) it.copy(attempts = it.attempts + 1, nextAt = at) else it }, false) }
            }
        }
        return Pass(left, false)
    }

    /** The player ends a listen at every pause. This puts the pieces of one song back together, and counts it once. */
    class Tally {
        class Count(val startedAt: Long, val heard: Double)
        private var ref: String? = null; private var startedAt = 0L; private var heard = 0.0; private var counted = false
        fun add(l: Listen): Count? {
            if (ref != l.song.ref) { ref = l.song.ref; startedAt = l.startedAt; heard = 0.0; counted = false }
            heard += l.heardSec
            val now = if (!counted && qualifies(l.song.name, l.song.artist, l.song.duration, heard)) Count(startedAt, heard).also { counted = true } else null
            if (l.exit != Exit.Paused) ref = null
            return now
        }
    }
}

/**
 * An optional copy of the listening history on the listener's own ListenBrainz profile. The phone talks to
 * api.listenbrainz.org itself; no Allegra server is involved. The token is kept locked and goes nowhere else.
 * Listens wait in `brainz.json` until they are accepted.
 */
class ListenBrainz(private val app: App) {
    /** The ListenBrainz user name, or null when not connected. */
    var name by mutableStateOf<String?>(null); private set
    /** The send switch. */
    var on by mutableStateOf(false); private set
    var problem by mutableStateOf<String?>(null); private set
    var waiting by mutableStateOf(0); private set
    /** ListenBrainz refused the token; nothing is sent until a new one is pasted. */
    var needsToken by mutableStateOf(false); private set
    var busy by mutableStateOf(false); private set

    private val box = app.getSharedPreferences("brainz", Context.MODE_PRIVATE)
    private val disk = Dispatchers.IO.limitedParallelism(1)
    private var queue = emptyList<Queued>()
    private var secret: String? = null
    private var lastId = 0L
    /** Moves on at disconnect, so a send already under way cannot bring anything back. */
    private var link = 0
    private val tally = Scrobble.Tally()
    private val sending = Mutex()
    private var later: Job? = null
    private val ready: Job = app.scope.launch {
        val (token, saved) = withContext(disk) { open() to app.files.read(FILE)?.optJSONArray("queue").objects().map(Queued::of) }
        secret = token; queue = saved; lastId = saved.maxOfOrNull { it.id } ?: 0; waiting = saved.size
        name = box.getString("name", null); on = box.getBoolean("on", false)
        // A token the phone's key can no longer open has to be pasted again.
        needsToken = box.getBoolean("needsToken", false) || name != null && token == null
    }

    init { flush() }

    suspend fun connect(token: String) {
        ready.join(); if (busy) return
        val clean = Scrobble.token(token)
        if (clean == null) { problem = "That doesn’t look like a ListenBrainz token. Copy it from your ListenBrainz settings page."; return }
        busy = true; problem = null
        try {
            val answer = call("validate-token", clean, null)
            val o = runCatching { JSONObject(answer.text) }.getOrNull(); val user = if (o?.optBoolean("valid") == true) o.text("user_name") else null
            if (answer.status == 0 || answer.status == 429 || answer.status >= 500) problem = "Couldn’t reach ListenBrainz. Check your connection and try again."
            else if (user == null) problem = "ListenBrainz didn’t accept that token."
            else {
                secret = clean; withContext(disk) { seal(clean) }
                name = user; on = true; needsToken = false; queue = queue.map { it.copy(attempts = 0, nextAt = 0) }; keep(); save(); flush()
            }
        } finally { busy = false }
    }

    fun send(yes: Boolean) { if (name == null) return; on = yes; keep(); if (yes) flush() }

    /** Forgets the token and anything not yet sent. Listens already sent stay on the profile. */
    fun disconnect() {
        link++; later?.cancel()
        app.scope.launch {
            ready.join(); secret = null; name = null; on = false; needsToken = false; problem = null; queue = emptyList(); waiting = 0
            box.edit().clear().apply(); withContext(disk) { app.files.drop(FILE) }
        }
    }

    /** A finished piece of listening. Queued once it counts and sending is on. */
    fun heard(l: Listen) {
        app.scope.launch {
            ready.join()
            val count = tally.add(l) ?: return@launch
            if (name == null || !on || needsToken) return@launch
            val at = count.startedAt / 1000; val s = l.song
            if (queue.any { it.listenedAt == at && it.title == s.name && it.artist == s.artist }) return@launch
            queue = (queue + Queued(++lastId, at, s.name, s.artist, s.album, s.duration)).takeLast(Scrobble.MAX_QUEUED)
            save()
            // A short wait, so a run of skips sends one request.
            after(20_000)
        }
    }

    /** Sends what is due. Safe to call at any time. */
    fun flush() { app.scope.launch { ready.join(); run() } }

    private fun after(ms: Long) { later?.cancel(); later = app.scope.launch { delay(ms); flush() } }

    private suspend fun run() = sending.withLock {
        val token = secret
        if (token == null || name == null || !on || needsToken || queue.isEmpty()) return@withLock
        val mine = link; val before = queue
        val pass = Scrobble.pass(before, System::currentTimeMillis) { batch -> val a = call("submit-listens", token, Scrobble.body(batch, BuildConfig.VERSION_NAME)); a.status to a.reset }
        if (mine != link) return@withLock
        // Listens that arrived while sending stay.
        val asked = before.mapTo(HashSet()) { it.id }
        queue = (pass.queue + queue.filter { it.id !in asked }).takeLast(Scrobble.MAX_QUEUED); save()
        if (pass.badToken && token == secret) { needsToken = true; keep() }
        else queue.minOfOrNull { it.nextAt }?.let { after((it - System.currentTimeMillis()).coerceAtLeast(5_000)) }
    }

    private fun keep() { box.edit().putString("name", name).putBoolean("on", on).putBoolean("needsToken", needsToken).apply() }
    private fun save() {
        waiting = queue.size; val rows = queue; val mine = link
        app.scope.launch(disk) { if (mine == link) runCatching { app.files.write(FILE, JSONObject().put("queue", JSONArray().also { a -> rows.forEach { a.put(it.json()) } }).toString()) } }
    }

    private class Answer(val status: Int, val text: String, val reset: Long?)
    private suspend fun call(path: String, token: String, body: JSONObject?): Answer = try {
        runInterruptible(Dispatchers.IO) {
            val r = Request.Builder().url("$ROOT/$path").header("Authorization", "Token $token").header("Accept", "application/json").apply { if (body != null) post(body.body()) }.build()
            http.newCall(r).execute().use { Answer(it.code, it.body?.string().orEmpty(), it.header("X-RateLimit-Reset-In")?.toLongOrNull()?.takeIf { s -> s > 0 }) }
        }
    } catch (_: IOException) { Answer(0, "", null) }

    /* Locked with a key that never leaves the phone's secure hardware, as account/Account.kt does it. */
    private fun key(): SecretKey { val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        return store.getKey("brainz", null) as? SecretKey ?: KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply { init(KeyGenParameterSpec.Builder("brainz", KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build()) }.generateKey() }
    private fun seal(v: String) { val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }; box.edit().putString("token", Base64.encodeToString(c.iv + c.doFinal(v.toByteArray()), Base64.NO_WRAP)).apply() }
    private fun open(): String? = runCatching { val b = Base64.decode(box.getString("token", null) ?: return null, Base64.NO_WRAP)
        String(Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, b, 0, 12)) }.doFinal(b, 12, b.size - 12)) }.getOrNull()

    private companion object { const val ROOT = "https://api.listenbrainz.org/1"; const val FILE = "brainz.json" }
}
