package com.peterish8.luvlyrics

import android.app.Application
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.core.content.res.ResourcesCompat
import androidx.work.Configuration
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import coil3.svg.SvgDecoder
import com.peterish8.luvlyrics.account.Account
import com.peterish8.luvlyrics.account.heard
import com.peterish8.luvlyrics.account.listened
import com.peterish8.luvlyrics.brainz.ListenBrainz
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.core.json
import com.peterish8.luvlyrics.core.objects
import com.peterish8.luvlyrics.data.Api
import com.peterish8.luvlyrics.data.Backup
import com.peterish8.luvlyrics.data.CoverFill
import com.peterish8.luvlyrics.data.Db
import com.peterish8.luvlyrics.data.Discover
import com.peterish8.luvlyrics.data.Downloads
import com.peterish8.luvlyrics.data.Folder
import com.peterish8.luvlyrics.data.Join
import com.peterish8.luvlyrics.data.Library
import com.peterish8.luvlyrics.data.LibrarySync
import com.peterish8.luvlyrics.data.Settings
import com.peterish8.luvlyrics.data.OwnShelves
import com.peterish8.luvlyrics.data.WordsStore
import com.peterish8.luvlyrics.data.http
import com.peterish8.luvlyrics.data.Importer
import com.peterish8.luvlyrics.data.Made
import com.peterish8.luvlyrics.data.Net
import com.peterish8.luvlyrics.data.OldApp
import com.peterish8.luvlyrics.data.SpotifyLink
import com.peterish8.luvlyrics.canvas.CanvasStore
import com.peterish8.luvlyrics.echo.EchoRoom
import com.peterish8.luvlyrics.echo.EchoSeat
import com.peterish8.luvlyrics.echo.Role
import com.peterish8.luvlyrics.live.Connect
import com.peterish8.luvlyrics.live.LinkRoom
import com.peterish8.luvlyrics.live.Live
import com.peterish8.luvlyrics.luvs.LuvsFeed
import com.peterish8.luvlyrics.play.Autoplay
import com.peterish8.luvlyrics.play.Link
import com.peterish8.luvlyrics.play.PlayService
import com.peterish8.luvlyrics.play.Player
import com.peterish8.luvlyrics.restore.SafeFiles
import com.peterish8.luvlyrics.restore.Snapshot
import com.peterish8.luvlyrics.restore.SnapshotStore
import com.peterish8.luvlyrics.search.Scope
import com.peterish8.luvlyrics.search.SearchSession
import com.peterish8.luvlyrics.search.SearchSource
import com.peterish8.luvlyrics.share.Share
import com.peterish8.luvlyrics.social.BlendShelf
import com.peterish8.luvlyrics.social.Blends
import com.peterish8.luvlyrics.taste.TasteStore
import com.peterish8.luvlyrics.ui.Deck
import com.peterish8.luvlyrics.ui.Glyph
import com.peterish8.luvlyrics.ui.Kind
import com.peterish8.luvlyrics.ui.Nav
import com.peterish8.luvlyrics.ui.Note
import com.peterish8.luvlyrics.ui.Sheet
import com.peterish8.luvlyrics.ui.Stay
import com.peterish8.luvlyrics.ui.Tab
import com.peterish8.luvlyrics.ui.Trouble
import com.peterish8.luvlyrics.update.Updates
import com.peterish8.luvlyrics.voice.Allegra
import com.peterish8.luvlyrics.widget.Shortcuts
import com.peterish8.luvlyrics.widget.WidgetSync
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.FutureTask

/**
 * Everything that lives as long as the app. Each part is made the first time it is needed, so opening the app costs only what
 * the first screen uses: a small file. The database, the player and the network all start after that screen is drawn.
 */
