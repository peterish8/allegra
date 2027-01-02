package com.peterish8.luvlyrics.play

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioDeviceCallback
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.roundToInt

/**
 * What the listener's own ears say about playing in step: a speaker, and a Bluetooth one above all, adds a wait of its own that
 * Android cannot tell. Each output keeps its own number, so headphones do not spoil what was set for the speaker.
 */
class Late(context: Context) {
    private val box = context.getSharedPreferences("late", Context.MODE_PRIVATE)
    private val audio = context.getSystemService(AudioManager::class.java)
    private var route = ""
    private var held by mutableStateOf(0)
    /** Milliseconds this output plays later than it would by itself. Less than 0 is earlier. */
    val ms: Int get() { look(); return held }
    /** Positive is an intentional delay. The player seeks earlier by the same amount. */
    val shift: Double get() = ms / 1000.0

    fun mediaAt(roomSeconds: Double) = mediaAt(roomSeconds, ms)

    fun observe(): () -> Unit {
        val manager = audio ?: return {}
        val callback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) = look(force = true)
            override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) = look(force = true)
        }
        manager.registerAudioDeviceCallback(callback, Handler(Looper.getMainLooper()))
        return { manager.unregisterAudioDeviceCallback(callback) }
    }

    private var looked = 0L
    /** Asked at most twice a second: this is read while the sound is being held in place. */
    private fun look(force: Boolean = false) {
        val now = android.os.SystemClock.elapsedRealtime()
        if (!force && route.isNotEmpty() && now - looked < 500) return
        looked = now
        val outputs = audio?.getDevices(AudioManager.GET_DEVICES_OUTPUTS).orEmpty()
        val to = routeOf(outputs.map { device ->
            val address = if (Build.VERSION.SDK_INT >= 28) device.address else ""
            device.type to address.ifBlank { device.id.toString() }
        })
        if (to != route) { route = to; held = box.getInt(to, 0) }
    }
    fun change(by: Int) { look(); held = moved(held, by); box.edit().putInt(route, held).apply() }

    companion object {
        const val STEP = 20
        internal fun mediaAt(roomSeconds: Double, delayMs: Int) = (roomSeconds - delayMs / 1000.0).coerceAtLeast(0.0)
        private const val MOST = 800
        fun moved(from: Int, by: Int) = ((from + by) / STEP.toDouble()).roundToInt().times(STEP).coerceIn(-MOST, MOST)
        private val WIRED = setOf(AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_DEVICE)
        private val AIR = setOf(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_BLE_SPEAKER)
        /** Android sends music to Bluetooth first, then to a cable, then to its own speaker. */
        fun routeOf(outputs: List<Pair<Int, String>>): String = outputs.firstOrNull { it.first in AIR }?.let { "air:${it.second}" } ?: if (outputs.any { it.first in WIRED }) "wire" else "speaker"
    }
}
