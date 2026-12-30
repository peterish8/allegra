package com.peterish8.luvlyrics.ui

import android.net.Uri
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.snap
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.StrokeCap
import kotlin.math.roundToInt
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.peterish8.luvlyrics.App
import com.peterish8.luvlyrics.BuildConfig
import com.peterish8.luvlyrics.core.countOf
import com.peterish8.luvlyrics.data.Settings
import com.peterish8.luvlyrics.play.PlayService
import com.peterish8.luvlyrics.play.QualityChoice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The colour of the part of Settings a control sits in. Switches and lines take it, and white everywhere else. */
val LocalTint = compositionLocalOf { Ink.text }

/** One part of Settings: its colour, its sign and how it reads. The colours are pale, so dark words stay readable on every one. */
enum class Part(val title: String, val tint: Color, val icon: Path, val solid: Boolean = false) {
    Sound("Sound and data", Color(0xFF8AB8FF), Ion.speaker, true), Play("Playing", Color(0xFFFF9BAE), Glyph.disc), Words("Lyrics", Color(0xFFC6ADFF), Ion.quote, true), Voice("Allegra", Color(0xFF86DDBB), Glyph.mic),
    Touch("Look and touch", Color(0xFFFFCB8A), Glyph.edit), Taste("Suggestions and privacy", Color(0xFFF3A6DC), Glyph.heart), Lists("Library and widget", Color(0xFFD5E08A), Glyph.library), Phone("This phone", Color(0xFF93D8E8), Glyph.phone)
}

/**
 * One thing that can be changed. [words] are other names people look for it by. The same control is shown in its part and as a
 * search result. [away] ones live on a page of their own and are only brought here by the search.
 */
class Setting(val part: Part, val name: String, val words: String, val away: Boolean = false, val control: @Composable () -> Unit)
/** Words to start a search from, for a listener who does not know what a thing is called here. */
private val HINTS = listOf("Text size", "Mobile data", "Lyrics", "Languages", "Backup", "History")

/** Every word has to be in there somewhere. A setting called that comes before one that is only about it. */
fun <T> sought(query: String, all: List<T>, name: (T) -> String, words: (T) -> String): List<T> {
    val terms = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }; if (terms.isEmpty()) return emptyList()
    return all.filter { val text = "${name(it)} ${words(it)}".lowercase(); terms.all(text::contains) }.sortedByDescending { val n = name(it).lowercase(); terms.count(n::contains) }
}

