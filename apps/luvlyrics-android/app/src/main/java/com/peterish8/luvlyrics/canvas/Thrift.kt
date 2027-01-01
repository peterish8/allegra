package com.peterish8.luvlyrics.canvas

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.os.PowerManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat

/** Whether this phone is saving battery or data. Then everything that only decorates rests, and Settings says why. */
class Thrift(context: Context) {
    enum class Saving(val text: String) { Battery("Resting while the phone saves battery."), Data("Resting while the phone saves mobile data.") }
    private val power = context.getSystemService(PowerManager::class.java); private val net = context.getSystemService(ConnectivityManager::class.java)
    /** The phone saves battery: no light moves by itself. */
    var battery by mutableStateOf(false); private set
    private var data by mutableStateOf(false)
    init {
        read(); val told = object : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) = read() }
        ContextCompat.registerReceiver(context, told, IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED).apply { addAction(ConnectivityManager.ACTION_RESTRICT_BACKGROUND_CHANGED) }, ContextCompat.RECEIVER_NOT_EXPORTED)
    }
    private fun read() { battery = power.isPowerSaveMode; data = net.restrictBackgroundStatus == ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED }
    /** Why a moving cover should not play now, or null. Saving data only matters where data costs something. */
    fun why(metered: Boolean) = why(battery, data, metered)
    companion object { fun why(battery: Boolean, data: Boolean, metered: Boolean) = if (battery) Saving.Battery else if (data && metered) Saving.Data else null }
}
