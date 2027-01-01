package com.peterish8.luvlyrics.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toArgb
import com.peterish8.luvlyrics.play.QualityChoice
import org.json.JSONObject

/** The three ways the Library shows what is kept, in the order its button goes through them. */
enum class LibraryView { Two, Three, List }

/** This phone's choices. They belong to the phone, so signing out keeps them. Every one of them changes something real. */
class Settings(context: Context) {
    private val p = context.getSharedPreferences("play", Context.MODE_PRIVATE)
    private inline fun <reified E : Enum<E>> pick(key: String, or: E) = p.getString(key, null)?.let { n -> enumValues<E>().firstOrNull { it.name == n } } ?: or
    private fun put(key: String, v: Any) { p.edit().apply { when (v) { is Boolean -> putBoolean(key, v); is Int -> putInt(key, v); is Float -> putFloat(key, v); else -> putString(key, "$v") } }.apply() }

    /** Which version of a song to stream. */
    var quality by mutableStateOf(pick("quality", QualityChoice.Auto)); private set
    fun quality(q: QualityChoice) { quality = q; put("quality", q.name) }
    var downloadQuality by mutableStateOf(pick("downloadQuality", QualityChoice.High)); private set
    fun downloadQuality(q: QualityChoice) { downloadQuality = q; put("downloadQuality", q.name) }
    var wifiOnly by mutableStateOf(p.getBoolean("wifiOnly", false)); private set
    fun wifiOnly(on: Boolean) { wifiOnly = on; put("wifiOnly", on) }
    /** Room for songs already heard, in MB. A new size counts from the next time the player starts. */
    var cacheMb by mutableStateOf(p.getInt("cacheMb", 300)); private set
    fun cacheMb(mb: Int) { cacheMb = mb; put("cacheMb", mb) }
    /** The JioSaavn extension server (Cloudflare Worker) songs are searched and played through. */
    var serverUrl by mutableStateOf(ExtensionServer.normalize(p.getString("serverUrl", ExtensionServer.DEFAULT).orEmpty()) ?: ExtensionServer.DEFAULT); private set
    /** Saves a pasted address after cleaning it. False when it is not a usable address, and the old one stays. */
    fun serverUrl(v: String): Boolean { val n = ExtensionServer.normalize(v) ?: return false; serverUrl = n; put("serverUrl", n); return true }

    /** Similar songs follow when the listener's own run out. */
    var autoplay by mutableStateOf(p.getBoolean("autoplay", true)); private set
    fun autoplay(on: Boolean) { autoplay = on; put("autoplay", on) }
    /** 0 keeps to favourites, 1 looks for new things. It starts near what they know. */
    var adventure by mutableStateOf(p.getFloat("adventure", .3f)); private set
    fun adventure(v: Float) { adventure = if (v.isFinite()) v.coerceIn(0f, 1f) else .3f; put("adventure", adventure) }
    var languages by mutableStateOf(p.getString("languages", "").orEmpty().split(",").filter { it.isNotEmpty() }); private set
    fun languages(l: List<String>) { languages = l; put("languages", l.joinToString(",")) }
    /** Plays and searches shape the suggestions. Off means nothing new is kept. */
    var learning by mutableStateOf(p.getBoolean("learning", true)); private set
    fun learning(on: Boolean) { learning = on; put("learning", on) }

