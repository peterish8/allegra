package com.peterish8.luvlyrics.ui

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import com.peterish8.luvlyrics.App
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/** The floor pages change on, and the page being drawn. Both are needed for a picture to travel from one page to the next. */
@OptIn(ExperimentalSharedTransitionApi::class) val LocalFloor = staticCompositionLocalOf<SharedTransitionScope?> { null }
val LocalLeaf = staticCompositionLocalOf<AnimatedVisibilityScope?> { null }
/**
 * False for the first page of a tab that is kept while another one is open. Nothing on it may move, listen for back or hold the
 * keyboard then. It is handed on as a state, so a page that falls asleep or wakes is not built again for it.
 */
val LocalAwake = staticCompositionLocalOf<State<Boolean>> { mutableStateOf(true) }
/** Runs [go] when the page goes out of sight, for what must not change while somebody looks at it. */
@Composable fun OnLeave(go: suspend () -> Unit) { val awake = LocalAwake.current; val run by rememberUpdatedState(go); LaunchedEffect(awake) { snapshotFlow { awake.value }.collectLatest { if (!it) run() } } }
/** Runs [go] when the page comes into sight, and stops it when that ends. */
@Composable fun OnShow(vararg keys: Any?, go: suspend () -> Unit) { val awake = LocalAwake.current; LaunchedEffect(awake, *keys) { snapshotFlow { awake.value }.collectLatest { if (it) go() } } }

/**
 * A picture that opens a page becomes that page's own picture, and goes back to where it came from. Only the one that was
 * touched travels: the same album can be on a page twice. When it has scrolled away, the page simply fades.
 */
class Lift(val id: String, private val app: App) {
    /** Opens [p] with the picture that was on show, at [art]. The picture gets one frame to say where it is before it leaves. */
    fun open(p: Place, art: String = "") { val nav = app.nav; nav.lifted[p.key] = Nav.Lifted(id, art); app.scope.launch(app.uiClock) { withFrameNanos { }; nav.push(p) } }
}
/** [name] is for a place that is the only one of its kind on its page, such as a playlist in Library: it is found again however the page was rebuilt. */
@Composable fun rememberLift(name: String? = null): Lift { val app = LocalApp.current; val made = rememberSaveable { java.util.UUID.randomUUID().toString() }; val id = name ?: made; return remember(id) { Lift(id, app) } }

/** The touched end of the journey: [place] is what a tap here opens. */
@Composable fun Modifier.leaves(lift: Lift, place: Place?): Modifier = if (place == null || LocalApp.current.nav.lifted[place.key]?.id != lift.id) this else travels(place.key)
/** The far end: this is the picture of the page [key]. */
@Composable fun Modifier.lands(key: String): Modifier = if (key in LocalApp.current.nav.lifted) travels(key) else this

@OptIn(ExperimentalSharedTransitionApi::class) @Composable private fun Modifier.travels(key: String): Modifier {
    val floor = LocalFloor.current; val leaf = LocalLeaf.current; if (floor == null || LocalMoves.current.calm) return this
    val way = BoundsTransform { _, _ -> if (key == Place(Kind.Liked).key) spring(1f, 170f) else spring(.9f, 380f) }
    // A kept page has no coming and going of its own, so it says itself whether it is the one on show.
    return with(floor) { val state = rememberSharedContentState("cover:$key"); if (leaf != null) sharedElement(state, leaf, way) else sharedElementWithCallerManagedVisibility(state, LocalAwake.current.value, boundsTransform = way) }
}