class App : Application(), SingletonImageLoader.Factory, Configuration.Provider {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val disk = Dispatchers.IO.limitedParallelism(1)
    val files by lazy { SafeFiles(filesDir) }
    val account by lazy { Account(this) }
    val api by lazy { Api { account } }
    val nav = Nav().apply {
        busy = { p -> when (p.kind) { Kind.LuvLink -> room.on; Kind.Echo -> echo.role != Role.None; Kind.Import -> importer.step !in setOf(Importer.Step.Choose, Importer.Step.Done); else -> false } }
        // An old search is let go like an old page. One that was only opened, with nothing typed, goes sooner.
        onReturn = { t, away -> if (t == Tab.Search && search.open && away > (if (search.query.isBlank()) Stay.Glance else Stay.Browse).ms) { search.close(); search.narrow(Scope.All) } }
    }
    val trouble = Trouble()
    val db by lazy { Db.open(this) }
    val library by lazy { Library(db, scope, account.owner) }
    val sync by lazy { LibrarySync(scope, api, library) { account.owner } }
    val player by lazy { Player(this, scope, files) { account.owner } }
    val live by lazy { Live(scope, BuildConfig.CONVEX_URL) { account.token(it) } }
    val connect by lazy { Connect(this) }
    /** The line Friends talks on. Tests put their own here. */
    var wire: com.peterish8.luvlyrics.social.Wire = object : com.peterish8.luvlyrics.social.Wire {
        override fun watch(path: String, args: JSONObject, got: (Any?) -> Unit) = live.watch(path, args, got)
        override suspend fun ask(path: String, args: JSONObject) = live.ask(path, args)
        override suspend fun timed(path: String, args: JSONObject, timing: (Long, Long) -> Unit) = live.ask(path, args, timing)
    }
    private val friendsBox by lazy { getSharedPreferences("friends", MODE_PRIVATE) }
    /** This account has a friend name, so knocks and what is playing are worth a line. */
    private var named by mutableStateOf(false)
    /** The listener as their friends know them. Kept on the phone, so it is there from the first frame and without a connection. */
    var self by mutableStateOf<com.peterish8.luvlyrics.social.Pal?>(null); private set
    val friends by lazy { com.peterish8.luvlyrics.social.Friends(object : com.peterish8.luvlyrics.social.Wire {
        override fun watch(path: String, args: JSONObject, got: (Any?) -> Unit) = wire.watch(path, args, got)
        override suspend fun ask(path: String, args: JSONObject) = wire.ask(path, args)
    }, { url, jpeg -> com.peterish8.luvlyrics.data.sendPicture(url, jpeg) }) { p -> self = p; named = p != null
        friendsBox.edit().putBoolean("named", p != null).putString("name", p?.name).putString("shown", p?.displayName).putString("picture", p?.picture).apply() } }
    val room by lazy { LinkRoom(this) }
    val echo by lazy { EchoRoom(this, EchoSeat(this)) }
    /** Listening with other people, so this phone's sound belongs to a room. */
    val together get() = room.on || echo.role != Role.None
    val brainz by lazy { ListenBrainz(this) }
    val taste by lazy { TasteStore(scope, api, library, settings) }
    val autoplay by lazy { Autoplay(scope, api, player, taste, settings) }
    val allegra by lazy { Allegra(this) }
    /** Music World Cups played on this phone, without an account. */
    val cups by lazy { com.peterish8.luvlyrics.social.HomeCups(scope, files, { library.owner }, { name, songs -> library.create(name, songs) }) }
    val blends by lazy { Blends(api, BlendShelf(files, scope, disk) { account.owner }) }
    val backup by lazy { Backup(this, library, settings, taste) }
    val search by lazy {
        SearchSession(scope, object : SearchSource {
            override suspend fun quick(query: String) = api.suggest(query)
            override suspend fun full(query: String) = api.search(query)
            override suspend fun albums(query: String) = api.searchAlbums(query)
        })
    }
    val settings by lazy { Settings(this).also { s -> com.peterish8.luvlyrics.data.ExtensionServer.base = { s.serverUrl }; com.peterish8.luvlyrics.data.ExtensionServer.cache = com.peterish8.luvlyrics.data.AnswerCache(java.io.File(cacheDir, "answers")) } }
    val luvs by lazy { LuvsFeed(scope, api, library, files, settings) }
    val downloads by lazy { Downloads(this, db, scope, settings) }
    val folder by lazy { Folder(this, settings) }
    private val coverFill by lazy { CoverFill(db, api::songs, { api.search(it, 5) }, downloads::picture) }
    val words by lazy { WordsStore(scope, api, db, settings) }
    val canvas by lazy { CanvasStore(scope) }
    val thrift by lazy { com.peterish8.luvlyrics.canvas.Thrift(this) }
    val share by lazy { Share(this) }
    val updates by lazy { Updates(this) }
    val oldApp by lazy { OldApp(this, library, settings) }
    val importer by lazy { Importer(this, scope, api, library, files) { account.owner } }
    val spotify by lazy { SpotifyLink(this, scope, api, { account.owner }, { sync.kick() }) }
    val discover by lazy { Discover(scope, api, library, files, { settings.languages }, taste) }
    private val snapshots by lazy { SnapshotStore(files) }

