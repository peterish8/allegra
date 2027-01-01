package com.peterish8.luvlyrics.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import com.peterish8.luvlyrics.R
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin

private const val STEPS = 18

/**
 * An icon of the side bar: a clear piece of glass behind and a silver one before it. Under a finger it does what it is about.
 * [back] and [front] move a piece by how far that is, 0 to 1, and a little past it on the way home.
 */
internal enum class Glass(@param:DrawableRes val front: Int, @param:DrawableRes val light: Int) {
    Stats(R.drawable.glass_stats, R.drawable.glass_stats_light) {
        override fun DrawScope.back(k: Float, draw: DrawScope.() -> Unit) = scale(1f, 1 + .22f * k, foot()) { draw() }
        override fun DrawScope.front(k: Float, draw: DrawScope.() -> Unit) = scale(1f, 1 - .34f * k, foot()) { draw() } },
    Downloads(R.drawable.glass_downloads, R.drawable.glass_downloads_light) { override fun DrawScope.front(k: Float, draw: DrawScope.() -> Unit) = translate(0f, size.height * .13f * k) { draw() } },
    Import(R.drawable.glass_import, R.drawable.glass_import_light) { override fun DrawScope.front(k: Float, draw: DrawScope.() -> Unit) = translate(size.width * .14f * k) { draw() } },
    Friends(R.drawable.glass_friends, R.drawable.glass_friends_light) {
        override fun DrawScope.back(k: Float, draw: DrawScope.() -> Unit) = rotate(-8f * k, foot()) { draw() }
        override fun DrawScope.front(k: Float, draw: DrawScope.() -> Unit) = rotate(8f * k, foot()) { draw() } },
    Scan(R.drawable.glass_scan, R.drawable.glass_scan_light) { override fun DrawScope.front(k: Float, draw: DrawScope.() -> Unit) = translate(0f, size.height * -.2f * sin(k * 2 * PI).toFloat()) { draw() } },
    Devices(R.drawable.glass_devices, R.drawable.glass_devices_light) { override fun DrawScope.front(k: Float, draw: DrawScope.() -> Unit) = translate(size.width * .09f * k, size.height * .03f * k) { rotate(9f * k) { draw() } } },
    /** Its two knobs pass each other, so each half is drawn for itself. */
    Settings(R.drawable.glass_settings, R.drawable.glass_settings_light) { override fun DrawScope.front(k: Float, draw: DrawScope.() -> Unit) { val far = size.width * .27f * k
        clipRect(bottom = size.height / 2) { translate(-far) { draw() } }; clipRect(top = size.height / 2) { translate(far) { draw() } } } },
    About(R.drawable.glass_about, R.drawable.glass_about_light) { override fun DrawScope.front(k: Float, draw: DrawScope.() -> Unit) = translate(0f, size.height * -.12f * k) { draw() } };

    open fun DrawScope.back(k: Float, draw: DrawScope.() -> Unit) = draw()
    abstract fun DrawScope.front(k: Float, draw: DrawScope.() -> Unit)
    protected fun DrawScope.foot() = Offset(size.width / 2, size.height * .86f)
}

/** [touch] is the row it stands in: the whole row is the button. */
@Composable internal fun GlassIcon(icon: Glass, size: Dp, touch: InteractionSource) {
    val moves = LocalMoves.current; val glint = rememberGlint(icon.light, STEPS); val front = painterResource(icon.front); val k = remember { Animatable(0f) }
    // A quick tap still plays the whole of it: the way back waits for the way out.
    LaunchedEffect(touch, moves) { if (moves.calm) return@LaunchedEffect; var out: Job? = null
        touch.interactions.collect { when (it) { is PressInteraction.Press -> out = launch { k.animateTo(1f, moves.press()) }; is PressInteraction.Release, is PressInteraction.Cancel -> { val o = out; launch { o?.join(); k.animateTo(0f, moves.release()) } } } } }
    Box(Modifier.size(size).drawBehind { with(icon) { back(k.value) { with(glint) { light() } }; front(k.value) { with(front) { draw(this@front.size) }; with(glint) { light(STEPS) } } } })
}