/** Everything that can be changed. The parts open where they stand, and the field on top finds any control by any name for it. */
@OptIn(ExperimentalLayoutApi::class) @Composable fun SettingsPage(p: Place, key: String) {
    val app = LocalApp.current; val moves = LocalMoves.current; val all = settings(app)
    var typed by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }; val query = typed.text; var open by rememberSaveable { mutableStateOf(Part.entries.firstOrNull { it.name == p.arg }) }
    val found = sought(query, all, { it.name }) { "${it.words} ${it.part.title}" }.groupBy { it.part }
    // Back leaves the search first, unless the player or a sheet is on top and wants it.
    BackHandler(query.isNotEmpty() && app.nav.sheet == null && app.nav.deck == Deck.Closed) { typed = TextFieldValue() }
    val light = LocalLight.current; LazyColumn(Modifier.fillMaxSize().drawBehind { settingsGlow(light.now) }.imePadding(), app.nav.list(key), PaddingValues(bottom = LocalEdges.current.bottom)) {
        item("head") { Head("Settings") }
        item("find") { Finder(typed) { typed = it } }
        if (query.isBlank()) {
            item("taste") { Box(Modifier.animateItem(moves.fade(), moves.open(), moves.fade())) { Taste(app) } }
            for (part in Part.entries) item(part.name) { Box(Modifier.animateItem(moves.fade(), moves.open(), moves.fade())) { Card(part, brief(app, part), open == part, { open = if (open == part) null else part }) { for (s in all) if (s.part == part && !s.away) s.control() } } }
            item("legal") { Row(Modifier.fillMaxWidth().padding(top = 6.dp), Arrangement.Center) { for ((name, to) in listOf("Terms" to "/terms", "Privacy policy" to "/privacy")) Box(Modifier.heightIn(min = Gap.touch).press(name) { app.browse(to) }.padding(horizontal = 14.dp), Alignment.Center) { Say(name, Type.meta) } } }
        } else {
            if (found.isEmpty()) item("none") { Column(Modifier.animateItem(moves.fade(), moves.open(), moves.fade())) { Empty("No setting for “${query.trim()}”", "Try one of these instead.")
                FlowRow(Modifier.fillMaxWidth().padding(horizontal = 24.dp), Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), Arrangement.spacedBy(8.dp)) { for (h in HINTS) Pill(h) { typed = filled(h) } } } }
            for ((part, list) in found) item("found ${part.name}") { Column(Modifier.animateItem(moves.fade(), moves.open(), moves.fade()).fillMaxWidth().padding(horizontal = Gap.gutter, vertical = 5.dp).clip(RoundedCornerShape(Bend.card)).background(Ink.glass).rim(Bend.card).padding(bottom = 8.dp)) {
                // The part it was found in is the way to it: a tap leaves the search with that part open.
                Row(Modifier.fillMaxWidth().heightIn(min = Gap.touch).press("Open ${part.title}", RoundedCornerShape(Bend.card), give = .99f) { open = part; typed = TextFieldValue() }.padding(horizontal = Gap.gutter), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { Sign(part, 16.dp, part.tint); Say(part.title, Type.meta.copy(color = part.tint), Modifier.weight(1f)); Icon(Glyph.forward, 14.dp, Ink.faint) }
                CompositionLocalProvider(LocalTint provides part.tint) { for (s in list) s.control() } } }
        }
    }
}

@Composable private fun Sign(part: Part, size: Dp, color: Color) = if (part.solid) Solid(part.icon, size, color) else Icon(part.icon, size, color)

@Composable private fun Finder(value: TextFieldValue, set: (TextFieldValue) -> Unit) { val keys = LocalSoftwareKeyboardController.current
    Row(Modifier.padding(horizontal = Gap.gutter, vertical = 8.dp).fillMaxWidth().heightIn(min = Gap.touch).clip(CircleShape).background(Ink.glass).rim(100.dp).padding(start = 14.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Icon(Glyph.search, 20.dp, Ink.soft)
        Box(Modifier.weight(1f)) { if (value.text.isEmpty()) Say("Find a setting", type(16, color = Ink.faint))
            BasicTextField(value, { if (it.text.length <= 60) set(it) }, Modifier.fillMaxWidth().semantics { contentDescription = "Find a setting" }, textStyle = type(16), singleLine = true, cursorBrush = SolidColor(Ink.text), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { keys?.hide() })) }
        if (value.text.isNotEmpty()) IconKey(Glyph.close, "Clear", size = 18.dp) { set(TextFieldValue()) } }
}