    var online by mutableStateOf(true); private set
    /** This network may cost the listener money. */
    var metered by mutableStateOf(false); private set
    /** The message above the bar. */
    var note by mutableStateOf<Note?>(null); private set
    private var notes = 0
    fun say(text: String, undo: (() -> Unit)? = null) { note = Note(++notes, text, undo) }
    /** Says that something is on its way, and how it went once it is over. */
    fun say(text: String, busy: com.peterish8.luvlyrics.ui.Busy) { note = Note(++notes, text, busy = busy) }
    /** With a picture of where something went, see [com.peterish8.luvlyrics.ui.Sight]. */
    fun say(text: String, sight: com.peterish8.luvlyrics.ui.Sight, undo: (() -> Unit)? = null) { note = Note(++notes, text, undo, sight = sight) }
    fun unsay(id: Int) { if (note?.id == id) note = null }
    /** The open tab was tapped again: its page goes to the top. On Search's first page the field opens, ready to type, or closes. */
    fun toTop() { if (nav.top == null) { if (nav.tab == Tab.Search) return if (search.open) search.close() else search.summon(); nav.again++ }; scope.launch(uiClock) { nav.list().animateScrollToItem(0) } }
    /** The clock animations started outside a page run on. The room sets it. */
    var uiClock: kotlin.coroutines.CoroutineContext = kotlin.coroutines.EmptyCoroutineContext
    /** True when this launch drew something from the last one. */
    var restored = false; private set
    /** The app is on screen. The microphone is never open otherwise. */
    var inFront by mutableStateOf(false)
    /** The rest of the app is up, after the first screen. */
    var started by mutableStateOf(false); private set

    /** The last screen, read on a thread of its own while Android is still making the window. */
    private val last = FutureTask { snapshots.read() }

    /**
     * What the first frame needs from the disk is asked for here and read beside the main thread. Whoever needs it before it has
     * arrived waits for the rest of that one read, never longer than reading it themselves would have taken.
     */
    override fun onCreate() {
        super.onCreate()
        // The rescue screen lives in a process of its own and shows none of this.
        if (Build.VERSION.SDK_INT >= 28 && getProcessName() != packageName) return
        // Android reads a settings file on another thread from the moment somebody asks for it.
        getSharedPreferences("play", MODE_PRIVATE); getSharedPreferences("account", MODE_PRIVATE)
        // The last screen, then what every page is written and drawn with.
        Thread({ last.run(); for (f in listOf(R.font.geist_regular, R.font.geist_semibold, R.font.geist_bold)) runCatching { ResourcesCompat.getFont(this, f) }; Glyph.grid }, "first").start()
        // The database's and the network's classes take longer to load than to use.
        Thread({ db; http }, "second").start()
    }
    /** WorkManager opens a database of its own, so it waits until there is a download, an update or a job from last time. */
    override val workManagerConfiguration get() = Configuration.Builder().build()

    /** Puts the last screen back. Reads one small file and touches nothing else. */
    fun restore() {
        if (restored || started) return
        last.run(); val s = last.get()?.takeIf { it.of(account.owner) } ?: return
        restored = true
        nav.restore(s.tab, s.stacks, s.spots, if (s.song == null) Deck.Closed else s.deck, System.currentTimeMillis() - s.answeredAt)
        search.restore(s.query, s.from, s.to, s.searching, s.scope, s.songs, s.albums, s.answeredAt)
        s.song?.let { player.preview(it, s.second) }
    }

