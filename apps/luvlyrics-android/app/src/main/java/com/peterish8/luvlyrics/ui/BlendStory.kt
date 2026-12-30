package com.peterish8.luvlyrics.ui

import android.view.accessibility.AccessibilityManager
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.core.countOf
import com.peterish8.luvlyrics.social.BlendDetail
import com.peterish8.luvlyrics.social.BlendText
import com.peterish8.luvlyrics.social.Blends
import com.peterish8.luvlyrics.social.Member
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private const val PAGE_MS = 5_000f
private enum class Slide { Together, Match, Change, Shared, Top, End }

/**
 * The Blend as a story, over the whole screen: five seconds to a page. Tap the right side to go on and the left to go back, hold
 * to pause, pull down or press Back to leave. It waits while the app is not in front, and for a screen reader it waits to be
 * moved. Nothing plays until Play is pressed. With reduced motion the pages only fade.
 */
@Composable fun BlendStory(d: BlendDetail, songs: List<Song>, onClose: () -> Unit) {
    val app = LocalApp.current; val moves = LocalMoves.current; val context = LocalContext.current; val density = LocalDensity.current
    val life by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    val reader = remember { context.getSystemService(AccessibilityManager::class.java)?.isTouchExplorationEnabled == true }
    // The song more than one of them brought; failing that there is no such page.
    val shared = remember(d) { d.tracks.firstOrNull { !it.discovery && it.of.size > 1 } }
    val slides = remember(d, songs) { listOfNotNull(Slide.Together, d.match?.let { Slide.Match }, d.change?.let { Slide.Change }, shared?.let { Slide.Shared }, Slide.Top.takeIf { songs.size >= 3 }, Slide.End) }
    var page by remember { mutableIntStateOf(0) }; var held by remember { mutableStateOf(false) }; var pulling by remember { mutableStateOf(false) }; var played by remember { mutableFloatStateOf(0f) }
    val at = page.coerceIn(0, slides.lastIndex)
    fun go(by: Int): Boolean { val to = (page.coerceIn(0, slides.lastIndex) + by).coerceIn(0, slides.lastIndex); page = to; played = 0f; return true }
    fun play(from: Int) { app.player.play(songs, from, d.name) }
    val running = !held && !pulling && !reader && life.isAtLeast(Lifecycle.State.RESUMED)
    // Counted frame by frame: a pause keeps its place, and the phone's animation switch does not skip pages.
    LaunchedEffect(at, running) {
        if (!running) return@LaunchedEffect
        var last = withFrameMillis { it }
        while (played < 1f) { val now = withFrameMillis { it }; played = (played + (now - last) / PAGE_MS).coerceAtMost(1f); last = now }
        if (at < slides.lastIndex) go(1)
    }

    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        // A window of its own starts from the phone's sizes; keep the listener's.
        CompositionLocalProvider(LocalDensity provides density) {
            val run = rememberCoroutineScope(); val pull = remember { Animatable(0f) }
            val art = songs.firstOrNull()?.art(150)
            val glow = Glow.light(art) ?: Glow.Light(Color(0xFF8C8C8C), Color(0xFF606060))
            // The same lights through the whole story: apart, then into each other, then down to the foot where they light the songs.
            val apart = remember { Animatable(1f) }; val low = remember { Animatable(0f) }; val slow = remember { androidx.compose.animation.core.spring<Float>(1f, 60f) }
            LaunchedEffect(at) { val s = slides[at]; launch { apart.animateTo(if (s == Slide.Together) 1f else if (s == Slide.Match) (100 - (d.match ?: 0)) / 130f else .25f, if (moves.calm) moves.fade() else slow) }; low.animateTo(if (s == Slide.Together || s == Slide.Match) 0f else 1f, if (moves.calm) moves.fade() else slow) }
            Box(Modifier.fillMaxSize().graphicsLayer { val k = (pull.value / size.height).coerceIn(0f, 1f); if (moves.calm) alpha = 1 - k else translationY = pull.value }
                .background(Ink.ground).drawBehind { tasteField(glow, d.members.size, apart.value, low.value) }
                .pointerInput(Unit) {
                    detectVerticalDragGestures(onDragStart = { pulling = true },
                        onDragEnd = { pulling = false; if (pull.value > 120.dp.toPx()) onClose() else run.launch { pull.animateTo(0f, moves.settle()) } },
                        onDragCancel = { pulling = false; run.launch { pull.animateTo(0f, moves.settle()) } }) { c, by -> c.consume(); val to = (pull.value + by).coerceAtLeast(0f); run.follow { pull.snapTo(to) } }
                }
                .pointerInput(slides.size) {
                    detectTapGestures(onPress = { held = true; tryAwaitRelease(); held = false }, onLongPress = { }, onTap = { go(if (it.x < size.width / 3) -1 else 1) })
                }
                .semantics {
                    contentDescription = "Blend story, page ${at + 1} of ${slides.size}"
                    customActions = listOf(CustomAccessibilityAction("Next page") { go(1) }, CustomAccessibilityAction("Previous page") { go(-1) })
                }
                .statusBarsPadding().navigationBarsPadding()) {
                key(at) {
                    val seen = remember { Animatable(0f) }; LaunchedEffect(Unit) { seen.animateTo(1f, moves.fade()) }
                    Column(Modifier.fillMaxSize().graphicsLayer { alpha = seen.value.coerceIn(0f, 1f); translationY = if (moves.calm) 0f else (1 - seen.value) * 24.dp.toPx() }.padding(horizontal = 32.dp, vertical = 64.dp),
                        Arrangement.spacedBy(16.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
                        when (slides[at]) {
                            Slide.Together -> {
                                Faces(d.members)
                                Words("Your Blend"); Big(d.name)
                                Words("${countOf(d.tracks.size, "song")}, made from ${if (d.members.size > 2) "all of you" else "both of you"}.")
                            }
                            Slide.Match -> {
                                val match = d.match ?: 0; val count = remember { Animatable(if (moves.calm) 1f else 0f) }
                                LaunchedEffect(Unit) { count.animateTo(1f, moves.open()) }
                                Words(if (d.members.size > 2) "Group match" else "Taste match")
                                Say("${(match * count.value.coerceIn(0f, 1f)).roundToInt()}%", type(112, FontWeight.Bold).copy(fontFeatureSettings = "tnum"), Modifier.semantics { contentDescription = "$match percent" })
                                if (d.lowConfidence) Words(BlendText.LOW)
                            }
                            Slide.Change -> d.change?.let { val said = BlendText.change(it, d.tracks)
                                Words("Since last time"); Say("${if (it.up) "+" else "−"}${it.points}", type(112, FontWeight.Bold), Modifier.clearAndSetSemantics { }); Say(said.substringAfter(": ").replaceFirstChar(Char::uppercase), type(22, FontWeight.SemiBold, line = 30f, align = TextAlign.Center), Modifier.semantics { contentDescription = said }, 5) }
                            Slide.Shared -> shared?.let { t ->
                                Words("A song you share")
                                Cover(t.song.art(500), 240.dp, corner = Bend.sheet, first = t.song.art(150))
                                Big(t.song.name); Words(t.song.by); Words("From ${BlendText.from(t, d.members)}")
                                Pill("Play this song", main = true, icon = Glyph.play) { play(songs.indexOfFirst { it.ref == t.song.ref }.coerceAtLeast(0)) }
                            }
                            Slide.Top -> {
                                Words("Top of today’s mix")
                                songs.take(5).forEachIndexed { i, s ->
                                    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                                        Say("${i + 1}", Type.section.copy(color = Ink.soft)); Cover(s.art(150), 52.dp)
                                        Column(Modifier.weight(1f)) { Say(s.name, Type.rowOn); Say(s.by, Type.meta) }
                                    }
                                }
                            }
                            Slide.End -> {
                                Words("That’s your Blend"); Big("Press play and hear it together.")
                                Pill("Play", Modifier.fillMaxWidth(), main = true, enabled = songs.isNotEmpty(), icon = Glyph.play) { play(0); onClose() }
                                // The share sheet lives in the window underneath, so the story closes first.
                                Pill("Invite a friend", Modifier.fillMaxWidth(), icon = Glyph.share) { onClose(); app.scope.launch { invite(app, Blends(app.api), d.id) } }
                            }
                        }
                    }
                }
                Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 8.dp)) {
                    Row(Modifier.fillMaxWidth().padding(end = 8.dp).height(3.dp).drawBehind {
                        val space = 4.dp.toPx(); val w = (size.width - space * (slides.size - 1)) / slides.size; val r = CornerRadius(size.height / 2)
                        for (i in slides.indices) {
                            val x = i * (w + space); drawRoundRect(Color.White.copy(alpha = .24f), Offset(x, 0f), Size(w, size.height), r)
                            val full = if (i < at) 1f else if (i == at) played else 0f
                            if (full > 0f) drawRoundRect(Ink.text, Offset(x, 0f), Size(w * full, size.height), r)
                        }
                    }) {}
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Say(d.name, Type.rowOn, Modifier.weight(1f)); IconKey(Glyph.close, "Close story", onClick = onClose) }
                }
            }
        }
    }
}

@Composable private fun Words(text: String) = Say(text, Type.row.copy(color = Color.White.copy(alpha = .78f), textAlign = TextAlign.Center), lines = 4)
@Composable private fun Big(text: String) = Title(text, style = type(30, FontWeight.Bold, align = TextAlign.Center))
/** Initials on discs, overlapping. Never a photo. */
@Composable private fun Faces(members: List<Member>) = Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
    val size = if (members.size > 2) 64.dp else 104.dp
    for (m in members) Box(Modifier.size(size).clip(CircleShape).background(Color.Black.copy(alpha = .42f)).rim(100.dp).semantics(true) { contentDescription = m.name }, Alignment.Center) {
        Say(m.initials, type(if (members.size > 2) 22 else 34, FontWeight.Bold))
    }
}
