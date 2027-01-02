package com.peterish8.luvlyrics.ui

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.core.json
import com.peterish8.luvlyrics.restore.Spot
import org.json.JSONObject

/** The places that keep their own pages. Three are in the bar; Luvs is reached from More. */
enum class Tab(val label: String) { Stream("Stream"), Search("Search"), Luvs("Luvs"), Library("Library"); companion object { val bar = listOf(Stream, Search, Library) } }

/** Pages that open inside a tab. The bar and the mini player stay. */
enum class Kind { Artist, Album, Releases, Playlist, Liked, Downloads, Phone, Hidden, Mix, QuickPicks, Profile, Settings, Privacy, Stats, StatsTop, Import, SharedPlaylist, Blends, Blend, BlendJoin, LuvLink, Scan, LyricsEditor, Updates, WorldCup, Echo, Brainz, About, Records, Friends, Nearby }

/**
 * How long a page waits for somebody who went to another tab. Within that time they were only looking something up and find it
 * as they left it; after it they have moved on, and the tab shows its first page again. What is done once and left is let go
 * soonest, music somebody was browsing stays longer, and something half made is never thrown away.
 */
enum class Stay(val ms: Long) {
    /** Done the moment it is left: the camera. */
    Once(-1),
    /** Opened for one thing: a setting, a look at friends, an invitation. */
    Glance(20_000),
    /** Read for a while: what was listened to, a blend. */
    Read(2 * 60_000L),
    /** Music: a comparison with another album, a search and back. */
    Browse(5 * 60_000L),
    /** A game or a shelf somebody is in the middle of. */
    Play(30 * 60_000L),
    /** Typed by the listener. */
    Work(Long.MAX_VALUE);
    companion object {
        /** Without an else, so a new page cannot be added without deciding this. */
        fun of(kind: Kind) = when (kind) {
            Kind.Scan -> Once
            Kind.Settings, Kind.Privacy, Kind.About, Kind.Updates, Kind.Brainz, Kind.Profile, Kind.Friends, Kind.Nearby, Kind.LuvLink, Kind.Echo, Kind.BlendJoin, Kind.Import -> Glance
            Kind.Stats, Kind.StatsTop, Kind.Blends, Kind.Blend -> Read
            Kind.Artist, Kind.Album, Kind.Releases, Kind.Playlist, Kind.SharedPlaylist, Kind.Liked, Kind.Mix, Kind.QuickPicks, Kind.Downloads, Kind.Phone, Kind.Hidden -> Browse
            Kind.WorldCup, Kind.Records -> Play
            Kind.LyricsEditor -> Work
        }
    }
}

/** One page on a stack. [key] names it, so its scroll position and its motion belong to it and to nothing else. */
data class Place(val kind: Kind, val arg: String = "", val title: String = "", val songs: List<Song> = emptyList()) {
    val key get() = if (kind == Kind.Mix && arg.isEmpty()) "Mix:=$title" else "${kind.name}:$arg"
    fun json(): JSONObject = JSONObject().put("kind", kind.name).put("arg", arg).put("title", title).also { if (songs.isNotEmpty()) it.put("songs", songs.take(50).json()) }
    companion object {
        fun of(o: JSONObject): Place? = Kind.entries.firstOrNull { it.name == o.optString("kind") }?.takeIf { it != Kind.Scan }?.let { Place(it, o.optString("arg"), o.optString("title"), Song.restoreList(o.optJSONArray("songs"))) }
    }
}

/** What the player shows over everything. */
enum class Deck { Closed, Player, Lyrics, Queue }

/**
 * Where the listener is. Every tab keeps its own stack, so leaving one and coming back returns to the same page and row.
 * Back undoes one thing at a time: a sheet, the player, a page, then the tab. A tab that was left for longer than its open page
 * is worth keeping has let go of it, see [Stay].
 */
class Nav(private val clock: () -> Long = android.os.SystemClock::elapsedRealtime) {
    var tab by mutableStateOf(Tab.Stream); private set
    private val stacks: Map<Tab, SnapshotStateList<Place>> = Tab.entries.associateWith { mutableStateListOf() }
    var deck by mutableStateOf(Deck.Closed); private set
    var sheet by mutableStateOf<Sheet?>(null); private set
    /** +1 when the last move went deeper, -1 when it came back, 0 for a change of tab. The page motion reads it. */
    var direction by mutableStateOf(0); private set
    /** The listener has moved since the start, so a late restore must not move them again. */
    var moved = false; private set
    private val lists = HashMap<String, LazyListState>()
    private val spots = HashMap<String, Spot>()