/** One part. A tap opens it right where it is, its sign fills with colour, and another tap puts it away. */
@Composable private fun Card(part: Part, brief: String, open: Boolean, toggle: () -> Unit, body: @Composable () -> Unit) {
    val moves = LocalMoves.current; val on by animateFloatAsState(if (open) 1f else 0f, moves.settle(), label = "part"); val see = remember { BringIntoViewRequester() }; val shape = RoundedCornerShape(Bend.card)
    LaunchedEffect(open) { if (open) { delay(if (moves.calm) 30 else 280); see.bringIntoView() } }
    Column(Modifier.padding(horizontal = Gap.gutter, vertical = 5.dp).fillMaxWidth().bringIntoViewRequester(see).clip(shape).drawBehind { drawRect(Ink.glass); drawRect(part.tint.copy(alpha = .07f * on.coerceIn(0f, 1f))) }.rim(Bend.card)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 72.dp).semantics { stateDescription = if (open) "Open" else "Closed" }.press(part.title, shape, give = .99f, run = toggle).padding(horizontal = 14.dp, vertical = 12.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            Box(Modifier.size(42.dp).clip(RoundedCornerShape(Bend.small)).drawBehind { drawRect(part.tint.copy(alpha = .16f + .84f * on.coerceIn(0f, 1f))) }, Alignment.Center) { Sign(part, 22.dp, lerp(part.tint, Ink.ground, on.coerceIn(0f, 1f))) }
            Column(Modifier.weight(1f)) { Say(part.title, type(16, FontWeight.SemiBold)); Say(brief, Type.meta, Modifier.padding(top = 2.dp), 3) }
            Icon(Glyph.forward, 16.dp, Ink.faint, Modifier.padding(end = 4.dp).graphicsLayer { rotationZ = 90 * on })
        }
        AnimatedVisibility(open, enter = expandVertically(moves.open(), Alignment.Top) + fadeIn(moves.fade()), exit = shrinkVertically(moves.open(), Alignment.Top) + fadeOut(moves.fade())) {
            CompositionLocalProvider(LocalTint provides part.tint) { Column(Modifier.padding(bottom = 10.dp)) { body() } } }
    }
}

private val HOW = listOf("Only favourites", "Mostly favourites", "Half and half", "Mostly new")
internal fun how(v: Float) = HOW[if (v < .1f) 0 else if (v < .4f) 1 else if (v < .7f) 2 else 3]

/** Drag across it to choose how new the suggestions are. Grey and still at the favourites end, full of colour at the other. */
@Composable private fun Taste(app: App) {
    val s = app.settings; var held by remember { mutableFloatStateOf(-1f) }; val now = if (held >= 0) held else s.adventure; val step = (now * 16).toInt() / 16f; val shape = RoundedCornerShape(Bend.card); val moves = LocalMoves.current; val touch = remember { MutableInteractionSource() }; val focused by touch.collectIsFocusedAsState()
    val tones = remember(step) { val mix = { grey: Color, full: Color -> lerp(grey, full, step).toArgb() }; Tones(mix(Ink.ground, Color(0xFF241046)), mix(Ink.pressed, Color(0xFFE0486E)), mix(Ink.faint, Color(0xFFFFC56B)), mix(Ink.control, Color(0xFF4757E8))) }
    val at = animateFloatAsState(now, if (held >= 0) snap() else moves.settle(), label = "at"); val big = animateFloatAsState(if (held >= 0) 1f else 0f, if (held >= 0) moves.press() else moves.release(), label = "big")
    fun at(x: Float, w: Int) = (x / w).coerceIn(0f, 1f)
    Box(Modifier.padding(horizontal = Gap.gutter, vertical = 6.dp).fillMaxWidth().heightIn(min = 156.dp).clip(shape).ring(focused, shape)
        .slides("How new your suggestions are", now, how(now), 10, touch) { s.adventure(it) }
        .pointerInput(Unit) { detectTapGestures { s.adventure(at(it.x, size.width)) } }
        .pointerInput(Unit) { detectHorizontalDragGestures({ held = at(it.x, size.width) }, { if (held >= 0) s.adventure(held); held = -1f }, { held = -1f }) { c, _ -> held = at(c.position.x, size.width) } }) {
        FlowLight(tones, held >= 0, { 1f }, Modifier.matchParentSize(), .14f)
        Column(Modifier.fillMaxWidth().padding(18.dp), Arrangement.spacedBy(28.dp)) {
            Column { AnimatedContent(how(now), Modifier.clipToBounds(), transitionSpec = { val up = if (HOW.indexOf(targetState) > HOW.indexOf(initialState)) 1 else -1; if (moves.calm) ContentTransform(fadeIn(moves.fade()), fadeOut(moves.fade()), sizeTransform = null) else ContentTransform(fadeIn(moves.settle()) + slideInVertically(moves.settle()) { it * up }, fadeOut(moves.press()) + slideOutVertically(moves.settle()) { -it * up }, sizeTransform = null) }, label = "how") { Say(it, type(24, FontWeight.Bold), lines = 2) }; Say("Drag to choose how new your suggestions are", type(13, color = Color.White.copy(alpha = .82f)), Modifier.padding(top = 2.dp), 3) }
            Box(Modifier.fillMaxWidth().height(28.dp).drawBehind { val k = big.value; val y = size.height / 2; val r = 9.dp.toPx() + 3.dp.toPx() * k; val x = r + (size.width - 2 * r) * at.value; val w = 3.dp.toPx() + 3.dp.toPx() * k; drawLine(Color.White.copy(alpha = .3f), Offset(w / 2, y), Offset(size.width - w / 2, y), w, StrokeCap.Round); drawLine(Color.White, Offset(w / 2, y), Offset(x, y), w, StrokeCap.Round); drawCircle(Color.White, r, Offset(x, y)) })
        }
    }
}

