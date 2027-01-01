package com.peterish8.luvlyrics.ui

import android.Manifest
import android.app.Activity
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.MediaRouter2
import android.media.RingtoneManager
import android.media.audiofx.AudioEffect
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import com.peterish8.luvlyrics.core.clock
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.peterish8.luvlyrics.core.PlayerBits
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.play.PlayService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Date
import kotlin.math.roundToInt

/** Which of the player's extras is up. None of it is worth keeping once the app closes. */
object PlayerTools {
    var ambient by mutableStateOf(false)
    /** Lyrics with the header and the controls put away. */
    var fullLyrics by mutableStateOf(false)
}

/** The extras, drawn over the player. */
@Composable fun PlayerExtras(s: Song) {
    if (PlayerTools.ambient) Ambient(s)
}

/** What the player can do besides playing: how it sounds, where it plays, who listens along. */
@Composable fun ToolsSheet() {
    val app = LocalApp.current; val p = app.player; val s = p.song ?: return; val context = LocalContext.current; val close = { app.nav.show(null) }
    val audio = remember { context.getSystemService(AudioManager::class.java) }
    val most = remember { audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1) }
    var volume by remember { mutableFloatStateOf(audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / most) }
    val equalizer = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { }
    // Ringtones need one extra permission; without it in the app there is nothing to offer.
    val mayRing = remember { runCatching { context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS).requestedPermissions?.contains(Manifest.permission.WRITE_SETTINGS) == true }.getOrDefault(false) }
    val tone = (app.library.files[s.ref] ?: s.url).takeIf { it.startsWith("content://media/") || (it.startsWith("file://") && Build.VERSION.SDK_INT >= 29) }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 8.dp)) { SheetTitle("Sound and player", s.name)
        Say("Phone volume", Type.row, Modifier.padding(start = 20.dp, top = 6.dp).clearAndSetSemantics { })
        Slide("Phone volume", volume, "Quiet", "Loud", { "${(it * 100).roundToInt()}%" }) { volume = it; runCatching { audio.setStreamVolume(AudioManager.STREAM_MUSIC, (it * most).roundToInt(), 0) } }
        Toggle("Click wheel", "Turn it to leaf through what plays next. The middle plays.", app.settings.wheel) { app.settings.wheel(it); if (it) close() }
        Act(Glyph.moon, "Sleep timer", if (p.sleepLeft > 0) "${clock((p.sleepLeft / 1000).toInt())} left" else if (p.pauseAtEnd) "Until the end of this song" else "", on = p.sleepLeft > 0 || p.pauseAtEnd, close = false) { app.nav.show(Sheet.Sleep) }
        if (p.outside == null) {
            Step("Speed", p.speed) { p.changeTempo(it, p.pitch) }
            Step("Pitch", p.pitch) { p.changeTempo(p.speed, it) }
            if (p.speed != 1f || p.pitch != 1f) Act(Glyph.repeat, "Normal speed and pitch", close = false) { p.changeTempo(1f, 1f) }
        }
        Act(Glyph.devices, "Devices", "Play on another phone or computer", close = false) { app.nav.show(Sheet.Devices) }
        Act(Glyph.link, "LuvLink", if (app.together) "You’re listening together" else "Listen together in sync", on = app.together) { app.nav.push(Place(Kind.LuvLink)) }
        Act(Glyph.words, "Lyrics", "Find others, write or time them", close = false) { app.nav.show(Sheet.LyricsChoices(s)) }
        Act(Glyph.disc, "Change cover", close = false) { app.nav.show(Sheet.CoverPick(s)) }
        Act(Glyph.devices, "Sound output", "Speaker, headphones or Bluetooth", close = false) { if (!outputs(context)) app.say("Choose the output from the phone’s volume panel") }
        if (p.outside?.away != true) Act(Glyph.settings, "Equalizer", "The phone’s own sound effects", close = false) {
            val intent = Intent(AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL).putExtra(AudioEffect.EXTRA_AUDIO_SESSION, PlayService.audioSession).putExtra(AudioEffect.EXTRA_PACKAGE_NAME, context.packageName).putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
            runCatching { equalizer.launch(intent) }.onFailure { app.say("This phone has no equalizer") }
        }
        if (p.outside == null) PlayService.reload?.let { reload -> Act(Glyph.repeat, "Reload this song", "Fetches the sound again from where you are", close = false) { close(); reload() } }
        Act(Glyph.clock, "Ambient mode", "A dark clock with the song and its words", close = false) { close(); app.nav.deck(Deck.Player); PlayerTools.ambient = true }
        if (mayRing && tone != null) Act(Glyph.mic, "Set as ringtone", close = false) {
            if (!Settings.System.canWrite(context)) {
                runCatching { context.startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${context.packageName}"))) }
                app.say("Allow LuvLyrics to change system settings, then tap this again")
            } else { close(); app.scope.launch { val ok = withContext(Dispatchers.IO) { runCatching { ringtone(app, tone, s.name) }.isSuccess }; app.say(if (ok) "${s.name} is your ringtone now" else "Couldn’t set this as the ringtone") } }
        }
    }
}

/** A number moved a twentieth at a time, between half and double. */
@Composable private fun Step(name: String, value: Float, set: (Float) -> Unit) = Row(Modifier.fillMaxWidth().heightIn(min = Gap.row).padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
    Say(name, Type.row, Modifier.weight(1f))
    fun to(by: Int) = set((((value * 20).roundToInt() + by) / 20f).coerceIn(.5f, 2f))
    Nudge("−", "$name down", value > .5f) { to(-1) }
    Say("${(value * 100).roundToInt()}%", Type.row.copy(textAlign = TextAlign.Center), Modifier.widthIn(min = 68.dp))
    Nudge("+", "$name up", value < 2f) { to(1) }
}

