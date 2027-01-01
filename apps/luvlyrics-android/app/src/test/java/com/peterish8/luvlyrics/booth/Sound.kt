package com.peterish8.luvlyrics.booth

import android.content.ComponentName
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.media3.common.C
import androidx.media3.session.MediaSession
import androidx.work.Configuration
import androidx.work.WorkManager
import com.peterish8.luvlyrics.play.PlayService
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.shadows.ShadowNetworkCapabilities

/** Gives a test phone internet and the app's own player service, handed out when the app asks for it. Call it before the first screen opens, and
 * [ServiceController.destroy] what it answers at the end, or the next test in this process finds its music session taken. */
fun sound(): ServiceController<PlayService> { val context = RuntimeEnvironment.getApplication(); runCatching { WorkManager.initialize(context, Configuration.Builder().build()) }
    val net = context.getSystemService(ConnectivityManager::class.java); val can = ShadowNetworkCapabilities.newInstance(); shadowOf(can).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET); shadowOf(net).setNetworkCapabilities(net.activeNetwork, can)
    val name = ComponentName(context, PlayService::class.java); val made = Robolectric.buildService(PlayService::class.java).create()
    // Pretended loudspeakers swallow a whole song in a second. Without a sound track the player keeps time by the clock.
    (PlayService::class.java.getDeclaredField("session").apply { isAccessible = true }.get(made.get()) as MediaSession).player.let { it.trackSelectionParameters = it.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true).build() }
    shadowOf(context).setComponentNameAndServiceForBindService(name, made.get().onBind(Intent("androidx.media3.session.MediaSessionService"))); return made }
