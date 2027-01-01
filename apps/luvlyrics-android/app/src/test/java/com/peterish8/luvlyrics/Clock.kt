package com.peterish8.luvlyrics

import androidx.compose.ui.platform.AndroidUiDispatcher
import kotlin.coroutines.ContinuationInterceptor

/**
 * Compose keeps one clock for the whole process, and Robolectric takes the phone's away after every test. A frame that was still
 * asked for then never comes, and the next test's screen would stand still. This makes it ask again.
 */
object Clock {
    fun wake() {
        val c = AndroidUiDispatcher.Main[ContinuationInterceptor]!!
        for (name in listOf("scheduledTrampolineDispatch", "scheduledFrameDispatch")) AndroidUiDispatcher::class.java.getDeclaredField(name).apply { isAccessible = true }.setBoolean(c, false)
        for (name in listOf("toRunOnFrame", "spareToRunOnFrame", "toRunTrampolined")) (AndroidUiDispatcher::class.java.getDeclaredField(name).apply { isAccessible = true }.get(c) as MutableCollection<*>).clear()
    }
}