    var lyricSize by mutableStateOf(p.getInt("lyricSize", 24)); private set
    fun lyricSize(sp: Int) { lyricSize = sp.coerceIn(16, 40); put("lyricSize", lyricSize) }
    var lyricsCentred by mutableStateOf(p.getBoolean("lyricsCentred", false)); private set
    fun lyricsCentred(on: Boolean) { lyricsCentred = on; put("lyricsCentred", on) }
    /** Seconds added to every song's clock for the words: above 0 shows them sooner. */
    var lyricsDelay by mutableStateOf(p.getFloat("lyricsDelay", 0f)); private set
    fun lyricsDelay(v: Float) { lyricsDelay = if (v.isFinite()) v.coerceIn(-2f, 2f) else 0f; put("lyricsDelay", lyricsDelay) }
    /** Extra room between lines, in dp. */
    var lyricsSpacing by mutableStateOf(p.getInt("lyricsSpacing", 4)); private set
    fun lyricsSpacing(v: Int) { lyricsSpacing = v.coerceIn(0, 16); put("lyricsSpacing", lyricsSpacing) }
    /** The sung line lights up word by word, not all at once. */
    /** Words in other letters are shown in Latin ones. */
    var latin by mutableStateOf(p.getBoolean("latin", false)); private set
    fun latin(on: Boolean) { latin = on; put("latin", on) }
    var lyricsByWord by mutableStateOf(p.getBoolean("lyricsByWord", true)); private set
    fun lyricsByWord(on: Boolean) { lyricsByWord = on; put("lyricsByWord", on) }
    /** Timed words keep the sung line in view. */
    var lyricsFollow by mutableStateOf(p.getBoolean("lyricsFollow", true)); private set
    fun lyricsFollow(on: Boolean) { lyricsFollow = on; put("lyricsFollow", on) }
    /** Words without timing move on by themselves through the song. */
    var plainScroll by mutableStateOf(p.getBoolean("plainScroll", true)); private set
    fun plainScroll(on: Boolean) { plainScroll = on; put("plainScroll", on) }
    /** The cover fills the top of the player. Off, it is a floating card. A tap on it switches. */
    var coverFull by mutableStateOf(p.getBoolean("coverFull", true)); private set
    fun coverFull(on: Boolean) { coverFull = on; put("coverFull", on) }
    /** The click wheel in place of the buttons. */
    var wheel by mutableStateOf(p.getBoolean("wheel", false)); private set
    fun wheel(on: Boolean) { wheel = on; put("wheel", on) }
    /** Covers that move, for the songs that have one. */
    var canvas by mutableStateOf(p.getBoolean("canvas", true)); private set
    fun canvas(on: Boolean) { canvas = on; put("canvas", on) }
    /** The colours the room was lit in when the app was last used. */
    val light: com.peterish8.luvlyrics.ui.Glow.Light? get() = p.getString("light", null)?.split(",")?.mapNotNull { it.toIntOrNull() }?.takeIf { it.size == 2 }?.let { (a, b) -> com.peterish8.luvlyrics.ui.Glow.Light(androidx.compose.ui.graphics.Color(a), androidx.compose.ui.graphics.Color(b)) }
    fun light(l: com.peterish8.luvlyrics.ui.Glow.Light) = put("light", "${l.main.toArgb()},${l.other.toArgb()}")
    /** How the Library lays out covers. Somebody who had chosen the list before there were three ways keeps the list. */
    var libraryView by mutableStateOf(pick("libraryView", if (p.getBoolean("libraryGrid", true)) LibraryView.Two else LibraryView.List)); private set
    fun libraryView(v: LibraryView) { libraryView = v; put("libraryView", v.name) }
    /** Which shelf the Library shows first, one of [SHELVES]. */
    var libraryShelf by mutableStateOf(p.getString("libraryShelf", null)?.takeIf { it in SHELVES } ?: SHELVES[0]); private set
    fun libraryShelf(name: String) { if (name in SHELVES) { libraryShelf = name; put("libraryShelf", name) } }
    /** The player comes up by itself when a song is picked. Off, the listener stays on the page. */
    var openPlayer by mutableStateOf(p.getBoolean("openPlayer", false)); private set
    fun openPlayer(on: Boolean) { openPlayer = on; put("openPlayer", on) }
    /** Luvs start a song at its best part, about a third in. Off, they start at the beginning. */
    var luvsHook by mutableStateOf(p.getBoolean("luvsHook", true)); private set
    fun luvsHook(on: Boolean) { luvsHook = on; put("luvsHook", on) }
    /** The microphone in the search field. */
    var voiceButton by mutableStateOf(p.getBoolean("voiceButton", true)); private set
    fun voiceButton(on: Boolean) { voiceButton = on; put("voiceButton", on) }
    /** The playlist that holding the Library tab opens. */
    var holdPlaylist by mutableStateOf(p.getString("holdPlaylist", "").orEmpty()); private set
    fun holdPlaylist(id: String) { holdPlaylist = id; put("holdPlaylist", id) }
    /** The screen stays on while the player is open. */
    var stayOn by mutableStateOf(p.getBoolean("stayOn", false)); private set
    fun stayOn(on: Boolean) { stayOn = on; put("stayOn", on) }
    /** On a wide tablet the player stands beside the page. Off, it is the small one at the foot. */
    var sidePlayer by mutableStateOf(p.getBoolean("sidePlayer", true)); private set
    fun sidePlayer(on: Boolean) { sidePlayer = on; put("sidePlayer", on) }
    /** The colours that flow in the listener's circle while it has no picture. */
    var flow by mutableStateOf(pick("flow", com.peterish8.luvlyrics.ui.Tide.Emerald)); private set
    fun flow(f: com.peterish8.luvlyrics.ui.Tide) { flow = f; put("flow", f.name) }
    /** How big everything is drawn, on top of the phone's own setting. */
    var scale by mutableStateOf(p.getFloat("scale", 1f)); private set
    fun scale(v: Float) { scale = v; put("scale", v) }
    var haptics by mutableStateOf(p.getBoolean("haptics", true)); private set
    fun haptics(on: Boolean) { haptics = on; put("haptics", on) }
    var lessMotion by mutableStateOf(p.getBoolean("lessMotion", false)); private set
    fun lessMotion(on: Boolean) { lessMotion = on; put("lessMotion", on) }

