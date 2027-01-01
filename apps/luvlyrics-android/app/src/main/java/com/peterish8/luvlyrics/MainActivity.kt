package com.peterish8.luvlyrics

import android.Manifest
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import com.peterish8.luvlyrics.core.Rescue
import com.peterish8.luvlyrics.ui.Deck
import com.peterish8.luvlyrics.ui.Room

/** The one screen of the app. */
class MainActivity : ComponentActivity() {
    private val app get() = application as App
    private var answer: ((Boolean) -> Unit)? = null
    private val ask = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted -> answer?.invoke(granted); answer = null }

    override fun onCreate(savedInstanceState: Bundle?) {
        Rescue.install(this)
        enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT))
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
        val cold = savedInstanceState == null
        // Crashed just after opening, twice running: a plain screen that can get past it comes instead of this one.
        if (cold && Rescue.trapped(this) && Rescue.show(this)) return finish()
        Rescue.stay = fresh
        app.restore()
        // A link or the notification says where to go, and that beats the last screen.
        if (cold) open(intent)
        setContent { Room(app, reveal = cold, permit = ::permit, ready = { reportFullyDrawn(); app.start(); window.decorView.postDelayed({ Rescue.settle(applicationContext) }, Rescue.EARLY_MS) }) }
    }
    /** A page broke: a new screen takes this one's place, in the same process, so the player never notices. */
    private val fresh: () -> Boolean = { !isFinishing && app.trouble.met(app.nav) { app.say(it) } && Handler(Looper.getMainLooper()).post { recreate() } }
    override fun onDestroy() { if (Rescue.stay === fresh) Rescue.stay = null; super.onDestroy() }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); setIntent(intent); open(intent) }
    override fun onStart() { super.onStart(); app.inFront = true; app.lookAtNetwork() }
    override fun onStop() { super.onStop(); app.inFront = false; app.remember() }

    /** Opened again from the list of recent apps, Android hands back the link of last time. That song was already played. */
    private fun open(intent: Intent?) { if (((intent?.flags ?: 0) and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0) return; when (intent?.action) { OPEN_PLAYER -> app.nav.deck(Deck.Player); Intent.ACTION_VIEW -> intent.dataString?.let(app.share::open) } }

    /** Asks for a permission at the moment it is needed, never at the start. */
    private fun permit(permission: String, then: (Boolean) -> Unit) { if (permission == Manifest.permission.POST_NOTIFICATIONS && Build.VERSION.SDK_INT < 33) return then(true); answer = then; ask.launch(permission) }

    companion object { const val OPEN_PLAYER = "com.peterish8.luvlyrics.OPEN_PLAYER" }
}
