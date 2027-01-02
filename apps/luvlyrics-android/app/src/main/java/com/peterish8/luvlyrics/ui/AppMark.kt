package com.peterish8.luvlyrics.ui

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.peterish8.luvlyrics.R
import kotlinx.coroutines.delay

/** The launcher and the resting frame use the same photograph. Only its light moves. */
@Composable internal fun AppMark(size: Dp, modifier: Modifier = Modifier) {
    val art = ImageBitmap.imageResource(R.drawable.logo)
    if (Build.VERSION.SDK_INT < 33 || LocalMoves.current.calm) {
        Image(art, null, modifier.size(size))
    } else {
        LitHeart(art, modifier.size(size))
    }
}

@RequiresApi(33)
@Composable private fun LitHeart(art: ImageBitmap, modifier: Modifier) {
    val owner = LocalLifecycleOwner.current
    val phase = remember { mutableFloatStateOf(0f) }
    val drawn = remember { intArrayOf(0) }
    LaunchedEffect(owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val start = withInfiniteAnimationFrameNanos { it }
            var seen = -1
            while (true) {
                withInfiniteAnimationFrameNanos { phase.floatValue = Glint.at(it - start) }
                val idle = seen == drawn[0]
                seen = drawn[0]
                delay(if (idle) 400 else 40)
            }
        }
    }
    Box(modifier.drawWithCache {
        val shader = RuntimeShader(HEART)
        shader.setFloatUniform("side", size.width)
        val brush = ShaderBrush(shader)
        onDrawBehind {
            drawn[0]++
            shader.setFloatUniform("phase", phase.floatValue)
            drawImage(art, dstSize = IntSize(size.width.toInt(), size.height.toInt()))
            drawIntoCanvas { canvas ->
                if (canvas.nativeCanvas.isHardwareAccelerated) drawRect(brush, blendMode = BlendMode.Overlay)
            }
        }
    })
}

private const val HEART = """
uniform float side;
uniform float phase;
half4 main(float2 xy) {
    float2 uv = xy / side;
    float x = uv.x + 0.38 * uv.y - mix(-0.28, 1.66, phase);
    float light = exp(-32.0 * x * x) * (0.5 - 0.5 * cos(6.2831853 * phase));
    return half4(half3(0.5 + 0.24 * light), 1.0);
}
"""