    /** Allegra answers out loud as well as doing what was asked. */
    var spokenReplies by mutableStateOf(p.getBoolean("spokenReplies", false)); private set
    fun spokenReplies(on: Boolean) { spokenReplies = on; put("spokenReplies", on) }
    /** "en", "ta", "hi": what the microphone listens for. */
    var voiceLanguage by mutableStateOf(p.getString("voiceLanguage", "en").orEmpty()); private set
    fun voiceLanguage(l: String) { voiceLanguage = l; put("voiceLanguage", l) }
    /** Listening for "Allegra" while the app is open. Off until the listener turns it on. */
    var wakeWord by mutableStateOf(p.getBoolean("wakeWord", false)); private set
    fun wakeWord(on: Boolean) { wakeWord = on; put("wakeWord", on) }

    /** The folder downloads are also copied to, chosen by the listener. */
    var folder by mutableStateOf(p.getString("folder", null)); private set
    fun folder(uri: String?) { folder = uri; if (uri == null) p.edit().remove("folder").apply() else put("folder", uri) }
    /** Playlists pinned to the widget. */
    var pinned by mutableStateOf(p.getString("pinned", "").orEmpty().split(",").filter { it.isNotEmpty() }); private set
    fun pinned(ids: List<String>) { pinned = ids.take(4); put("pinned", pinned.joinToString(",")) }
    var deviceName by mutableStateOf(p.getString("deviceName", "").orEmpty()); private set
    fun deviceName(n: String) { deviceName = n.trim().take(40); put("deviceName", deviceName) }
    var checkUpdates by mutableStateOf(p.getBoolean("checkUpdates", true)); private set
    fun checkUpdates(on: Boolean) { checkUpdates = on; put("checkUpdates", on) }

