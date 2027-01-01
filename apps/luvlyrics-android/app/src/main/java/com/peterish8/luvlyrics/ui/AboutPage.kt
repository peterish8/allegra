package com.peterish8.luvlyrics.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.peterish8.luvlyrics.BuildConfig
import com.peterish8.luvlyrics.core.Feedback
import com.peterish8.luvlyrics.core.Rescue
import com.peterish8.luvlyrics.data.ApiProblem
import com.peterish8.luvlyrics.data.answer
import com.peterish8.luvlyrics.data.http
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

private const val WEBSITE = "https://prathick.vercel.app"
private const val INSTAGRAM = "yourboy_prats"
/** A UPI address such as name@okaxis. The coffee row shows only once one is set. */
private const val UPI = ""

/** Who made it, where to say what broke, and which version this is. */
@Composable fun AboutPage(key: String) {
    val app = LocalApp.current
    var message by rememberSaveable { mutableStateOf("") }; var contact by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }; var said by remember { mutableStateOf<String?>(null) }; var sent by remember { mutableStateOf(false) }
    val crash = remember { Rescue.details(app) }
    fun send() {
        said = Feedback.problem(message, contact); if (said != null || busy) return
        busy = true
        app.scope.launch {
            try {
                val body = Feedback.body(message, contact, BuildConfig.VERSION_NAME, Build.VERSION.SDK_INT).toString().toRequestBody("application/json".toMediaType())
                val (code, text) = http.newBuilder().callTimeout(12, TimeUnit.SECONDS).build().answer(Request.Builder().url(Feedback.URL).post(body).build())
                val ok = code in 200..299 && runCatching { JSONObject(text).optString("status") == "success" }.getOrDefault(false)
                if (ok) { sent = true; message = ""; contact = "" } else said = "The server turned it away. Try again in a bit."
            } catch (e: ApiProblem) { said = if (e.offline) "You’re offline. Connect and try again." else "That didn’t send. Try again in a moment." } finally { busy = false }
        }
    }
    val light = LocalLight.current; val nav = app.nav; val centre = TextAlign.Center
    CompositionLocalProvider(LocalTint provides Part.Phone.tint) { LazyColumn(Modifier.fillMaxSize().drawBehind { settingsGlow(light.now) }.imePadding(), nav.list(key), PaddingValues(bottom = LocalEdges.current.bottom)) {
        item("head") { Row(Modifier.padding(top = LocalEdges.current.top + 4.dp, start = 4.dp)) { if (nav.stack.isNotEmpty()) IconKey(Glyph.chevron, "Back") { nav.back() } } }
        item("story") { Column(Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 12.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
            Emblem(112.dp, Modifier.padding(bottom = 20.dp))
            Title("Made for your music", style = Type.page.copy(textAlign = centre)); Say("Every screen and detail went through many tries until it landed here. It is free, and it always will be.", type(15, color = Ink.soft, line = 22f, align = centre), lines = 8)
            Say("Prathick · version ${BuildConfig.VERSION_NAME}", Type.meta.copy(textAlign = centre), lines = 2) } }
        item("links") { Slab {
            Act(Glyph.download, "What is new", "This version and the ones before it", close = false) { nav.push(Place(Kind.Updates)) }
            Act(Glyph.link, "Website", WEBSITE.removePrefix("https://"), close = false) { app.browse(WEBSITE) }
            Act(Glyph.person, "Instagram", "@$INSTAGRAM", close = false) {
                runCatching { app.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("instagram://user?username=$INSTAGRAM")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.onFailure { app.browse("https://instagram.com/$INSTAGRAM") } }
            if (UPI.isNotEmpty()) Act(Glyph.heart, "Buy me a coffee", "Copies the UPI address", close = false) { app.share.copy(UPI); app.say("UPI address copied") }
        } }
        item("report") { Slab { Column(Modifier.animateContentSize(LocalMoves.current.settle())) {
            if (sent) { SlabTitle("Sent. Thank you.", "I read every one."); Pill("Send another", Modifier.padding(horizontal = Gap.gutter, vertical = 8.dp).semantics { liveRegion = LiveRegionMode.Polite }) { sent = false } }
            else {
                SlabTitle("Something not right?", "Say what happened and what you were doing. I read every one.")
                Field(message, "What went wrong?", 6) { message = it.take(Feedback.MAX); said = null }
                Field(contact, "Email or Instagram, for a reply (optional)", 1) { contact = it.take(200); said = null }
                said?.let { Say(it, Type.meta.copy(color = Ink.danger), Modifier.padding(horizontal = 20.dp, vertical = 4.dp).semantics { liveRegion = LiveRegionMode.Polite }, 3) }
                Pill(if (busy) "Sending" else "Send", Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), main = true, enabled = !busy && message.isNotBlank()) { send() }
                Say("It carries your words, the app version and the Android version. Nothing else.", Type.meta, Modifier.padding(horizontal = 20.dp, vertical = 6.dp), 4)
            } } } }
        if (crash != null) item("crash") { Slab { Act(Glyph.settings, "Copy the last crash", "Kept on this phone. Paste it into your message if you like.", close = false) { app.share.copy(crash) } } }
    } }
}

/** An [Entry] that keeps its own cursor while the page keeps the words. */
@Composable private fun Field(text: String, hint: String, lines: Int, set: (String) -> Unit) {
    var value by remember { mutableStateOf(filled(text)) }
    if (value.text != text) value = filled(text)
    Entry(value, { value = it; if (it.text != text) set(it.text) }, hint, lines = lines)
}
