package com.peterish8.luvlyrics.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.peterish8.luvlyrics.App
import com.peterish8.luvlyrics.core.countOf
import com.peterish8.luvlyrics.data.ApiProblem
import com.peterish8.luvlyrics.data.Settings
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

private fun name(l: String) = l.replaceFirstChar(Char::uppercase)

/** What the Suggestions part of Settings and its pages share, so a control found by the search is the very same one. */
private val Rose = Part.Taste.tint

/* ---------- controls that stand in more than one place ---------- */

@Composable internal fun LearnSwitch(app: App) { var busy by remember { mutableStateOf(false) }; val s = app.settings
    Toggle("Learn from what I play", if (s.learning) "Plays and searches shape what is suggested" else "Nothing new is kept. Turning it off also made your account forget what it learned.", s.learning, !busy) { on ->
        busy = true; app.scope.launch { app.say(try { app.taste.learn(on); if (on) "Learning is on" else "Learning is off" } catch (e: ApiProblem) { e.text } finally { busy = false }) } } }
@Composable internal fun Languages(app: App) { val s = app.settings; Choice("Languages", if (s.languages.isEmpty()) "None chosen, so it follows what you play" else "Suggestions keep to these", Settings.LANGUAGES.map { it to name(it) }, { it in s.languages }) { l -> s.languages(if (l in s.languages) s.languages - l else s.languages + l) } }

/** The three ways to forget. None of them can be taken back, so each asks once. */
internal class Clearing(private val app: App) {
    @Composable fun Searches() = Act(Glyph.search, "Clear searches", "Your recent searches leave this phone", close = false) { app.nav.show(Sheet.Ask("Clear searches?", "Your recent searches leave this phone.", "Clear") { app.library.forgetSearches(); app.search.forget(); app.say("Searches cleared") }) }
    @Composable fun Plays() = Act(Glyph.clock, "Clear listening history", "Your numbers start again from zero", close = false) { app.nav.show(Sheet.Ask("Clear listening history?", "Plays and your listening numbers leave this phone. Likes, playlists and songs stay.", "Clear") { app.library.forgetPlays(); app.say("History cleared") }) }
    @Composable fun Taste() = Act(Glyph.repeat, "Start suggestions again", "Forgets everything learned about your taste", danger = true, close = false) { app.nav.show(Sheet.Ask("Start again?", "Plays, moods and the artists you turned down are forgotten here and in your account. Likes, playlists and songs stay.", "Start again") {
        app.scope.launch { app.say(try { app.taste.reset(); "Suggestions start fresh" } catch (e: ApiProblem) { e.text }) } }) }
}

/** Making a backup and bringing one back. The phone's own file picker says where. */
internal class Sealing(private val app: App, private val save: () -> Unit, private val open: () -> Unit) {
    @Composable fun Make() = Act(Glyph.download, "Make a backup", "Song files are not included", close = false) { runCatching(save).onFailure { app.say("This phone has no file picker") } }
    @Composable fun Bring() = Act(Glyph.repeat, "Bring a backup back", "Adds to what is here, removes nothing", close = false) { runCatching(open).onFailure { app.say("This phone has no file picker") } }
}
@Composable internal fun sealing(app: App): Sealing {
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri -> if (uri != null) app.nav.show(Sheet.Seal(uri, true)) }; val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) app.nav.show(Sheet.Seal(uri, false)) }
    return Sealing(app, { save.launch("LuvLyrics backup.luvbackup") }, { open.launch(arrayOf("*/*")) })
}

/* ---------- pages ---------- */