    /** The rest of the app, once the first screen is up. */
    fun start() {
        if (started) return; started = true
        watchNetwork()
        player.local = { library.files[it.ref] }; player.online = { online }
        // A phone that sounds with another device leaves the counting, and what comes next, to that one: it is one listen, not two.
        player.onHeard = { s, at -> if (library.learning && !connect.view.following) account.heard(api, s, at) }
        player.onListen = { l -> if (!connect.view.following) { library.heard(l); autoplay.heard(l); taste.heard(l); brainz.heard(l); if (library.learning) account.listened(api, l) } }
        player.onNeed = { if (!room.on && !connect.view.following &&echo.role != Role.Guest) autoplay.fill() }; player.route = connect::route
        // In the records room the needle has just come down: the page itself is the player there.
        player.onPick = { if (settings.openPlayer && nav.top?.kind != Kind.Records) nav.deck(Deck.Player) }
        player.open()
        scope.launch { if (oldApp.waiting) oldApp.bring { player.adopt(it.songs, it.at, it.second) } else oldApp.bringStreamed() }
        library.onNew = { player.renew(it) }; library.onChange = sync::changed
        var toldStaysHere = false; library.onStaysHere = { if (!toldStaysHere) { toldStaysHere = true; say("Liked on this phone. YouTube songs don’t sync yet.") } }; downloads.resume(); taste.start()
        // Pictures that are missing are looked for once everything else has settled.
        scope.launch { snapshotFlow { online }.collectLatest { if (it) { delay(15_000); coverFill.run({ online }) } } }
        scope.launch { snapshotFlow { settings.adventure }.drop(1).collect { autoplay.again() } }
        scope.launch { snapshotFlow { settings.wakeWord to inFront }.collect { (on, front) -> if (on && front) allegra.wake() else allegra.away() } }
        scope.launch { snapshotFlow { settings.quality }.collect { Link.choice = it; PlayService.rechoose(player.ownSong?.ref) } }
        scope.launch { snapshotFlow { settings.autoplay }.collect { autoplay.on = it; if (it) autoplay.fill() } }
        scope.launch { snapshotFlow { settings.learning }.collect { library.learning = it } }
        scope.launch { snapshotFlow { settings.wifiOnly }.drop(1).collect { downloads.rules() } }
        scope.launch { snapshotFlow { library.searches }.collect { rows -> search.searched = rows.map { it.text } } }
        // Everything the listener keeps can be found in Search without asking anyone.
        scope.launch { snapshotFlow { Triple(library.songs.orEmpty() + library.liked.orEmpty() + library.downloaded, library.follows.map { it.name to it.image }, library.playlists.orEmpty()) }.collectLatest { (songs, follows, lists) ->
            val all = songs.distinctBy { it.ref }.filter { s -> library.hidden.none { it.ref == s.ref } }; val shelves = withContext(Dispatchers.Default) { OwnShelves.of(all, follows, lists) }; search.library = all; search.shelves = shelves } }
        scope.launch {
            val answers = withContext(disk) { files.read(ANSWERS)?.takeIf { it.optString("owner") == account.owner }?.optJSONArray("answers").objects().map { Triple(it.optString("q"), Song.restoreList(it.optJSONArray("songs")), it.optLong("at")) } }
            search.remember(answers)
        }
        scope.launch { snapshotFlow { account.owner }.collect { who -> connect.stop(); if (who.isNotEmpty()) { connect.start(who); room.start(who) } } }
        // Each time the app comes to the front: what other devices played since is read from the account.
        scope.launch { snapshotFlow { inFront to online }.combine(library.owners) { (front, up), who -> Triple(who, front, up) }.distinctUntilChanged().collectLatest { (who, front, up) ->
            // Keyed on the library's owner, so it also runs once a guest has answered the join question.
            if (who.isEmpty() || !front || !up) return@collectLatest
            delay(1_500); pullRecent()
        } }
        // While this phone shows another device's music, each new song there is added here too. The server counts it after 5 s.
        scope.launch { snapshotFlow { connect.view.let { if (it.far && inFront) it.now.song?.ref else null } }.distinctUntilChanged().collectLatest { if (it != null) { delay(8_000); pullRecent() } } }
        scope.launch { snapshotFlow { inFront }.collect { connect.visible(it); if (it) live.nudge() } }
        watchFriends()
        scope.launch { snapshotFlow { settings.deviceName }.drop(1).collectLatest { delay(800); connect.rename() } }
        echo.start()
        // Nobody is waiting for these, so they let the first seconds of scrolling and playing go by.
        scope.launch { delay(1_500); WidgetSync.start(this@App); updates.auto(); brainz.flush(); withContext(Dispatchers.IO) { Shortcuts.set(this@App) } }
        scope.launch { snapshotFlow { together }.collect { connect.canPlay(!it) } }
        scope.launch {
            snapshotFlow { account.owner }.collect { who ->
                if (who == library.owner) { if (who.isNotEmpty()) { question(); sync.kick() }; return@collect }
                // Someone signed in on a guest's phone. If the guest made anything, they say what becomes of it.
                if (library.owner.isEmpty() && who.isNotEmpty() && !question()) library.join(who)
                if (joining == null) library.change(who); if (who.isNotEmpty()) sync.kick()
            }
        }
    }

