package com.peterish8.luvlyrics.ui

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier

/** The floor pages change on, and the page being drawn. Both are needed for a picture to travel from one page to the next. */
@OptIn(ExperimentalSharedTransitionApi::class) val LocalFloor = staticCompositionLocalOf<SharedTransitionScope?> { null }
val LocalLeaf = staticCompositionLocalOf<AnimatedVisibilityScope?> { null }

/**
 * A picture that opens a page becomes that page's own picture, and goes back to where it came from. Only the one that was
 * touched travels: the same album can be on a page twice. When it has scrolled away, the page simply fades.
 */
class Lift(val id: String, private val nav: Nav) { /** Opens [p] with the picture at [art]. */
    fun open(p: Place, art: String = "") { nav.lifted[p.key] = Nav.Lifted(id, art); nav.push(p) } }
@Composable fun rememberLift(): Lift { val nav = LocalApp.current.nav; val id = rememberSaveable { java.util.UUID.randomUUID().toString() }; return Lift(id, nav) }

/** The touched end of the journey: [place] is what a tap here opens. */
@Composable fun Modifier.leaves(lift: Lift, place: Place?): Modifier = if (place == null || LocalApp.current.nav.lifted[place.key]?.id != lift.id) this else travels(place.key)
/** The far end: this is the picture of the page [key]. */
@Composable fun Modifier.lands(key: String): Modifier = if (key in LocalApp.current.nav.lifted) travels(key) else this

@OptIn(ExperimentalSharedTransitionApi::class) @Composable private fun Modifier.travels(key: String): Modifier {
    val floor = LocalFloor.current; val leaf = LocalLeaf.current; if (floor == null || leaf == null || LocalMoves.current.calm) return this
    return with(floor) { sharedElement(rememberSharedContentState("cover:$key"), leaf, BoundsTransform { _, _ -> spring(.9f, 380f) }) }
}