/** What a part is set to now, so most questions are answered without opening it. */
private fun brief(app: App, part: Part): String { val s = app.settings; return when (part) {
    Part.Sound -> "${if (s.quality == QualityChoice.Auto) "Quality follows your connection" else "${s.quality.label} quality"}${if (s.wifiOnly) ", downloads on Wi-Fi" else ""}"
    Part.Play -> if (s.autoplay) "Similar songs follow yours" else "Stops when your songs run out"
    Part.Words -> "${big(s.lyricSize)} words that light up ${if (s.lyricsByWord) "one by one" else "a line at a time"}"
    Part.Voice -> if (s.voiceButton) when (s.voiceLanguage) { "ta" -> "Speak to it in Tamil"; "hi" -> "Speak to it in Hindi"; else -> "Speak to it in English, Tanglish or Hinglish" } else "The microphone is hidden"
    Part.Touch -> "${size(s.scale)} size, vibration ${if (s.haptics) "on" else "off"}"
    Part.Taste -> if (s.learning) "Learns from what you play" else "Learning is off"
    Part.Lists -> "Opens on ${s.libraryShelf.lowercase()}${if (s.pinned.isEmpty()) "" else ", ${countOf(s.pinned.size, "playlist")} on the widget"}"
    Part.Phone -> "${s.deviceName.ifBlank { android.os.Build.MODEL }}, version ${BuildConfig.VERSION_NAME}" } }
private fun big(sp: Int) = if (sp < 21) "Small" else if (sp < 28) "Medium" else if (sp < 35) "Large" else "Very large"
private fun size(v: Float) = when (v) { .85f -> "Small"; 1f -> "Normal"; 1.15f -> "Large"; else -> "Largest" }

/** Two lines drawn the way the lyrics will be. */
@Composable private fun Sample(s: Settings) = Column(Modifier.fillMaxWidth().padding(horizontal = Gap.gutter, vertical = 10.dp), Arrangement.spacedBy(s.lyricsSpacing.dp)) {
    val style = type(s.lyricSize, FontWeight.Bold).copy(textAlign = if (s.lyricsCentred) TextAlign.Center else TextAlign.Start); val dim = Color.White.copy(alpha = .38f)
    BasicText(buildAnnotatedString { append("Sing it "); if (s.lyricsByWord) withStyle(SpanStyle(dim)) { append("like this") } else append("like this") }, Modifier.fillMaxWidth(), style); BasicText("and then like this", Modifier.fillMaxWidth(), style.copy(color = dim)) }