    /** Reads the account's Recently played; a guest has none. */
    suspend fun pullRecent() = library.pull { com.peterish8.luvlyrics.core.Song.list(api.ask("/api/me/recently-played", own = true) as? org.json.JSONArray) }

    /** For somebody with a friend name: knocks are heard while the app is on screen, and friends are told the song when that is switched on. */
    private fun watchFriends() {
        if (account.signedIn) self = friendsBox.getString("name", null)?.let { com.peterish8.luvlyrics.social.Pal(it, friendsBox.getString("shown", null) ?: it, friendsBox.getString("picture", null)) }
        named = friendsBox.getBoolean("named", false)
        scope.launch { snapshotFlow { Triple(account.owner, inFront, named) }.distinctUntilChanged().collectLatest { (who, front, named) ->
            if (who.isEmpty() || !front || !named) return@collectLatest
            val stop = friends.need(com.peterish8.luvlyrics.social.Friends.ME)
            // A friend may ask to join whether or not the listener shows what they play.
            val knocks = friends.need(com.peterish8.luvlyrics.social.Friends.INCOMING)
            // A friend request is shown as an invitation wherever the listener is.
            val asks = friends.need(com.peterish8.luvlyrics.social.Friends.LIST)
            try { snapshotFlow { friends.me?.takeIf { it.name != null }?.let { settings.flow.name to it.flow } }.distinctUntilChanged().collectLatest { pair -> shareColours(pair ?: return@collectLatest) } } finally { asks(); knocks(); stop() }
        } }
        // Told on a change of song and on a pause, never on a timer.
        scope.launch { snapshotFlow { (account.owner.isNotEmpty() && friends.me?.showListening == true) to (if (player.sounding) player.ownSong else null) }.distinctUntilChanged().collectLatest { (show, song) ->
            if (!show) return@collectLatest
            delay(1_500); runCatching { withTimeoutOrNull(15_000) { friends.playing(song, player.ownPosition()) } }
        } }
    }

    /** Friends see the listener's circle in the colours they chose, and so do their other devices. Trying a few on sends only the last. */
    private suspend fun shareColours(pair: Pair<String, String?>) {
        val (ours, theirs) = pair; val key = "flow:${account.owner}"; fun agree(on: String) = friendsBox.edit().putString(key, on).apply()
        when (com.peterish8.luvlyrics.social.colours(ours, theirs, friendsBox.getString(key, null))) {
            com.peterish8.luvlyrics.social.Colours.Same -> agree(ours)
            com.peterish8.luvlyrics.social.Colours.Take -> com.peterish8.luvlyrics.ui.Tide.entries.firstOrNull { it.name == theirs }?.let { agree(it.name); settings.flow(it) }
            // A server that does not know of colours yet says no, and the next start asks again.
            com.peterish8.luvlyrics.social.Colours.Send -> { delay(900); runCatching { withTimeoutOrNull(15_000) { friends.tell("friends:setFlow", "flow" to ours); agree(ours) } } }
        }
    }

    /** What a guest made here before signing in, while they have not said how it joins their account. Until then nothing of it is sent. */
    var joining by mutableStateOf<Made?>(null); private set
    private suspend fun question(): Boolean { joining = library.made(""); if (joining != null) nav.show(Sheet.Join); return joining != null }
    fun join(how: Join) {
        val made = joining ?: return; val who = account.owner; joining = null; nav.show(null)
        scope.launch {
            // To clear the account of the rest, what it holds has to be known first.
            if (how == Join.Phone) { sync.sync(); if (!sync.arrived) { joining = made; return@launch say("Your account couldn’t be reached, so nothing changed. Try again in a moment.") } }
            library.join(who, how); library.change(who); sync.kick(); say(when (how) { Join.Both -> "Both libraries are together now"; Join.Account -> "This phone uses your account’s library now"; Join.Phone -> "Your account uses this phone’s library now" })
        }
    }

