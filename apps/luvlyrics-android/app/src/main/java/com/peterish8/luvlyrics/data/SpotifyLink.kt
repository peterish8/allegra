package com.peterish8.luvlyrics.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.peterish8.luvlyrics.core.countOf
import com.peterish8.luvlyrics.core.objects
import com.peterish8.luvlyrics.core.text
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.json.JSONObject

/**
 * The Spotify connection held by the Allegra account. The server reads Spotify and fills the account's library; the phone asks
 * for one bounded step at a time. A transfer belongs to the app, so leaving the page does not stop it.
 */
class SpotifyLink(private val context: Context, private val scope: CoroutineScope, private val api: Api, private val who: () -> String, private val onLanded: () -> Unit) {
    data class Source(val id: String, val name: String, val total: Int, val totalUnknown: Boolean, val image: String?, val liked: Boolean, val needsReconnect: Boolean)
    enum class State { Waiting, Syncing, Done, Failed }
    data class Run(val state: State, val added: Int = 0, val skipped: Int = 0, val review: Int = 0, val message: String = "")
    class Status(val configured: Boolean, val connected: Boolean, val daily: Boolean, val synced: Map<String, Long>)

    var status by mutableStateOf<Status?>(null); private set
    var sources by mutableStateOf<List<Source>>(emptyList()); private set
    var selected by mutableStateOf<Set<String>>(emptySet()); private set
    var runs by mutableStateOf<Map<String, Run>>(emptyMap()); private set
    var syncing by mutableStateOf(false); private set
    var busy by mutableStateOf(false); private set
    var message by mutableStateOf<String?>(null); private set
    var needsReconnect by mutableStateOf(false); private set
    private var owner: String? = null
    private var job: Job? = null
    /** What Spotify's answer said, kept until the refresh that follows has finished. */
    private var answer: String? = null

    /** Another account starts from nothing. */
    fun look() {
        val now = who(); if (now == owner) return
        job?.cancel(); owner = now; status = null; sources = emptyList(); selected = emptySet(); runs = emptyMap(); syncing = false; busy = false; message = null; needsReconnect = false; answer = null
    }

    fun refresh() { look(); if (owner.isNullOrEmpty() || busy) return; act { load() } }

    private suspend fun load() {
        val mine = who(); val s = get("/api/spotify/status"); if (mine != who()) return
        val now = Status(s.optBoolean("configured"), s.optBoolean("connected"), s.optBoolean("dailyEnabled"), s.optJSONArray("playlists").objects().associate { it.optString("id") to it.optLong("lastSyncedAt") })
        status = now; answer?.let { message = it; answer = null }
        if (!now.connected) { sources = emptyList(); selected = emptySet(); return }
        val rows = get("/api/spotify/playlists").optJSONArray("playlists").objects().map {
            Source(it.optString("id"), it.optString("name"), it.optInt("total"), it.optBoolean("totalUnknown"), it.text("imageUrl"), it.optString("kind") == "liked", it.optBoolean("needsReconnect"))
        }
        if (mine != who()) return
        sources = rows
        val available = rows.filterNot { it.needsReconnect }.mapTo(HashSet()) { it.id }
        // Everything is ticked by default, so bringing it all over is one tap; a tick that was removed stays removed.
        if (!syncing) selected = selected.filterTo(HashSet()) { it in available }.ifEmpty { available }
    }

    fun connect() {
        if (syncing || busy) return
        act {
            val url = post("/api/spotify/connect", JSONObject().put("returnTo", "mobile")).optString("url")
            if (!url.startsWith("https://")) throw ApiProblem(0, "Spotify could not be opened. Try again.")
            needsReconnect = false
            runCatching { CustomTabsIntent.Builder().setShowTitle(true).build().apply { intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }.launchUrl(context, Uri.parse(url)) }
                .onFailure { throw ApiProblem(0, "There is no browser to open Spotify with") }
        }
    }

    /** The server's way back into the app: …://open/import?spotify=connected, cancelled or failed. */
    fun back(url: String): Boolean {
        val query = url.substringAfter('?', "").substringBefore('#').split('&').associate { it.substringBefore('=') to it.substringAfter('=', "") }
        val outcome = query["spotify"] ?: return false
        look()
        answer = when (outcome) { "cancelled" -> "Spotify connection was cancelled."; "failed" -> failure(query["reason"]); else -> null }
        message = answer; if (!busy) refresh()
        return true
    }
    private fun failure(reason: String?) = when (reason) {
        "not_allowed" -> "Spotify didn’t let this account connect yet: the app can only connect a few invited Spotify accounts. Import a Spotify data download or a CSV instead."
        "expired" -> "That Spotify sign-in link had already been used or expired. Try connecting again."
        "unavailable" -> "Spotify is busy right now. Try connecting again in a minute."
        else -> "Spotify connection failed. Try connecting again."
    }