@Composable private fun settings(app: App): List<Setting> {
    val s = app.settings; val run = app.scope; val permit = LocalPermit.current; val lists = app.library.playlists.orEmpty()
    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri -> if (uri != null) { app.folder.use(uri); run.launch { val n = app.folder.copyAll(app.library.downloaded, app.library.files); app.say(if (n > 0) "Copied ${countOf(n, "song")} to the folder" else "New downloads are copied there") } } }
    var emptied by remember { mutableStateOf(0) }; val held by produceState(0L, emptied) { value = withContext(Dispatchers.IO) { runCatching { PlayService.cacheBytes(app) }.getOrDefault(0L) } }
    return buildList {
        fun add(part: Part, name: String, words: String, away: Boolean = false, control: @Composable () -> Unit) = add(Setting(part, name, words, away, control))
        val clearing = Clearing(app); val sealing = sealing(app)
        add(Part.Sound, "Streaming quality", "data saver mobile kbps bitrate high low automatic internet") { Choice("Streaming quality", if (s.quality == QualityChoice.Auto) "Follows your connection. A change comes with the next song." else "The next song uses this.", QualityChoice.entries.map { it to it.label }, { it == s.quality }) { s.quality(it) } }
        add(Part.Sound, "Download quality", "offline save bitrate high low") { Choice("Download quality", "", QualityChoice.entries.filter { it != QualityChoice.Auto }.map { it to it.label }, { it == s.downloadQuality }) { s.downloadQuality(it) } }
        add(Part.Sound, "Download on Wi-Fi only", "mobile data wifi offline") { Toggle("Download on Wi-Fi only", "Downloads wait when you’re on mobile data", s.wifiOnly) { s.wifiOnly(it) } }
        add(Part.Sound, "Keep recent songs", "cache storage space memory data") { Choice("Keep recent songs", "Songs you play stay here for a while, so hearing them again uses no data. ${sizeOf(held)} used. A new size counts from the next start.", Settings.CACHE_MB.map { it to if (it >= 1000) "${it / 1000} GB" else "$it MB" }, { it == s.cacheMb }) { s.cacheMb(it) } }
        add(Part.Sound, "Clear recent songs", "cache storage space free delete empty") { Act(Glyph.trash, "Clear recent songs", "Downloads stay", close = false) { run.launch { withContext(Dispatchers.IO) { PlayService.clearCache(app) }; emptied++; app.say("Cleared") } } }
        add(Part.Sound, "Downloads folder", "files copy storage sd card export location") { Act(Glyph.download, if (app.folder.allowed) "Change the downloads folder" else "Also save downloads to a folder", if (app.folder.allowed) "Downloads are copied to ${Uri.parse(s.folder).lastPathSegment?.substringAfterLast(':').orEmpty()}" else "A second copy other apps can play", close = false) { runCatching { folder.launch(null) }.onFailure { app.say("This phone has no folder picker") } }
            if (s.folder != null) Act(Glyph.close, "Stop copying", "Files already in the folder stay", close = false) { app.folder.stop() } }
        add(Part.Play, "Luvs start at the best part", "luvs preview hook clip chorus beginning") { Toggle("Luvs start at the best part", if (s.luvsHook) "About a third into each song" else "Each song from its beginning", s.luvsHook) { s.luvsHook(it) } }
        add(Part.Play, "Keep playing similar songs", "autoplay radio endless queue next") { Toggle("Keep playing similar songs", "When your own songs run out", s.autoplay) { s.autoplay(it) } }
        add(Part.Play, "Open the player when a song starts", "now playing full screen mini automatically list stay") { Toggle("Open the player when a song starts", "Off, the song starts and you stay where you are", s.openPlayer) { s.openPlayer(it) } }
        add(Part.Play, "Cover fills the player", "artwork full card now playing look") { Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), Alignment.Center) { SmallPlayer((app.player.song ?: app.library.recent.firstOrNull())?.art(500).orEmpty(), s.coverFull, s.wheel, s.canvas) }
            Toggle("Cover fills the player", "Off, it floats as a card. Tapping the cover switches too.", s.coverFull) { s.coverFull(it) } }
        add(Part.Play, "Click wheel", "ipod ring turn player controls now playing") { Toggle("Click wheel", "Turn it to leaf through what plays next. The middle plays.", s.wheel) { s.wheel(it) } }
        add(Part.Play, "Moving covers", "canvas video animated artwork loop") { Toggle("Moving covers", app.thrift.why(app.metered)?.takeIf { s.canvas }?.text ?: "Plays a silent loop for songs that have one. Their name and artist are looked up in public libraries.", s.canvas) { s.canvas(it) } }
        add(Part.Play, "Keep the screen on", "awake sleep lock display timeout") { Toggle("Keep the screen on", "While the player is open", s.stayOn) { s.stayOn(it) } }
        add(Part.Words, "Lyrics size", "text font big small words preview") { Sample(s); Slide("Lyrics size", (s.lyricSize - 16) / 24f, "Smaller", "Larger", { big(16 + (it * 24).roundToInt()) }, true, 12) { s.lyricSize(16 + (it * 24).roundToInt()) } }
        add(Part.Words, "Centre the lines", "center align middle left") { Toggle("Centre the lines", "", s.lyricsCentred) { s.lyricsCentred(it) } }
        add(Part.Words, "Light up word by word", "karaoke sweep highlight line") { Toggle("Light up word by word", "Off lights the whole line at once", s.lyricsByWord) { s.lyricsByWord(it) } }
        add(Part.Words, "Line spacing", "gap tight airy") { Choice("Line spacing", "", listOf(0 to "Tight", 4 to "Normal", 12 to "Airy"), { it == s.lyricsSpacing }) { s.lyricsSpacing(it) } }
        add(Part.Words, "Lyrics timing", "sync delay late early offset") { Choice("Lyrics timing", "For words that run late or early on every song", listOf(-1f to "1 s later", -.5f to "½ s later", 0f to "As written", .5f to "½ s sooner", 1f to "1 s sooner"), { it == s.lyricsDelay }) { s.lyricsDelay(it) } }
        add(Part.Words, "Follow the song", "auto scroll view") { Toggle("Follow the song", "Keeps the sung line in view", s.lyricsFollow) { s.lyricsFollow(it) } }
        add(Part.Words, "Scroll lyrics without timing", "auto plain unsynced") { Toggle("Scroll lyrics without timing", "Moves them steadily through the song", s.plainScroll) { s.plainScroll(it) } }
        add(Part.Words, "Reset lyrics settings", "default undo original") { Act(Glyph.repeat, "Reset lyrics settings", "", close = false) { s.lyricSize(24); s.lyricsCentred(false); s.lyricsByWord(true); s.lyricsSpacing(4); s.lyricsDelay(0f); s.lyricsFollow(true); s.plainScroll(true); app.say("Lyrics are back to how they started") } }
        add(Part.Voice, "Microphone in search", "voice speak button assistant") { Toggle("Microphone in search", "Say a song and it plays", s.voiceButton) { s.voiceButton(it) } }
        add(Part.Voice, "What you speak to Allegra", "listens language english tamil hindi tanglish hinglish voice") { Choice("What you speak to Allegra", "English also follows Tanglish and Hinglish, where Tamil or Hindi words are mixed in.", listOf("en" to "English or a mix", "ta" to "தமிழ்", "hi" to "हिन्दी"), { it == s.voiceLanguage }) { s.voiceLanguage(it) } }
        add(Part.Voice, "Answer out loud", "voice reply speak talk") { Toggle("Answer out loud", "A few words after the music has started", s.spokenReplies) { s.spokenReplies(it) } }
        if (app.allegra.wakeAble) add(Part.Voice, "Listen for “Allegra”", "wake word hands free microphone battery") { Toggle("Listen for “Allegra”", "Only while the app is open. The sound stays on this phone. Uses more battery.", s.wakeWord) { on -> if (!on) s.wakeWord(false) else permit(android.Manifest.permission.RECORD_AUDIO) { ok -> if (ok) s.wakeWord(true) else app.say("LuvLyrics isn’t allowed to use the microphone") } } }
        add(Part.Touch, "Display size", "text font big small zoom scale") { Choice("Display size", "", Settings.SCALES.map { it to size(it) }, { it == s.scale }) { s.scale(it) } }
        add(Part.Touch, "Vibration", "haptic touch buzz feedback") { Toggle("Vibration", "Small ticks when you hold or move something", s.haptics) { s.haptics(it) } }
        add(Part.Touch, "Less motion", "animation reduce speed fast calm") { Toggle("Less motion", "Things appear instead of moving", s.lessMotion) { s.lessMotion(it) } }
        add(Part.Taste, "Learning, history and languages", "privacy recommendation account data") { Way("Learning, history and languages", if (s.learning) "It learns from what you play" else "Learning is off", Glyph.heart, Place(Kind.Privacy)) }
        add(Part.Taste, "Backup", "restore export save move new phone password transfer") { Way("Backup", "One locked file with your library", Glyph.lock, Place(Kind.Privacy, "backup")) }
        add(Part.Taste, "ListenBrainz", "scrobble record public last.fm") { Way("ListenBrainz", app.brainz.name?.let { "Connected as $it" } ?: "Keep a public record of what you play", Glyph.clock, Place(Kind.Brainz)) }
        add(Part.Taste, "Learn from what I play", "learning recommendation taste suggestions personal stop", true) { LearnSwitch(app) }
        add(Part.Taste, "Languages", "tamil hindi english telugu malayalam songs suggestions", true) { Languages(app) }
        add(Part.Taste, "Clear searches", "delete recent search history", true) { clearing.Searches() }
        add(Part.Taste, "Clear listening history", "delete plays stats numbers", true) { clearing.Plays() }
        add(Part.Taste, "Start suggestions again", "reset clear taste forget recommendation", true) { clearing.Taste() }
        add(Part.Taste, "Make a backup", "export save new phone", true) { sealing.Make() }
        add(Part.Taste, "Bring a backup back", "restore import new phone", true) { sealing.Bring() }
        add(Part.Lists, "Library opens on", "start tab shelf songs playlists artists albums first") { Choice("Library opens on", "The first thing you see there", Settings.SHELVES.map { it to it }, { it == s.libraryShelf }) { s.libraryShelf(it) } }
        add(Part.Lists, "Hold Library to open", "shortcut playlist long press tab") { if (lists.isEmpty()) Say("Make a playlist and you can open it by holding the Library tab, or put it on the home screen widget.", Type.meta, Modifier.padding(horizontal = Gap.gutter, vertical = 8.dp), 3) else Choice("Hold Library to open", "One playlist, straight away", listOf("" to "Nothing") + lists.take(20).map { it.id to it.name }, { it == s.holdPlaylist }) { s.holdPlaylist(it) } }
        if (lists.isNotEmpty()) add(Part.Lists, "Playlists on the widget", "home screen pin shortcut") { Choice("Playlists on the widget", "Up to four", lists.take(20).map { it.id to it.name }, { it in s.pinned }) { id -> if (id in s.pinned) s.pinned(s.pinned - id) else if (s.pinned.size < 4) s.pinned(s.pinned + id) else app.say("Four is the most. Take one off first.") } }
        add(Part.Phone, "Name of this phone", "device rename connect") { var n by remember { mutableStateOf(filled(s.deviceName)) }; Say("Its name on your other devices", Type.row, Modifier.padding(start = Gap.gutter, top = 6.dp)); Entry(n, { n = it; s.deviceName(it.text) }, android.os.Build.MODEL) }
        add(Part.Phone, "Updates", "new version install whats new") { Way("Updates", "Version ${BuildConfig.VERSION_NAME}", Glyph.download, Place(Kind.Updates)) }
        add(Part.Phone, "Check for updates by itself", "automatic new version", true) { Toggle("Check for updates by itself", "Says so with a dot on the logo. Nothing is installed without you.", s.checkUpdates) { s.checkUpdates(it) } }
        add(Part.Phone, "About", "help problem bug report contact credits") { Way("About", "Who made it, and where to report a problem", Ion.info, Place(Kind.About), true) }
    }
}
