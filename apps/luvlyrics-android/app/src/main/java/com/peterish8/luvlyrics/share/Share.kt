package com.peterish8.luvlyrics.share

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.peterish8.luvlyrics.App
import com.peterish8.luvlyrics.BuildConfig
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.core.objects
import com.peterish8.luvlyrics.core.text
import com.peterish8.luvlyrics.data.ApiProblem
import com.peterish8.luvlyrics.data.Playlist
import com.peterish8.luvlyrics.ui.Deck
import com.peterish8.luvlyrics.ui.Kind
import com.peterish8.luvlyrics.ui.Place
import com.peterish8.luvlyrics.ui.Sheet
import com.peterish8.luvlyrics.ui.Tab
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File

/** Sending music out and opening what comes in. */
class Share(private val app: App) {
    class Shared(val code: String, val name: String, val by: String, val cover: String?, val songs: List<Song>)

    fun song(s: Song) = app.nav.show(Sheet.Share(s.name, s.by, Links.song(s), s.ref.takeIf { it.startsWith("saavn:") || it.startsWith("yt:") }, s.art(500)))
    /** A link when the account holds the playlist, and the list of names when it does not. */
    fun playlist(p: Playlist, songs: List<Song>) {
        if (!app.account.signedIn) return text(p.name, listing(p.name, songs))
        app.scope.launch {
            try { app.sync.sync(); val o = app.api.ask("/api/libraries/${app.api.seg(p.id)}/share", body = JSONObject(), own = true) as? JSONObject
                val code = o?.text("code"); if (code == null) text(p.name, listing(p.name, songs)) else app.nav.show(Sheet.Share(p.name, "Anyone with the link can open this playlist", Links.playlist(code), "list:$code", p.cover?.ifEmpty { null } ?: songs.firstOrNull()?.art(500).orEmpty())) }
            catch (e: ApiProblem) { if (e.offline) app.say("You’re offline. Try again when you’re back.") else text(p.name, listing(p.name, songs)) }
        }
    }
    private fun listing(name: String, songs: List<Song>) = "$name\n\n" + songs.take(200).mapIndexed { i, s -> "${i + 1}. ${s.name} – ${s.by}" }.joinToString("\n")

    fun text(title: String, body: String) = send(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, title).putExtra(Intent.EXTRA_TEXT, body))
    fun copy(text: String) { app.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("LuvLyrics", text)); if (android.os.Build.VERSION.SDK_INT < 33) app.say("Copied") }
    /** The words the listener copied last. Read only when they press Paste, and Android says so. */
    fun pasted(): String = runCatching { app.getSystemService(ClipboardManager::class.java).primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(app)?.toString() }.getOrNull().orEmpty().take(20_000)
    /** A file this app made, or a song that is on this phone. */
    fun file(f: File, type: String) { val uri = FileProvider.getUriForFile(app, "${app.packageName}.files", f); send(Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).apply { clipData = ClipData.newRawUri("", uri) }) }
    private fun send(i: Intent) { runCatching { app.startActivity(Intent.createChooser(i, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.onFailure { app.say("Nothing on this phone can share that") } }

    /* ---------- opening ---------- */

    suspend fun shared(code: String): Shared { val o = app.api.ask("/api/shared/${app.api.seg(code)}") as? JSONObject ?: throw ApiProblem(404, "This playlist isn’t shared any more."); return Shared(code, o.optString("name"), o.optString("ownerName"), o.text("coverUrl"), Song.list(o.optJSONArray("songs"))) }
    suspend fun find(t: Target.OneSong): Song? = (t.ref?.let { r -> runCatching { if (r.startsWith("yt:")) com.peterish8.luvlyrics.yt.YTMusic.song(r.removePrefix("yt:")) else app.api.songs(listOf(r.removePrefix("saavn:"))).firstOrNull() }.getOrNull() }) ?:if (t.title.isEmpty()) null else app.api.search("${t.title} ${t.artist}".trim(), 5).firstOrNull()

    /** True when the link was ours. */
    fun open(url: String): Boolean {
        if ("open/import?" in url && app.spotify.back(url)) { app.nav.open(Tab.Library); app.nav.push(Place(Kind.Import, "spotify")); return true }
        val t = Links.parse(url) ?: return false; open(t); return true
    }
    fun open(t: Target) {
        val nav = app.nav
        when (t) {
            is Target.List -> { nav.open(Tab.Library); nav.push(Place(Kind.SharedPlaylist, t.code)) }
            is Target.Blend -> { nav.open(Tab.Library); nav.push(Place(Kind.BlendJoin, t.code)) }
            is Target.Room -> { nav.open(Tab.Library); nav.push(Place(Kind.LuvLink, t.code)) }
            is Target.Friend -> { nav.open(Tab.Library); nav.push(Place(Kind.Friends, t.name)) }
            is Target.Echo -> { nav.open(Tab.Library); nav.push(Place(Kind.Echo, t.code)) }
            is Target.OneSong -> app.scope.launch { try { val s = find(t); if (s == null) app.say("This song isn’t in the catalog any more") else { app.player.play(s, "Shared with you"); nav.deck(Deck.Player) } } catch (e: ApiProblem) { app.say(e.text) } }
            is Target.Play -> app.scope.launch {
                val s = runCatching { app.api.search(t.query, 5) }.getOrNull()?.firstOrNull()
                // Nothing by that name, or no network: Search takes the words over and says what it can.
                if (s == null) { nav.open(Tab.Search); app.search.run(t.query) } else { app.player.play(s, "From a link"); nav.deck(if (t.words) Deck.Lyrics else Deck.Player) }
            }
            is Target.Player -> { val s = app.player.song
                when { t.side == "together" -> nav.push(Place(Kind.LuvLink)); s == null -> app.say("Play a song first, then this link opens its player")
                    t.side == "lyrics" -> nav.deck(Deck.Lyrics); t.side == "queue" -> nav.deck(Deck.Queue)
                    else -> { nav.deck(Deck.Player); when (t.side) { "menu" -> nav.show(Sheet.SongMenu(s)); "timer" -> nav.show(Sheet.Sleep); "devices" -> nav.show(Sheet.Devices) } } } }
            is Target.Open -> when (t.place) { "search" -> nav.open(Tab.Search); "luvs" -> nav.open(Tab.Luvs); "stream" -> nav.open(Tab.Stream); "library", "playlists" -> nav.open(Tab.Library)
                "blends" -> { nav.open(Tab.Library); nav.push(Place(Kind.Blends)) }; "import" -> { nav.open(Tab.Library); nav.push(Place(Kind.Import)) }; "settings" -> { nav.open(Tab.Stream); nav.push(Place(Kind.Settings)) }
                // Only in a build that talks to the test server: a page that cannot be drawn, to see on a phone that the app outlives it.
                "trip" -> if (BuildConfig.API_URL.startsWith("http://")) Song("saavn:trip", "Tripped", "Nobody").let { nav.push(Place(Kind.Mix, "", "Broken", listOf(it, it))) } }
        }
    }
}