    /** The place the bar shows: the open one, or for Luvs the one it was opened from. */
    var lit by mutableStateOf(Tab.Stream); private set
    private fun go(t: Tab) { if (t != tab) { leftAt[tab] = clock(); leftAt.remove(t)?.let { tidy(t, clock() - it) } }; tab = t; if (t != Tab.Luvs) lit = t }
    /** When each tab that is not open was left. */
    private val leftAt = HashMap<Tab, Long>()
    /** Something on this page is still going on, so it waits however long it takes: a room, an import. */
    var busy: (Place) -> Boolean = { false }
    /** A tab is opened again after this many milliseconds. What it keeps outside its pages can be tidied too. */
    var onReturn: (Tab, Long) -> Unit = { _, _ -> }
    /** From the top down, so a page that is worth keeping keeps the way back that lies under it. */
    private fun tidy(t: Tab, away: Long) {
        val s = stacks.getValue(t)
        while (s.isNotEmpty()) { val p = s.last(); if (away <= Stay.of(p.kind).ms || choosing == "${t.name}/${p.key}" || busy(p)) break; forget(p, t); s.removeAt(s.lastIndex) }
        onReturn(t, away)
    }
    /** The page each travelling picture belongs to, and which copy of the picture was touched. */
    val lifted = androidx.compose.runtime.mutableStateMapOf<String, Lifted>()
    /** The address is kept too, so a page can show what was touched before its own answer arrives. */
    class Lifted(val id: String, val art: String)

    /** How often the open tab was tapped again while it was on its first page. A page with lists of its own watches it. */
    var again by androidx.compose.runtime.mutableIntStateOf(0)

    /** The page on which songs are being picked, by its [key]. */
    var choosing by mutableStateOf<String?>(null)

    val stack: List<Place> get() = stacks.getValue(tab)
    val top: Place? get() = stack.lastOrNull()
    val key: String get() = "${tab.name}/${top?.key ?: "root"}"

    /** Goes to a tab; to its first page if it is the open one. */
    fun open(t: Tab) {
        moved = true; deck = Deck.Closed; sheet = null; left = null
        if (t != tab) { errand = null; direction = 0; go(t); return }
        val s = stacks.getValue(t); if (s.isEmpty()) return
        direction = -1; s.forEach { forget(it) }; s.clear()
    }
    /** The page a tap on its tab has just sent to its top. */
    private var risen: String? = null
    /**
     * A tab is tapped in the bar. Tapping the open one goes to the top of its page, and from there one page back. A second tap while
     * the page is still on its way up goes back too. Returns true when the page is to go to its top.
     */
    fun tap(t: Tab): Boolean {
        val s = stacks.getValue(t); if (t != tab) { open(t); return false }
        moved = true; deck = Deck.Closed; sheet = null; left = null; if (s.isEmpty()) return true
        val at = list(); val low = at.firstVisibleItemIndex > 0 || at.firstVisibleItemScrollOffset > 0
        if (low && !(risen == key && at.isScrollInProgress)) { risen = key; return true }
        risen = null; direction = -1; forget(s.last()); s.removeAt(s.lastIndex); return false
    }
    fun push(p: Place) { val from = deck; moved = true; sheet = null; deck = Deck.Closed; if (top?.key == p.key) return; direction = 1; stacks.getValue(tab).add(p); if (from != Deck.Closed) left = key to from }
    fun show(s: Sheet?) { sheet = s }
    /** The player shows its words and its queue beside the song, so they are not places of their own that back would leave. */
    var beside = false
    fun deck(d: Deck) { moved = true; deck = d; left = null }
    /** The page that was opened out of the player, and what the player showed. Back from that page returns there, unless the player was used again since. */
    private var left: Pair<String, Deck>? = null
    /** The place that sent the listener to Search to look through it. Back from the field returns there. */
    var errand: Tab? = null

    /** How far a finger has pulled "back" while something lies over the page, 0 to 1. The side bar and the cards lean with it and return if it is let go. */
    var backing by androidx.compose.runtime.mutableFloatStateOf(0f)
    val canGoBack get() = sheet != null || deck != Deck.Closed || stack.isNotEmpty() || tab != Tab.Stream
    fun back() {
        moved = true
        when {
            sheet != null -> sheet = null
            !beside && (deck == Deck.Lyrics || deck == Deck.Queue) -> deck = Deck.Player
            deck != Deck.Closed -> deck = Deck.Closed
            stack.isNotEmpty() -> { val to = left?.takeIf { it.first == key }; direction = -1; stacks.getValue(tab).run { forget(last()); removeAt(lastIndex) }; if (to != null) deck(to.second) }
            else -> { direction = 0; go(if (tab == Tab.Luvs) lit else Tab.Stream) }
        }
    }

    /** The list of the page called [key]. It starts where it was left, on this launch or the last one. */
    fun list(key: String = this.key): LazyListState = lists.getOrPut(key) { spots[key].let { LazyListState(it?.index ?: 0, it?.offset ?: 0) } }
    /** The row that was on top when the app closed. The page finds it again if the list has changed since. */
    fun anchor(key: String = this.key): Spot? = spots.remove(key)
    private fun forget(p: Place, t: Tab = tab) { val k = "${t.name}/${p.key}"; lists.remove(k); spots.remove(k) }