    fun toggle(id: String) { if (syncing) return; selected = if (id in selected) selected - id else selected + id; runs = runs - id }
    fun toggleAll() {
        if (syncing) return
        val all = sources.filterNot { it.needsReconnect }.mapTo(HashSet()) { it.id }
        selected = if (selected.containsAll(all)) emptySet() else all; runs = emptyMap()
    }

    fun transfer() {
        val picked = if (selected.isEmpty()) sources.filterNot { it.needsReconnect }.mapTo(HashSet()) { it.id } else selected
        if (picked.isNotEmpty()) selected = picked
        val queue = sources.filter { it.id in picked }; if (syncing || queue.isEmpty()) return
        syncing = true; message = null; needsReconnect = false; runs = queue.associate { it.id to Run(State.Waiting) }
        job = scope.launch {
            var added = 0; var review = 0; var finished = 0
            for (source in queue) {
                runs = runs + (source.id to Run(State.Syncing))
                try {
                    var run = Run(State.Syncing); var steps = 0
                    while (run.state != State.Done && steps++ < MOST_STEPS) {
                        val s = post("/api/spotify/sync", JSONObject().put("playlistId", source.id))
                        if (!s.has("complete")) throw ApiProblem(0, "Spotify didn’t answer properly. Try again.")
                        run = Run(if (s.optBoolean("complete")) State.Done else State.Syncing, s.optInt("added"), s.optInt("skipped"), s.optInt("reviewNeeded")); runs = runs + (source.id to run)
                        if (run.added > 0) onLanded()
                    }
                    if (run.state == State.Done) { added += run.added; review += run.review; finished++ } else runs = runs + (source.id to run.copy(state = State.Failed, message = "Still going. Transfer again to finish it."))
                } catch (e: ApiProblem) {
                    // A refused connection or a slow-down stops the run; anything else stays on its own row.
                    if (e.code == 401 || e.code == 429) { needsReconnect = e.code == 401; message = words(e); runs = runs + (source.id to Run(State.Failed, message = "Stopped here")); runs = runs.filterValues { it.state != State.Waiting }; break }
                    runs = runs + (source.id to Run(State.Failed, message = words(e)))
                }
            }
            if (message == null) message = if (finished == 0) "Nothing transferred. Check the rows and try again."
                else "${countOf(added, "song")} added from ${countOf(finished, "source")}." + if (review > 0) " $review had no exact match and were left out; the next transfer tries them again." else ""
            syncing = false; onLanded()
            try { load() } catch (_: ApiProblem) { }
        }
    }
    fun pause() {
        if (!syncing) return
        job?.cancel(); syncing = false; runs = runs.filterValues { it.state == State.Done || it.state == State.Failed }
        message = "Paused. Songs already added stay saved; transfer again to carry on."; onLanded()
    }

    fun daily(on: Boolean) = act {
        val s = status ?: return@act
        val set = api.ask("/api/spotify/settings", body = JSONObject().put("dailyEnabled", on), own = true, method = "PATCH") as? JSONObject
        if (set?.optBoolean("dailyEnabled", !on) != on) throw ApiProblem(0, "That setting didn’t save. Try again.")
        status = Status(s.configured, s.connected, on, s.synced)
    }
    fun disconnect() = act {
        api.ask("/api/spotify/disconnect", own = true, method = "POST")
        job?.cancel(); syncing = false; runs = emptyMap(); sources = emptyList(); selected = emptySet()
        status = status?.let { Status(it.configured, false, false, emptyMap()) }
        message = "Spotify is disconnected. Your playlists and likes stay."
    }

    private suspend fun get(path: String) = api.ask(path, own = true) as? JSONObject ?: throw ApiProblem(0, "Spotify didn’t answer. Try again.")
    private suspend fun post(path: String, body: JSONObject) = api.ask(path, body = body, own = true) as? JSONObject ?: JSONObject()
    private fun words(e: ApiProblem) = when (e.code) { 401 -> "Your Spotify connection needs attention. Reconnect to continue."; 429 -> "Spotify asked us to slow down. Try again in a moment."; else -> e.text }
    private fun act(run: suspend () -> Unit) {
        busy = true; message = null
        scope.launch {
            try { run() } catch (e: ApiProblem) { message = words(e); if (e.code == 401) needsReconnect = true } finally { busy = false }
        }
    }

    private companion object { const val MOST_STEPS = 100 }
}
