package com.lyricflow.app.views

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.SystemClock
import android.util.Log
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.accessibility.AccessibilityNodeInfo
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.lyricflow.app.BuildConfig
import com.lyricflow.app.modules.PlayerBridge
import com.lyricflow.app.playback.resumePlayback
import com.lyricflow.app.playback.showsPlaying
import expo.modules.kotlin.AppContext
import expo.modules.kotlin.viewevent.EventDispatcher
import expo.modules.kotlin.views.ExpoView
import kotlin.math.abs

/** App transport uses the same main-thread player as the island, including its icon and accessibility state. */
class NativeTransportView(context: Context, appContext: AppContext) : ExpoView(context, appContext) {
    var plain = false
        set(value) { field = value; invalidate() }
    var tint = android.graphics.Color.WHITE
        set(value) { field = value; invalidate() }
    var surface = android.graphics.Color.TRANSPARENT
        set(value) { field = value; invalidate() }
    var glyphDp = 26f
        set(value) { field = value; invalidate() }
    var pressDuration = 100L
    var reduceMotion = false
    /** The app's own status says loading: the song is still being fetched before Media3 has it to buffer. */
    var appLoading = false
        set(value) { field = value; updateState() }
    private var observed: ExoPlayer? = null
    private var face = TransportFace.PLAY
    private var downX = 0f
    private var downY = 0f
    private var tracking = false
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val onFallback by EventDispatcher<Map<String, Any>>()
    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) { updateState() }
    }

    init {
        setWillNotDraw(false)
        isClickable = true
        isFocusable = true
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
    }

    fun refresh() {
        val player = PlayerBridge.getPlayer()
        if (observed !== player) {
            observed?.removeListener(listener)
            observed = player
            observed?.addListener(listener)
        }
        updateState()
    }
    private fun updateState() {
        val player = observed
        face = if (player == null) TransportFace.PLAY
        else TransportFace.of(showsPlaying(player), player.playbackState == Player.STATE_BUFFERING, appLoading)
        contentDescription = face.label
        invalidate()
    }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); refresh() }
    override fun onDetachedFromWindow() {
        observed?.removeListener(listener)
        observed = null
        tracking = false
        // A press cut off by detaching must not come back shrunk or faded when the view is reused.
        animate().cancel()
        scaleX = 1f
        scaleY = 1f
        alpha = 1f
        super.onDetachedFromWindow()
    }
    /** Pressed: a small scale, or only a fade when reduced motion is on. Released or cancelled: back to rest. */
    private fun pressFeedback(down: Boolean) {
        val a = animate().setDuration(pressDuration)
        if (reduceMotion) a.alpha(if (down) PRESSED_ALPHA else 1f).scaleX(1f).scaleY(1f)
        else a.scaleX(if (down) PRESSED_SCALE else 1f).scaleY(if (down) PRESSED_SCALE else 1f).alpha(1f)
        a.start()
    }
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), MeasureSpec.getSize(heightMeasureSpec))
    }
    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) = Unit
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        if (!plain) {
            paint.color = surface
            canvas.drawCircle(cx, cy, minOf(cx, cy), paint)
        }
        paint.color = tint
        val size = glyphDp * resources.displayMetrics.density
        if (face.loading) {
            // A still ring: present but quiet, the same under reduced motion (nothing spins).
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = size * 0.07f
            paint.alpha = LOADING_RING_ALPHA
            canvas.drawCircle(cx, cy, size * 0.72f, paint)
            paint.style = Paint.Style.FILL
            paint.color = tint
        }
        if (face.showsPause) {
            val bar = size * 0.2f
            val gap = size * 0.12f
            canvas.drawRoundRect(RectF(cx - gap - bar, cy - size * 0.38f, cx - gap, cy + size * 0.38f), bar * 0.15f, bar * 0.15f, paint)
            canvas.drawRoundRect(RectF(cx + gap, cy - size * 0.38f, cx + gap + bar, cy + size * 0.38f), bar * 0.15f, bar * 0.15f, paint)
        } else {
            val path = Path()
            path.moveTo(cx - size * 0.26f, cy - size * 0.4f)
            path.lineTo(cx + size * 0.42f, cy)
            path.lineTo(cx - size * 0.26f, cy + size * 0.4f)
            path.close()
            canvas.drawPath(path, paint)
        }
    }
    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.className = "android.widget.Button"
        info.isClickable = true
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK)
    }
    override fun performClick(): Boolean {
        super.performClick()
        val started = SystemClock.uptimeMillis()
        refresh()
        val player = observed
        if (player == null) { onFallback(emptyMap()); return true }
        if (showsPlaying(player)) player.pause() else resumePlayback(player)
        updateState()
        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        if (BuildConfig.DEBUG) Log.d("NativeTransport", "toggle applied in ${SystemClock.uptimeMillis() - started}ms")
        return true
    }
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                tracking = true; downX = event.x; downY = event.y
                pressFeedback(true)
                return true
            }
            MotionEvent.ACTION_MOVE -> if (abs(event.x - downX) > slop || abs(event.y - downY) > slop) tracking = false
            MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_CANCEL -> { tracking = false; pressFeedback(false) }
            MotionEvent.ACTION_UP -> {
                val tap = tracking && event.eventTime - event.downTime < ViewConfiguration.getLongPressTimeout() && event.x >= 0 && event.y >= 0 && event.x <= width && event.y <= height
                tracking = false
                pressFeedback(false)
                if (tap) performClick()
            }
        }
        return true
    }

    private companion object {
        const val PRESSED_SCALE = 0.94f
        const val PRESSED_ALPHA = 0.6f
        const val LOADING_RING_ALPHA = 90
    }
}