    fun stacks(): Map<Tab, List<Place>> = stacks.mapValues { it.value.toList() }
    fun spots(): Map<String, Spot> {
        val live = Tab.entries.flatMap { t -> listOf("${t.name}/root") + stacks.getValue(t).map { "${t.name}/${it.key}" } }.toSet()
        val now = lists.filterKeys { it.substringBefore('#') in live }.mapValues { (_, l) -> Spot(l.layoutInfo.visibleItemsInfo.firstOrNull { it.index == l.firstVisibleItemIndex }?.key as? String, l.firstVisibleItemIndex, l.firstVisibleItemScrollOffset) }
        return spots.filterKeys { it.substringBefore('#') in live } + now
    }
    /** [ago] is how long the app was closed. The tabs behind the open one have been waiting for all of it. */
    fun restore(tab: Tab, stacks: Map<Tab, List<Place>>, spots: Map<String, Spot>, deck: Deck, ago: Long = 0) {
        if (moved) return
        go(tab); stacks.forEach { (t, p) -> this.stacks.getValue(t).apply { clear(); addAll(p) } }; this.spots.putAll(spots); this.deck = deck
        Tab.entries.forEach { if (it != tab) leftAt[it] = clock() - ago.coerceAtLeast(0) }
    }
    /** A list is moving under a finger or on its own. */
    val moving get() = lists.values.any { it.isScrollInProgress }
    /** Counts the listeners: the kept pages of one are never shown to the next. */
    var era by androidx.compose.runtime.mutableIntStateOf(0); private set
    /** Another listener signed in or out. */
    fun reset() { era++; Tab.entries.forEach { stacks.getValue(it).clear() }; lists.clear(); spots.clear(); deck = Deck.Closed; sheet = null; go(Tab.Stream); leftAt.clear(); lifted.clear(); direction = 0 }
}

/** A sheet that rises from the bottom. One at a time. */
sealed interface Sheet {
    /** Everything that can be done with a song. [playlist] is the list it was opened from, [place] its place in the queue, [recent] says it stands under "recently played". */
    data class SongMenu(val song: Song, val playlist: String? = null, val place: String? = null, val recent: Boolean = false) : Sheet
    /** Everything that can be done with a whole list: an album, a mix, the likes, an artist. [part] when [songs] are only those the listener has of it. */
    data class ListMenu(val title: String, val under: String, val art: String, val songs: List<Song>, val to: Place, val part: Boolean = false) : Sheet
    data class SaveTo(val songs: List<Song>) : Sheet
    data class NewPlaylist(val then: List<Song> = emptyList()) : Sheet
    data class PlaylistMenu(val id: String) : Sheet
    data class RenamePlaylist(val id: String, val name: String) : Sheet
    data class EditSong(val song: Song) : Sheet
    data class Details(val song: Song) : Sheet
    data class Ask(val title: String, val text: String, val yes: String, val run: () -> Unit) : Sheet
    /** What More opens. It rests on the bar, see MoreCard. */
    data object Create : Sheet
    /** The menu under the listener's picture, see MeCard. */
    data object Me : Sheet
    /** The card under the app's mark: what is new. See NewsCard. */
    data object News : Sheet
    data object Sleep : Sheet
    data object Tempo : Sheet
    data object Devices : Sheet
    /** Playing on the listener's own devices at once, see BothSheet. */
    data object Both : Sheet
    /** Everything that changes what plays next. */
    data object QueueOptions : Sheet
    data object Voice : Sheet
    data object SignIn : Sheet
    /** How a guest's library joins the account they signed in to. */
    data object Join : Sheet
    /** A password for the backup at [uri]. */
    data class Seal(val uri: android.net.Uri, val making: Boolean) : Sheet
    /** [take] gets the words that were picked; without it they are put in place at once. */
    data class LyricsChoices(val song: Song, val take: ((org.json.JSONObject) -> Unit)? = null) : Sheet
    /** Lines of a song as a picture on its light, to look at and send. */
    data class Picture(val song: Song, val lines: List<String>) : Sheet
    /** [code] is what a scannable code would carry: "saavn:<id>", "list:<code>", or null when there is none. [art] lights it. */
    data class Share(val title: String, val text: String, val link: String, val code: String? = null, val art: String = "") : Sheet
    /** The songs to put in the playlist [id], from the library and the catalog. */
    data class AddSongs(val id: String) : Sheet
    data class SortBy(val options: List<com.peterish8.luvlyrics.data.Order>, val current: com.peterish8.luvlyrics.data.Order, val pick: (com.peterish8.luvlyrics.data.Order) -> Unit) : Sheet
    data class CoverPick(val song: Song) : Sheet
    /** What the player can do besides playing. */
    data object Tools : Sheet
    data class Versions(val song: Song) : Sheet
    data class DeleteSong(val song: Song) : Sheet
    /** One line of a pasted list: pick another match, or search it again. */
    data class ListRow(val index: Int) : Sheet
    data object ListSave : Sheet
    /** Remove, block or report one person, or the moment they left. */
    data class PalMenu(val name: String, val moment: String? = null) : Sheet
    /** One friend, over the page they were touched on. [from] is where their face stood. See PalHost. */
    data class Pal(val name: String, val from: androidx.compose.ui.geometry.Rect? = null) : Sheet
    data class LeaveMoment(val song: Song, val second: Float, val line: String?) : Sheet
    data class SongBack(val moment: String) : Sheet
    /** The Library's other places: downloads, this phone's files, hidden songs. */
    data object LibraryMore : Sheet
}
