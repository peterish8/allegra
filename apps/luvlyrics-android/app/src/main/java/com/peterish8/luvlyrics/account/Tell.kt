package com.peterish8.luvlyrics.account

import com.peterish8.luvlyrics.core.Exit
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.data.Api
import com.peterish8.luvlyrics.data.ApiProblem
import com.peterish8.luvlyrics.play.Listen
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.time.Instant

/* What the account learns from this phone. Songs only this phone has are never named, and a guest tells nothing. */

private val line = CoroutineScope(SupervisorJob() + Dispatchers.IO)
private fun about(s: Song) = JSONObject().put("songRef", s.ref).put("song", s.snapshot()).apply { if (s.ref.startsWith("saavn:")) put("songId", s.apiId) }

/** Five seconds in, a song is in Recently played on every device. */
fun Account.heard(api: Api, s: Song, at: Long) { if (!s.onPhone) tell { api.ask("/api/me/recently-played", body = about(s).put("playDuration", 5).put("playedAt", Instant.ofEpochMilli(at).toString()), own = true) } }

/** How a listen ended. A failure says nothing about taste, so it is not sent. */
fun Account.listened(api: Api, l: Listen) {
    if (l.song.onPhone || l.heardSec < 5 || l.exit == Exit.Lost) return
    tell { api.ask("/api/me/taste/signal", body = about(l.song).put("seconds", l.heardSec).put("playedAt", Instant.ofEpochMilli(l.startedAt).toString()).put("exit", l.exit.word).put("exitPositionSec", l.positionSec), own = true) }
}

/** Tried for a few minutes. The start time makes a repeat harmless, and a change of listener drops it. */
private fun Account.tell(send: suspend () -> Unit) {
    val who = owner; if (who.isEmpty()) return
    line.launch { for (wait in listOf(0L, 5_000L, 30_000L, 120_000L)) { delay(wait); if (owner != who) return@launch; try { send(); return@launch } catch (e: ApiProblem) { if (e.code in 400..499 && e.code != 401 && e.code != 429) return@launch } } }
}
