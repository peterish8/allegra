package com.peterish8.luvlyrics.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import com.peterish8.luvlyrics.R

/** The app's own mark: a heart of glass that listens. It is made of light alone, so it belongs on black. */
@Composable internal fun AppMark(size: Dp, modifier: Modifier = Modifier) { val glint = rememberGlint(R.drawable.logo_light, 36); val still = painterResource(R.drawable.logo)
    Box(modifier.size(size).drawBehind { if (glint.sheet == null) with(still) { draw(this@drawBehind.size) }; with(glint) { light() } }) }
