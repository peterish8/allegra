package com.lyricflow.app.views

import android.content.Context
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.Button
import com.lyricflow.app.modules.PlayerBridge
import expo.modules.kotlin.AppContext
import expo.modules.kotlin.viewevent.EventDispatcher
import expo.modules.kotlin.views.ExpoView
import kotlin.math.abs

/**
 * A skip button that skips on the main thread, the way the island and the notification do: a tap goes straight to
 * the queue engine, so the next song starts even while JavaScript is busy drawing. The button's look and its press
 * animation stay React Native's (the children); JavaScript hears [onSkip] afterwards and moves the screen.
 *
 * [direction] 1 skips forward, -1 back, 0 leaves the tap to JavaScript (Listen together and remote playback route
 * skips elsewhere). React Native still sees the same touch, so the JavaScript press handler must not skip as well
 * while this is on.
 *
 * While it skips, this view is the one button assistive technology sees (its [label]): TalkBack's double tap, a
 * switch or a keyboard's Enter arrive as [performClick] and skip exactly once, like a finger. The child stays out of
 * the accessibility tree and keyboard focus then, because its own handler does nothing while this is on.
 */
class NativeSkipView(context: Context, appContext: AppContext) : ExpoView(context, appContext) {
    var direction = 0
        set(value) {
            field = value
            applyRole()
        }

    var label: String? = null
        set(value) {
            field = value
            contentDescription = value
        }

    private val onSkip by EventDispatcher<Map<String, Any>>()
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var tracking = false

    // React Native places the button (its children) itself, with the slop padding the wrapper asks for. ExpoView is a
    // LinearLayout, which would lay the child out again from its own origin and ignore that padding, leaving the icon
    // off-centre in its slot (a few dp left on the mini player). Like ReactViewGroup, leave the placement alone.
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), MeasureSpec.getSize(heightMeasureSpec))
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) = Unit

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        val handled = super.dispatchTouchEvent(ev)
        if (direction == 0) return handled
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                tracking = true
                downX = ev.x
                downY = ev.y
            }
            MotionEvent.ACTION_MOVE ->
                if (abs(ev.x - downX) > slop || abs(ev.y - downY) > slop) tracking = false
            MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_CANCEL -> tracking = false
            MotionEvent.ACTION_UP -> {
                val tap = tracking && ev.eventTime - ev.downTime < ViewConfiguration.getLongPressTimeout() &&
                    ev.x >= 0 && ev.y >= 0 && ev.x <= width && ev.y <= height
                tracking = false
                if (tap) performClick()
            }
        }
        return true
    }

    init {
        applyRole()
    }

    // Clickable is for TalkBack and keyboards. Touches are judged in dispatchTouchEvent above, so View's own touch
    // handling must not turn the same release into a second click.
    override fun onTouchEvent(event: MotionEvent): Boolean = false

    /** A finger (above), TalkBack, a switch or a keyboard: each is one click and one skip. */
    override fun performClick(): Boolean {
        super.performClick()
        if (direction != 0) skip()
        return true
    }

    override fun getAccessibilityClassName(): CharSequence =
        if (direction != 0) Button::class.java.name else super.getAccessibilityClassName()

    override fun addChildrenForAccessibility(outChildren: ArrayList<View>) {
        // Only the wrapper is the button while it skips; otherwise the child is reached as usual.
        if (direction == 0) super.addChildrenForAccessibility(outChildren)
    }

    private fun applyRole() {
        val active = direction != 0
        isClickable = active
        isFocusable = active
        importantForAccessibility = if (active) IMPORTANT_FOR_ACCESSIBILITY_YES else IMPORTANT_FOR_ACCESSIBILITY_AUTO
        descendantFocusability = if (active) ViewGroup.FOCUS_BLOCK_DESCENDANTS else ViewGroup.FOCUS_AFTER_DESCENDANTS
    }

    private fun skip() {
        val dir = direction
        // Null: no queue engine (Android reclaimed the service). JavaScript was told and restores the queue first,
        // so this view reports nothing and the skip happens once, there.
        val moved = PlayerBridge.skip(dir) ?: return
        onSkip(mapOf("direction" to dir, "moved" to moved))
    }
}
