package com.peterish8.luvlyrics.play

import android.content.Context
import android.net.ConnectivityManager
import android.os.SystemClock
import androidx.media3.exoplayer.upstream.BandwidthMeter

/** What this connection has really carried, kept for this run of the app only. [Quality] decides from it. */
object Link : BandwidthMeter.EventListener {
    @Volatile var choice = QualityChoice.Auto
    @Volatile var measuredKbps: Int? = null; private set
    @Volatile private var last: Int? = null
    private val stalls = ArrayDeque<Long>()
    private var bytes = 0L

    override fun onBandwidthSample(elapsedMs: Int, bytesTransferred: Long, bitrateEstimate: Long) {
        bytes += bytesTransferred
        // The first estimate is a guess by country. Only after a real amount has arrived does it say something about this link.
        if (bytes >= 200_000) measuredKbps = (bitrateEstimate / 1000).toInt()
    }
    @Synchronized fun stalled() { stalls.addLast(SystemClock.elapsedRealtime()) }
    @Synchronized private fun recentStalls(): Int { val since = SystemClock.elapsedRealtime() - 180_000; while (stalls.isNotEmpty() && stalls.first() < since) stalls.removeFirst(); return stalls.size }
    /** Another network: what the last one carried says nothing about this one. */
    @Synchronized fun changed() { measuredKbps = null; bytes = 0; stalls.clear(); last = null }

    fun pick(context: Context): Int {
        val metered = context.getSystemService(ConnectivityManager::class.java).isActiveNetworkMetered
        return Quality.pick(choice, measuredKbps, recentStalls(), metered, last).also { last = it }
    }
}
