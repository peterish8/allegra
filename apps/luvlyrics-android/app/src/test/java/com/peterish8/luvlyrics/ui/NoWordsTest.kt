package com.peterish8.luvlyrics.ui

import android.app.Application
import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** [EasyTest] only sees this page when the search for the words has failed in time, so its largest text is looked at here every time. */
@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(application = Application::class, qualifiers = "w360dp-h740dp-420dpi")
class NoWordsTest {
    // The empty screen the page is drawn on is not one of the app's own.
    init { val app = RuntimeEnvironment.getApplication(); shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(app, ComponentActivity::class.java)) }
    @get:Rule val rule = createComposeRule()

    @Test fun `both ways on can be read with the largest text`() {
        rule.setContent { CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) { Box(Modifier.size(360.dp, 740.dp)) { NoWords(true, {}, {}) } } }
        for (words in listOf("Add lyrics", "Try again")) {
            val laid = ArrayList<TextLayoutResult>(); rule.onNodeWithText(words, useUnmergedTree = true).fetchSemanticsNode().config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(laid)
            val l = laid.single(); assertFalse("“$words” is cut off", (0 until l.lineCount).any(l::isLineEllipsized))
        }
    }
}
