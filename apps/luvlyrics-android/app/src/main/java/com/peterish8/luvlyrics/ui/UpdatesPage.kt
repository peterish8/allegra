package com.peterish8.luvlyrics.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.peterish8.luvlyrics.R
import com.peterish8.luvlyrics.core.Rescue
import com.peterish8.luvlyrics.update.Updates

/** The app's own mark in the light of the song that plays. Updates and About begin with it. */
@Composable internal fun Emblem(size: Dp, modifier: Modifier = Modifier) { val light = LocalLight.current
    Box(modifier.size(size).drawBehind { val r = this.size.width * 1.5f; drawCircle(Brush.radialGradient(0f to light.main.copy(alpha = .42f), .45f to light.main.copy(alpha = .14f), 1f to Color.Transparent, center = Offset(this.size.width / 2, this.size.height / 2), radius = r), r) }, Alignment.Center) {
        Box(Modifier.size(size).clip(CircleShape).background(Ink.ground).rim(size), Alignment.Center) { Image(painterResource(R.drawable.logo), null, Modifier.size(size * .58f)) } } }

/** The installed version, what is new, and the one button that does whatever comes next. */
@OptIn(ExperimentalLayoutApi::class) @Composable fun UpdatesPage(key: String) {
    val app = LocalApp.current; val u = app.updates; val latest = u.latest; val nav = app.nav; val centre = TextAlign.Center; val light = LocalLight.current
    CompositionLocalProvider(LocalTint provides Part.Phone.tint) { LazyColumn(Modifier.fillMaxSize().drawBehind { settingsGlow(light.now) }, nav.list(key), PaddingValues(bottom = LocalEdges.current.bottom)) {
        item("head") { Row(Modifier.padding(top = LocalEdges.current.top + 4.dp, start = 4.dp)) { if (nav.stack.isNotEmpty()) IconKey(Glyph.chevron, "Back") { nav.back() } } }
        item("act") { Column(Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 12.dp), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
            Emblem(96.dp, Modifier.padding(bottom = 18.dp))
            // The large line says what matters now: where things stand, or how much of it is here.
            Roll(when (u.step) { Updates.Step.Checking -> "Looking for a newer one"; Updates.Step.Found -> "${latest?.version} is here"; Updates.Step.Loading -> if (app.online) "${(u.progress * 100).toInt()}%" else "Waiting for the network"; Updates.Step.Ready -> "Ready to install"; Updates.Step.Idle -> if (latest != null) "You have the newest" else "LuvLyrics" }, Type.page.copy(textAlign = centre), Modifier.semantics { heading(); liveRegion = LiveRegionMode.Polite })
            Say(when (u.step) { Updates.Step.Found -> "${sizeOf(latest?.size ?: 0)} to download. This phone has ${u.installed}."; Updates.Step.Loading -> "${latest?.version} is on its way. You can leave this page."; Updates.Step.Ready -> "Your music, settings and sign-in stay as they are."; else -> "Version ${u.installed}" }, type(15, color = Ink.soft, line = 22f, align = centre), lines = 4)
            if (u.step == Updates.Step.Loading) Progress((u.progress * 1000).toInt(), 1000, "Downloading")
            FlowRow(Modifier.padding(top = 12.dp), Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), Arrangement.spacedBy(8.dp)) { when (u.step) {
                Updates.Step.Idle -> Pill("Check now", main = true, enabled = app.online) { u.check() }
                Updates.Step.Checking -> Pill("Checking", main = true, enabled = false) {}
                Updates.Step.Found -> { Pill("Download", main = true, icon = Glyph.download, enabled = app.online) { u.download() }; Pill("Check again") { u.check() } }
                Updates.Step.Loading -> Pill("Stop") { u.stop() }
                Updates.Step.Ready -> Pill("Install ${latest?.version}", main = true) { u.install() } } }
            if (u.say.isNotEmpty() || !app.online) Say(u.say.ifEmpty { "You’re offline. Look again when you’re back." }, Type.meta.copy(textAlign = centre), Modifier.padding(top = 4.dp).semantics { liveRegion = LiveRegionMode.Polite }, 4) } }
        item("auto") { Slab { Toggle("Look for updates by itself", "Now and then while the app is open. Nothing is installed without you.", app.settings.checkUpdates) { app.settings.checkUpdates(it) }
            Act(Glyph.link, "All versions", "Opens the releases page", close = false) { app.browse(Rescue.RELEASES) } } }
        val notes = latest?.notes.orEmpty()
        if (notes.isNotEmpty()) { item("new") { Section("What’s new") }
            items(notes, { it.version }) { n -> Slab { Column(Modifier.padding(horizontal = Gap.gutter, vertical = 8.dp), Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { Say(n.version, type(20, FontWeight.Bold)); if (n.date.isNotBlank()) Say(n.date, Type.meta, Modifier.weight(1f)) }
                for (x in n.items) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { Box(Modifier.padding(top = 8.dp).size(5.dp).clip(CircleShape).background(LocalTint.current)); Say(x, type(15, color = Ink.soft, line = 22f), Modifier.weight(1f), Int.MAX_VALUE) } } } } }
    } }
}
