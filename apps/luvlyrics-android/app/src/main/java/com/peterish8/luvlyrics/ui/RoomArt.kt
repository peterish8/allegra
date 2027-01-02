package com.peterish8.luvlyrics.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

internal val roomColours = listOf(Color(0xFF77BCFF), Color(0xFF62E6BD), Color(0xFFB397FF), Color(0xFFFFCB73), Color(0xFFFF859F))
private val marks = listOf(Glyph.heart, Glyph.disc, Glyph.mic, Glyph.moon, Glyph.radio, Glyph.person)
private val labels = listOf("Heart", "Record", "Mic", "Moon", "Radio", "People")
private val shades = listOf("Sky", "Mint", "Lilac", "Honey", "Rose")

/** One phase per visible shelf. The shader never subscribes to a room or reads the player. */
internal val LocalRoomPhase = androidx.compose.runtime.compositionLocalOf<androidx.compose.runtime.State<Float>?> { null }

@Composable internal fun RoomMotion(content: @Composable () -> Unit) {
    val calm = LocalMoves.current.calm
    val phase = androidx.compose.runtime.remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    androidx.compose.runtime.LaunchedEffect(calm) {
        if (calm || android.os.Build.VERSION.SDK_INT < 33) {
            phase.floatValue = 0f
            return@LaunchedEffect
        }
        while (true) {
            androidx.compose.animation.core.withInfiniteAnimationFrameNanos { phase.floatValue = Glint.at(it) }
            kotlinx.coroutines.delay(48)
        }
    }
    androidx.compose.runtime.CompositionLocalProvider(LocalRoomPhase provides phase, content = content)
}

@Composable internal fun GlassMark(icon: Int, colour: Int, size: Dp) {
    val tint = roomColours[colour]
    val phase = LocalRoomPhase.current
    Box(Modifier.size(size).clip(CircleShape)
        .background(Brush.verticalGradient(listOf(tint.copy(alpha = .9f), tint.copy(alpha = .18f), tint.copy(alpha = .72f))))
        .then(if (android.os.Build.VERSION.SDK_INT >= 33 && phase != null) Modifier.lens(tint, phase) else Modifier)
        .border(1.dp, Brush.linearGradient(listOf(Color.White.copy(alpha = .9f), tint.copy(alpha = .4f), Color.White.copy(alpha = .6f))), CircleShape),
        Alignment.Center) {
        Icon(marks[icon], size * .46f, Color.White, fill = icon == 0)
    }
}

@androidx.annotation.RequiresApi(33)
private fun Modifier.lens(tint: Color, phase: androidx.compose.runtime.State<Float>) =
    drawWithCache {
        val glass = android.graphics.RuntimeShader(LENS)
        glass.setFloatUniform("tint", tint.red, tint.green, tint.blue)
        glass.setFloatUniform("side", size.width)
        val brush = androidx.compose.ui.graphics.ShaderBrush(glass)
        onDrawBehind {
            glass.setFloatUniform("phase", phase.value)
            drawIntoCanvas { canvas ->
                if (canvas.nativeCanvas.isHardwareAccelerated) drawRect(brush)
            }
        }
    }

// The highlight follows a circular path. The thin inner rim stays clear at small sizes.
private const val LENS = """
uniform float side;
uniform float3 tint;
uniform float phase;
half4 main(float2 at) {
    float2 p = at * (2.0 / side) - 1.0;
    float rr = min(dot(p,p), 1.0);
    float3 n = float3(p, sqrt(max(0.0, 1.0 - rr)));
    float angle = phase * 6.2831853;
    float3 lamp = normalize(float3(0.55 * sin(angle) - 0.35, -0.84, 0.28 + 0.2 * cos(angle)));
    float gleam = pow(max(0.0, dot(n, lamp)), 18.0);
    float rim = smoothstep(0.68, 1.0, rr);
    float3 base = tint * (0.21 + 0.55 * rim + 0.19 * p.y);
    float3 reflected = base + (0.78 * gleam + 0.17 * rim) * float3(1.0, 0.97, 0.92);
    return half4(half3(reflected), 0.91);
}
"""

@Composable internal fun RoomStyles(icon: Int, colour: Int, mark: (Int) -> Unit, paint: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = Gap.gutter).frost().padding(vertical = 10.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            marks.forEachIndexed { i, path ->
                Box(Modifier.size(48.dp).semantics { selected = i == icon }.press(labels[i], CircleShape, role = Role.RadioButton) { mark(i) }
                    .background(if (i == icon) Ink.text else Color.Transparent, CircleShape), Alignment.Center) {
                    Icon(path, 24.dp, if (i == icon) Ink.ground else Ink.text)
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            roomColours.forEachIndexed { i, tint ->
                Box(Modifier.size(48.dp).semantics { selected = i == colour }.press(shades[i], CircleShape, role = Role.RadioButton) { paint(i) }.padding(6.dp)
                    .then(if (colour == i) Modifier.border(2.dp, Ink.text, CircleShape) else Modifier)
                    .padding(4.dp).background(tint, CircleShape))
            }
        }
    }
}