    /** Writes down what is on screen. Called whenever the app leaves the front, which is the last moment Android promises. */
    fun remember() {
        val s = Snapshot(account.owner, nav.tab, nav.stacks(), nav.spots(), search.query, search.field.selection.start, search.field.selection.end, search.open, search.filter,
            search.songs, search.albums, System.currentTimeMillis(), player.ownSong, player.ownPosition(), nav.deck)
        val answers = search.kept(); val who = account.owner
        scope.launch(disk) {
            runCatching { snapshots.save(s) }
            runCatching { files.write(ANSWERS, JSONObject().put("owner", who).put("answers", JSONArray().also { a -> answers.forEach { (q, rows, at) -> a.put(JSONObject().put("q", q).put("songs", rows.take(20).json()).put("at", at)) } }).toString()) }
        }
    }

    /** Opens the sheet that explains an account, then asks Google. */
    fun signIn() { nav.show(Sheet.SignIn) }
    fun signInAgreed() { scope.launch { account.signIn(); if (account.signedIn) { if (nav.sheet == Sheet.SignIn) nav.show(null); remember(); say("Signed in. Your music is on its way.") } } }
    /** A page of the website, in the browser. */
    fun browse(path: String) { runCatching { startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(if (path.startsWith("https:")) path else BuildConfig.API_URL + path)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }.onFailure { say("There is no browser to open this with") } }

    /** Signs out and leaves nothing of the account on this phone. Downloads and settings stay. */
    suspend fun signOut(told: Boolean = true) {
        val who = account.owner
        // A deleted account has nowhere to send the last changes.
        if (told) sync.sync(); room.stop(); connect.stop(); friends.forget(); live.close(); sync.stop(); player.forget(); autoplay.forget(); search.forget(); nav.reset()
        withContext(disk) { snapshots.drop(); files.drop(ANSWERS); files.drop("luvs.json"); files.drop("luvs-vault.json") }; cups.forget(); blends.forget()
        brainz.disconnect(); if (echo.role != Role.None) echo.leave(); joining = null
        account.signOut(); library.change(""); if (who.isNotEmpty()) library.leave(who); WidgetSync.clear(this)
    }

    private fun watchNetwork() {
        online = connected(); Net.on = online; lookAtNetwork()
        cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            // Lines opened over the last network are dead, but look alive until a request has waited on them for half a minute.
            override fun onAvailable(network: Network) { Link.changed(); http.connectionPool.evictAll(); lookAtNetwork() }
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) = lookAtNetwork()
            override fun onLost(network: Network) = lookAtNetwork()
            // Android takes the network away from an app that sleeps, and gives it back without any other word.
            override fun onBlockedStatusChanged(network: Network, blocked: Boolean) = lookAtNetwork()
        })
    }
    private val cm by lazy { getSystemService(ConnectivityManager::class.java) }
    private fun connected() = cm.activeNetwork?.let(cm::getNetworkCapabilities)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    private var gone: kotlinx.coroutines.Job? = null
    /** Reads the connection again. Also asked whenever the app comes to the front, so an old "offline" never stays. */
    fun lookAtNetwork() { if (!started) return; scope.launch {
        gone?.cancel(); gone = null; metered = cm.isActiveNetworkMetered
        if (connected()) { val was = online; Net.on = true; online = true; if (!was) { player.reconnected(); live.nudge(); brainz.flush(); sync.kick(); if (search.typing) search.retry() } }
        // Between Wi-Fi and mobile data there is nothing for a moment. That is not being offline.
        else if (online) gone = launch { delay(1_500); if (!connected()) { Net.on = false; online = false } }
    } }

    /** The phone's own page for this app, where a refused permission can be given back. */
    fun openSettings() { runCatching { startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:$packageName")).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) } }

    override fun newImageLoader(context: PlatformContext) = ImageLoader.Builder(context).components { add(OkHttpNetworkFetcherFactory(callFactory = { http })); add(SvgDecoder.Factory()) }.crossfade(160).build()

    private companion object { const val ANSWERS = "answers.json" }
}