/** The listener's account: who they are, whether their music has arrived, and what the account holds. */
@Composable fun ProfilePage(key: String) {
    val app = LocalApp.current; val nav = app.nav; val run = app.scope; val a = app.account; val light = LocalLight.current
    if (a.signedIn) Needs(com.peterish8.luvlyrics.social.Friends.ME)
    LazyColumn(Modifier.fillMaxSize().drawBehind { settingsGlow(light.now) }, nav.list(key), PaddingValues(bottom = LocalEdges.current.bottom)) {
        item("head") { Head("") { IconKey(Glyph.settings, "Settings") { nav.push(Place(Kind.Settings)) } } }
        item("who") { Column(Modifier.fillMaxWidth().padding(Gap.gutter), Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) {
            OwnFace(76.dp)
            Title(if (a.signedIn) a.name ?: "Your account" else "You", Modifier.padding(top = 6.dp), Type.page.copy(textAlign = TextAlign.Center))
            app.self?.takeIf { a.signedIn }?.let { Say("@${it.name}", type(16, color = Ink.soft)) }
            if (!a.signedIn) { Say("Sign in to keep your likes and playlists, and to listen with friends. Everything on this phone comes along.", Type.meta.copy(textAlign = TextAlign.Center), Modifier.padding(horizontal = 16.dp), 5); Pill("Sign in with Google", Modifier.padding(top = 8.dp), main = true) { app.signIn() } }
            else { Say(app.sync.problem ?: if (app.sync.syncing) "Syncing your library" else "Your library is in sync", Type.meta.copy(textAlign = TextAlign.Center), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, 3)
                Row(Modifier.padding(top = 8.dp), Arrangement.spacedBy(8.dp)) { Pill("Sync now", enabled = app.online && !app.sync.syncing) { app.sync.kick() }; Pill("Sign out") { nav.show(Sheet.Ask("Sign out?", "Your likes and playlists stay in your account and leave this phone. Downloads and settings stay here.", "Sign out") { run.launch { app.signOut(); app.say("Signed out") } }) } } } } }
        if (app.joining != null) item("join") { Slab { Go("Choose how your music joins your account", "Nothing syncs until you do") { nav.show(Sheet.Join) } } }
        if (app.self?.picture == null || !a.signedIn || app.friends.me?.pictures == true) item("look") { Slab { if (a.signedIn) PictureWays(app); if (!a.signedIn || app.self?.picture == null) FlowPick(app) } }
        item("ways") { Slab {
            Way("Listening stats", "Your top songs, artists and habits", Ion.stats, Place(Kind.Stats), true, Part.Sound.tint)
            Way("Learning, history and languages", if (app.settings.learning) "It learns from what you play" else "Learning is off", Glyph.heart, Place(Kind.Privacy), tint = Rose)
            Way("Backup", "One locked file with your library", Glyph.lock, Place(Kind.Privacy, "backup"), tint = Rose)
            Way("Bring your music in", "From Spotify, a file or a list", Glyph.library, Place(Kind.Import), tint = Part.Lists.tint)
        } }
        if (a.signedIn) item("data") { AccountData(app) }
    }
}

/** What the account holds: to take away as a file, or to erase. */
@Composable private fun AccountData(app: App) { var busy by remember { mutableStateOf(false) }
    fun go(done: String, work: suspend () -> Unit) { if (busy) return; busy = true; app.scope.launch { app.say(try { work(); done } catch (e: ApiProblem) { e.text } catch (_: IOException) { "That file couldn’t be written" } finally { busy = false }) } }
    val take = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri -> if (uri != null) go("Saved everything Allegra holds about you") { val o = app.api.ask("/api/me/export", own = true) as? JSONObject ?: throw ApiProblem(0, "That didn’t load. Try again."); withContext(Dispatchers.IO) { (app.contentResolver.openOutputStream(uri, "wt") ?: throw IOException()).use { it.write(o.toString(2).toByteArray()) } } } }
    Slab { SlabTitle("Your Allegra account")
        Act(Glyph.download, "Take my data", "Everything the account holds, as a file", close = false) { runCatching { take.launch("allegra-data.json") }.onFailure { app.say("This phone has no file picker") } }
        Act(Glyph.trash, "Delete my account", "Likes, playlists and history, on every device", danger = true, close = false) { app.nav.show(Sheet.Ask("Delete your account?", "Your likes, playlists, history, shared links and sign-in are erased everywhere. This can’t be undone. Songs downloaded to this phone stay.", "Delete for good") { go("Your account is deleted") { app.api.ask("/api/me", own = true, method = "DELETE"); app.signOut(told = false) } }) } }
}