    /** The choices a backup carries. Not the folder: another phone has no right to it. */
    fun json(): JSONObject = JSONObject().put("quality", quality.name).put("downloadQuality", downloadQuality.name).put("wifiOnly", wifiOnly).put("cacheMb", cacheMb).put("autoplay", autoplay)
        .put("adventure", adventure.toDouble()).put("languages", languages.joinToString(",")).put("learning", learning).put("lyricSize", lyricSize).put("lyricsCentred", lyricsCentred).put("stayOn", stayOn)
        .put("lyricsDelay", lyricsDelay.toDouble()).put("lyricsSpacing", lyricsSpacing).put("lyricsByWord", lyricsByWord).put("lyricsFollow", lyricsFollow).put("plainScroll", plainScroll).put("voiceButton", voiceButton).put("coverFull", coverFull).put("wheel", wheel).put("libraryView", libraryView.name).put("libraryGrid", libraryView != LibraryView.List).put("canvas", canvas).put("libraryShelf", libraryShelf).put("openPlayer", openPlayer)
        .put("haptics", haptics).put("lessMotion", lessMotion).put("spokenReplies", spokenReplies).put("voiceLanguage", voiceLanguage).put("flow", flow.name).put("sidePlayer", sidePlayer)
    fun restore(o: JSONObject) {
        QualityChoice.entries.firstOrNull { it.name == o.optString("quality") }?.let(::quality); QualityChoice.entries.firstOrNull { it.name == o.optString("downloadQuality") }?.let(::downloadQuality)
        wifiOnly(o.optBoolean("wifiOnly", wifiOnly)); o.optInt("cacheMb", cacheMb).takeIf { it in CACHE_MB }?.let(::cacheMb); autoplay(o.optBoolean("autoplay", autoplay)); adventure(o.optDouble("adventure", adventure.toDouble()).toFloat())
        if (o.has("languages")) languages(o.optString("languages").split(",").filter { it in LANGUAGES }); learning(o.optBoolean("learning", learning)); lyricSize(o.optInt("lyricSize", lyricSize)); lyricsCentred(o.optBoolean("lyricsCentred", lyricsCentred))
        lyricsDelay(o.optDouble("lyricsDelay", lyricsDelay.toDouble()).toFloat()); lyricsSpacing(o.optInt("lyricsSpacing", lyricsSpacing)); lyricsByWord(o.optBoolean("lyricsByWord", lyricsByWord)); lyricsFollow(o.optBoolean("lyricsFollow", lyricsFollow)); plainScroll(o.optBoolean("plainScroll", plainScroll)); voiceButton(o.optBoolean("voiceButton", voiceButton))
        coverFull(o.optBoolean("coverFull", coverFull)); wheel(o.optBoolean("wheel", wheel)); sidePlayer(o.optBoolean("sidePlayer", sidePlayer))
        // A backup from before there were three views only says grid or list.
        LibraryView.entries.firstOrNull { it.name == o.optString("libraryView") }?.let(::libraryView) ?: if (o.has("libraryGrid")) libraryView(if (o.optBoolean("libraryGrid", true)) libraryView.takeIf { it != LibraryView.List } ?: LibraryView.Two else LibraryView.List) else Unit
        canvas(o.optBoolean("canvas", canvas)); stayOn(o.optBoolean("stayOn", stayOn)); libraryShelf(o.optString("libraryShelf")); openPlayer(o.optBoolean("openPlayer", openPlayer)); haptics(o.optBoolean("haptics", haptics)); lessMotion(o.optBoolean("lessMotion", lessMotion)); spokenReplies(o.optBoolean("spokenReplies", spokenReplies)); o.optString("voiceLanguage").takeIf { it in setOf("en", "ta", "hi") }?.let(::voiceLanguage)
        com.peterish8.luvlyrics.ui.Tide.entries.firstOrNull { it.name == o.optString("flow") }?.let(::flow)
    }

    companion object {
        val SCALES = listOf(.85f, 1f, 1.15f, 1.3f)
        val SHELVES = listOf("Playlists", "Songs", "Artists", "Albums")
        val CACHE_MB = listOf(100, 300, 1000, 3000)
        /** The names the catalog uses for its languages. */
        val LANGUAGES = listOf("english", "tamil", "hindi", "malayalam", "telugu", "kannada", "punjabi", "bengali", "marathi", "gujarati", "korean", "japanese", "spanish")
    }
}
