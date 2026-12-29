package com.peterish8.luvlyrics.data

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import com.peterish8.luvlyrics.core.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Music files already on the phone. They play from where they are and never go to the server. Clips under 30 seconds are left out. */
class PhoneMusic(private val context: Context) {
    val permission: String get() = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE
    fun granted() = ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    suspend fun songs(): List<Song> = if (!granted()) emptyList() else withContext(Dispatchers.IO) {
        val m = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        context.contentResolver.query(m, arrayOf(MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST, MediaStore.Audio.Media.ALBUM, MediaStore.Audio.Media.ALBUM_ID, MediaStore.Audio.Media.DURATION),
            "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.DURATION} >= 30000", null, "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE")?.use { c ->
            buildList { while (c.moveToNext()) { val id = c.getLong(0)
                add(Song("local:$id", c.getString(1).orEmpty(), c.getString(2).orEmpty().takeIf { it != MediaStore.UNKNOWN_STRING }.orEmpty(), c.getString(3), null, "content://media/external/audio/albumart/${c.getLong(4)}", "${ContentUris.withAppendedId(m, id)}", (c.getLong(5) / 1000).toInt())) } }
        }.orEmpty()
    }
}