@Composable private fun Nudge(sign: String, name: String, enabled: Boolean, run: () -> Unit) = Box(Modifier.size(Gap.touch).alpha(if (enabled) 1f else .4f).semantics { contentDescription = name }.press(name, CircleShape, enabled, run = run), Alignment.Center) { Box(Modifier.size(40.dp).clip(CircleShape).background(Ink.control).rim(100.dp), Alignment.Center) { Say(sign, type(18, FontWeight.SemiBold), Modifier.clearAndSetSemantics { }) } }

/** Android's own output picker. False when this phone has no way to open one. */
private fun outputs(context: Context): Boolean {
    if (Build.VERSION.SDK_INT >= 34 && runCatching { MediaRouter2.getInstance(context).showSystemOutputSwitcher() }.getOrDefault(false)) return true
    if (Build.VERSION.SDK_INT in 31..33) return runCatching { context.sendBroadcast(Intent("com.android.systemui.action.LAUNCH_MEDIA_OUTPUT_DIALOG").setPackage("com.android.systemui").putExtra("package_name", context.packageName)) }.isSuccess
    val panel = Intent("com.android.settings.panel.action.MEDIA_OUTPUT").putExtra("com.android.settings.panel.extra.PACKAGE_NAME", context.packageName)
    return listOf(panel, Intent(Settings.ACTION_BLUETOOTH_SETTINGS)).any { i -> runCatching { context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess }
}

/** Makes [source] the phone's ringtone. A download is private to this app, so it is copied to the Ringtones folder first. */
private fun ringtone(context: Context, source: String, title: String) {
    val uri = if (source.startsWith("content://")) Uri.parse(source) else {
        check(Build.VERSION.SDK_INT >= 29)
        val file = File(source.removePrefix("file://")); val head = ByteArray(12); file.inputStream().use { it.read(head) }
        val (ext, type) = PlayerBits.soundKind(head); val name = "${PlayerBits.fileName(title)}.$ext"; val folder = "${Environment.DIRECTORY_RINGTONES}/"
        val all = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY); val resolver = context.contentResolver
        resolver.query(all, arrayOf(MediaStore.MediaColumns._ID), "${MediaStore.MediaColumns.DISPLAY_NAME} = ? AND ${MediaStore.MediaColumns.RELATIVE_PATH} = ?", arrayOf(name, folder), null)?.use { if (it.moveToFirst()) ContentUris.withAppendedId(all, it.getLong(0)) else null }
            ?: checkNotNull(resolver.insert(all, ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, name); put(MediaStore.MediaColumns.MIME_TYPE, type); put(MediaStore.MediaColumns.RELATIVE_PATH, folder); put(MediaStore.Audio.Media.IS_RINGTONE, 1); put(MediaStore.MediaColumns.IS_PENDING, 1) })).also { made ->
                checkNotNull(resolver.openOutputStream(made)).use { out -> file.inputStream().use { it.copyTo(out) } }
                resolver.update(made, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            }
    }
    RingtoneManager.setActualDefaultRingtoneUri(context, RingtoneManager.TYPE_RINGTONE, uri)
}

/** A dark room: the time, the cover, the line being sung. It creeps a few steps each minute so nothing burns into the screen. */
@Composable private fun Ambient(s: Song) {
    val app = LocalApp.current; val p = app.player; val w = app.words; val context = LocalContext.current; val leave = { PlayerTools.ambient = false }
    BackHandler(onBack = leave)
    DisposableEffect(Unit) {
        val window = (context as? Activity)?.window
        val bars = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); bars?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); bars?.show(WindowInsetsCompat.Type.systemBars()) }
    }
    LaunchedEffect(s.ref) { w.want(s) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }; LaunchedEffect(Unit) { while (true) { delay(5_000); now = System.currentTimeMillis() } }
    val lyrics = w.lyrics.takeIf { w.of == s.ref && it?.synced == true }; val shift = w.shift + app.settings.lyricsDelay
    val line by remember(lyrics, shift) { derivedStateOf { p.beat; lyrics?.let { l -> l.lines.getOrNull(l.at(p.position() + shift))?.text }.orEmpty() } }
    val minute = (now / 60_000).toInt()
    Box(Modifier.fillMaxSize().press("Leave ambient mode", RoundedCornerShape(0.dp), give = 1f, run = leave).background(Color.Black), Alignment.Center) {
        Column(Modifier.padding(32.dp).graphicsLayer { translationX = ((minute % 7) - 3) * 4.dp.toPx(); translationY = ((minute % 11) - 5) * 6.dp.toPx(); alpha = .7f }, Arrangement.spacedBy(16.dp), Alignment.CenterHorizontally) {
            Say(android.text.format.DateFormat.getTimeFormat(context).format(Date(now)), type(48, FontWeight.Light))
            Cover(s.art(500), 160.dp, corner = 12.dp)
            Say(s.name, type(18, FontWeight.SemiBold, align = TextAlign.Center), lines = 2)
            Say(s.by, Type.meta)
            Say(line, type(22, FontWeight.Bold, line = 30f, align = TextAlign.Center), Modifier.heightIn(min = 90.dp), 3)
        }
    }
}