/** What is learned, what is kept, and how to change or forget it. With "backup" as its place it is the locked file alone. */
@Composable fun PrivacyPage(p: Place, key: String) {
    val app = LocalApp.current; val s = app.settings; val t = app.taste; val nav = app.nav; val clearing = Clearing(app); val sealing = sealing(app); val light = LocalLight.current
    LazyColumn(Modifier.fillMaxSize().drawBehind { settingsGlow(light.now) }, nav.list(key), PaddingValues(bottom = LocalEdges.current.bottom)) {
        if (p.arg == "backup") {
            item("head") { Crest(p.key, Glyph.lock, Rose, "Backup", "Your library, history and choices in one file, locked with a password only you know. Keep it somewhere that is not this phone.") }
            item("backup") { Slab(tint = Rose) { sealing.Make(); sealing.Bring() } }
            item("about") { Say("Nobody can open it without the password, not even us. Song files are not in it: they download again on the new phone.", Type.meta, Modifier.padding(horizontal = 32.dp, vertical = 8.dp), 6) }
            return@LazyColumn
        }
        item("head") { Crest(p.key, Glyph.heart, Rose, "What it learns", "Suggestions grow from your plays and searches. You can see it, steer it and wipe it here.") }
        item("learn") { Slab(tint = Rose) { LearnSwitch(app)
            Say("How new your suggestions are", Type.row, Modifier.padding(start = Gap.gutter, end = Gap.gutter, top = 10.dp), 2); Slide("How new your suggestions are", s.adventure, "Favourites", "New things", ::how) { s.adventure(it) }
            Languages(app) } }
        val top = t.book?.topArtists.orEmpty().take(8).filter { it.first !in t.less }
        if (top.isNotEmpty() || t.less.isNotEmpty()) item("who") { Slab(tint = Rose) { SlabTitle("What it thinks you like")
            for ((n, _) in top) Line(n, "Shapes your suggestions", { nav.push(Place(Kind.Artist, n, n)) }) { Pill("Less", Modifier.semantics { contentDescription = "Less of $n" }) { t.lessOf(n, true); app.say("Less of $n from now on") { t.lessOf(n, false) } }; Box(Modifier.size(8.dp)) }
            for (n in t.less) Line(name(n), "Kept out of suggestions", { t.lessOf(n, false) }) { Pill("Allow", Modifier.semantics { contentDescription = "Allow ${name(n)}" }) { t.lessOf(n, false) }; Box(Modifier.size(8.dp)) }
            if (t.moods.moods.isNotEmpty()) Say("Moods it remembers music for: ${t.moods.moods.joinToString { it.label.lowercase() }}. It keeps the mood and the artists, never what you said.", Type.meta, Modifier.padding(horizontal = Gap.gutter, vertical = 8.dp), 6) } }
        item("clear") { Slab(tint = Rose) { SlabTitle("Forget"); clearing.Searches(); clearing.Plays(); clearing.Taste() } }
        item("more") { Slab(tint = Rose) { Way("Backup", "One locked file with your library", Glyph.lock, Place(Kind.Privacy, "backup")) } }
        if (app.account.signedIn) item("account") { AccountData(app) }
    }
}

/** The password for a backup, asked twice when one is being made: a typing slip would lock it for ever. */
@Composable fun SealSheet(uri: Uri, making: Boolean) {
    val app = LocalApp.current; var a by remember { mutableStateOf("") }; var b by remember { mutableStateOf("") }; var busy by remember { mutableStateOf(false) }; var problem by remember { mutableStateOf<String?>(null) }; val ready = a.length >= (if (making) 8 else 1) && (!making || a == b)
    SheetTitle(if (making) "Choose a password" else "Password for this backup", if (making) "At least 8 characters. Write it down: nobody can open the file without it, not even us." else "The one chosen when the backup was made.")
    Secret(a, "Password") { a = it }; if (making) Secret(b, "The same again") { b = it }
    (problem ?: if (making && b.isNotEmpty() && a != b) "These don’t match yet" else null)?.let { Say(it, Type.meta.copy(color = Ink.danger), Modifier.padding(horizontal = 20.dp, vertical = 4.dp), 2) }
    Pill(if (busy) "One moment" else if (making) "Make backup" else "Bring it back", Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp), main = true, enabled = ready && !busy) { busy = true; problem = null
        app.scope.launch { try { if (making) app.say("Backed up ${countOf(app.backup.save(uri, a), "song")}") else app.backup.load(uri, a).let { app.say(if (it.songs + it.likes + it.playlists == 0) "Everything in it was already here" else "Added ${countOf(it.songs, "song")}, ${countOf(it.likes, "like")} and ${countOf(it.playlists, "playlist")}") }; app.nav.show(null) }
            catch (e: IOException) { problem = e.message ?: "That file couldn’t be used" } catch (_: org.json.JSONException) { problem = "This backup is damaged" } finally { busy = false } } }
}
@Composable private fun Secret(v: String, hint: String, set: (String) -> Unit) = Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp).clip(CircleShape).background(Ink.control).padding(horizontal = 18.dp, vertical = 14.dp)) { if (v.isEmpty()) Say(hint, type(16, color = Ink.faint))
    BasicTextField(v, set, Modifier.fillMaxWidth().semantics { contentDescription = hint }, textStyle = type(16), singleLine = true, cursorBrush = SolidColor(Ink.text), visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)) }
