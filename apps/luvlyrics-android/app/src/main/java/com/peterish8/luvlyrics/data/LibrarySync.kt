package com.peterish8.luvlyrics.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.core.objects
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject

/** One page of the account's changes. */
class LibraryPage(val rev: Long, val changes: List<JSONObject>, val more: Boolean, val resync: Boolean)

/**
 * Keeps the phone and the account in step: sends what is waiting, then asks what changed. It never throws at a caller; a round
 * that fails is tried again later. The rules are in [SyncPlan].
 */
class LibrarySync(private val scope: CoroutineScope, private val api: Api, private val library: Library, private val user: () -> String) {
    private val lock = Mutex()
    private val work = CoroutineScope(scope.coroutineContext + SupervisorJob(scope.coroutineContext.job))
    private var soon: Job? = null; private var again: Job? = null; private var failures = 0

    var syncing by mutableStateOf(false); private set
    var syncedAt by mutableStateOf<Long?>(null); private set
    var pending by mutableIntStateOf(0); private set
    /** False until this account's library has arrived once, so an empty page can say it is still loading. */
    var arrived by mutableStateOf(false); private set
    var problem by mutableStateOf<String?>(null); private set

    /** After a change here. A burst of edits goes out together. */
    fun changed() { soon?.cancel(); soon = work.launch { delay(1_500); sync() } }
    fun kick() { work.launch { sync() } }
    /** Signing out: every round ends before the rows are dropped, so none can write them back. */
    suspend fun stop() { work.coroutineContext.job.children.toList().forEach { it.cancelAndJoin() }; failures = 0; syncedAt = null; pending = 0; arrived = false; problem = null }

    suspend fun sync(): Unit = lock.withLock {
        val who = user(); if (who.isEmpty()) return@withLock
        syncing = true
        try {
            if (library.revision(who) > 0) arrived = true
            val ok = try { send(who) && pull(who) } catch (e: CancellationException) { throw e } catch (e: Exception) { problem = plain(e); false }
            pending = library.waiting(who).size; again?.cancel()
            if (ok) { failures = 0; syncedAt = System.currentTimeMillis(); problem = null; arrived = true }
            else { val wait = SyncPlan.backoffMs(failures++); again = work.launch { delay(wait); again = null; sync() } }
        } finally { syncing = false }
    }

    /** A refused batch is sent one change at a time, so one bad change costs nothing else. */
    private suspend fun send(who: String): Boolean {
        while (true) {
            val batch = library.waiting(who); if (batch.isEmpty()) return true
            val refused = post(batch.map { it.body }); if (refused == null) { library.sent(batch.map { it.opId }); continue }
            if (SyncPlan.pushVerdict(refused) == SyncPlan.Push.Retry) return false
            for (row in batch) { val code = post(listOf(row.body)); if (code != null && SyncPlan.pushVerdict(code) == SyncPlan.Push.Retry) return false; library.sent(listOf(row.opId)) }
        }
    }
    private suspend fun post(ops: List<String>): Int? = try { api.ask("/api/me/library/ops", body = JSONObject().put("ops", JSONArray(ops.map(::JSONObject))).put("sentAt", System.currentTimeMillis()), own = true); null } catch (e: ApiProblem) { e.code }

    /** Every page is gathered first and applied together: a playlist may arrive on a later page than its songs. */
    private suspend fun pull(who: String): Boolean {
        val first = page(library.revision(who), false); if (first.resync) return all(who, first)
        val (rows, rev) = SyncPlan.drain(first, PAGES) { at -> page(at, false).also { if (it.resync) return all(who, it) } } ?: return false
        if (rows.isNotEmpty()) library.apply(who, rows, describe(rows), false, rev)
        return true
    }
    /** Our place in the feed is too old: the whole library replaces the account's rows in one go. */
    private suspend fun all(who: String, first: LibraryPage): Boolean {
        val (rows, rev) = SyncPlan.drain(first, PAGES) { page(it, true) } ?: return false
        library.apply(who, rows, describe(rows), true, rev); return true
    }
    private suspend fun page(since: Long, resync: Boolean): LibraryPage {
        val o = api.ask("/api/me/library/changes", mapOf("since" to "$since", "limit" to "500", "resync" to if (resync) "true" else null), own = true) as? JSONObject ?: JSONObject()
        return LibraryPage(o.optLong("rev", since), o.optJSONArray("changes").objects(), o.optBoolean("more"), o.optBoolean("resync"))
    }
    /** Songs a row only names are looked up. One the catalog refuses must not stop the rest. */
    private suspend fun describe(rows: List<JSONObject>): Map<String, Song> = SyncPlan.missingRefs(rows).chunked(40).flatMap { refs ->
        try { api.songs(refs) } catch (e: ApiProblem) { if (SyncPlan.pushVerdict(e.code) == SyncPlan.Push.Drop || e.code == 404) emptyList() else throw e }
    }.associateBy { it.ref }

    private fun plain(e: Exception) = when {
        e is ApiProblem && e.offline -> "You’re offline. Changes will sync when you’re back."
        e is ApiProblem && e.code == 401 -> "Sign in again to sync your library."
        e is ApiProblem -> e.text
        else -> "Sync didn’t finish. Trying again soon."
    }
    private companion object { const val PAGES = 200 }
}
