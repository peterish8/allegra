package com.peterish8.luvlyrics.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.peterish8.luvlyrics.core.Rescue
import com.peterish8.luvlyrics.update.Updates

/** The installed version, what is new, and the one button that does whatever comes next. */
@Composable fun UpdatesPage(key: String) {
    val app = LocalApp.current; val u = app.updates; val latest = u.latest; val side = Modifier.padding(horizontal = Gap.gutter, vertical = 6.dp)
    LazyColumn(Modifier.fillMaxSize(), app.nav.list(key), PaddingValues(bottom = LocalEdges.current.bottom)) {
        item("head") { Head("App updates"); Say("LuvLyrics ${u.installed} is installed", Type.meta, side) }
        item("act") {
            Column(side.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
                when (u.step) {
                    Updates.Step.Idle -> Pill("Check now", main = true) { u.check() }
                    Updates.Step.Checking -> Pill("Checking", enabled = false) {}
                    Updates.Step.Found -> { Say("Version ${latest?.version} is ready to download (${sizeOf(latest?.size ?: 0)})", Type.row, lines = 2)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Pill("Download", main = true, icon = Glyph.download) { u.download() }; Pill("Check again") { u.check() } } }
                    Updates.Step.Loading -> { val percent = (u.progress * 100).toInt()
                        Say(if (!app.online) "Waiting for the network" else "Downloading, $percent%", Type.row)
                        Box(Modifier.fillMaxWidth().height(4.dp).semantics { contentDescription = "Downloaded $percent percent" }.drawBehind {
                            val round = CornerRadius(size.height / 2); drawRoundRect(Ink.control, cornerRadius = round); drawRoundRect(Ink.text, size = Size(size.width * u.progress.coerceIn(0f, 1f), size.height), cornerRadius = round) })
                        Pill("Stop") { u.stop() } }
                    Updates.Step.Ready -> Pill("Install ${latest?.version}", main = true) { u.install() }
                }
                if (u.say.isNotEmpty()) Say(u.say, Type.meta, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, 4)
            }
        }
        item("auto") { Flip("Check for updates by itself", app.settings.checkUpdates) { app.settings.checkUpdates(it) } }
        item("releases") { Act(Glyph.link, "All releases", "Opens the releases page", close = false) { app.browse(Rescue.RELEASES) } }
        val notes = latest?.notes.orEmpty()
        if (notes.isNotEmpty()) {
            item("new") { Section("What’s new") }
            items(notes, { it.version }) { n -> Column(side.fillMaxWidth(), Arrangement.spacedBy(4.dp)) {
                Say(listOf("Version ${n.version}", n.date).filter { it.isNotBlank() }.joinToString(" · "), Type.rowOn)
                n.items.forEach { Say(it, Type.meta, lines = Int.MAX_VALUE) }
            } }
        }
    }
}

/** A setting that is on or off: the whole row is the switch. */
@Composable private fun Flip(text: String, on: Boolean, change: (Boolean) -> Unit) {
    val at by animateFloatAsState(if (on) 1f else 0f, LocalMoves.current.settle(), label = "switch")
    Row(Modifier.fillMaxWidth().defaultMinSize(minHeight = Gap.row).toggleable(on, role = Role.Switch, onValueChange = change).padding(horizontal = Gap.gutter, vertical = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Say(text, Type.row, Modifier.weight(1f), 3)
        Box(Modifier.size(44.dp, 26.dp).clip(CircleShape).background(if (on) Ink.text else Ink.control).padding(3.dp)) {
            Box(Modifier.size(20.dp).graphicsLayer { translationX = at * 18.dp.toPx() }.clip(CircleShape).background(if (on) Ink.ground else Ink.soft))
        }
    }
}
