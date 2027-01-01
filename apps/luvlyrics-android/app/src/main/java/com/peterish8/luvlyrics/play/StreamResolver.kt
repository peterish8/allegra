package com.peterish8.luvlyrics.play

import android.content.Context
import android.net.Uri
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.ResolvingDataSource
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.data.ExtensionServer
import com.peterish8.luvlyrics.yt.YTMusic
import java.io.IOException

/**
 * Turns our short addresses into the real, fresh file address:
 * `js:<saavn id>` (and any leftover `/api/stream/...` Saavn link) asks the JioSaavn extension Worker;
 * when the Worker is busy and the address carries the song's name, YouTube Music stands in;
 * `yt:<video id>` asks YouTube Music directly.
 */
object MusicResolver : ResolvingDataSource.Resolver {
    data class Target(val url: String, val headers: Map<String, String>, val key: String)

    private fun jsIdOf(raw: String): String? = when {
        raw.startsWith("js:") -> raw.removePrefix("js:").substringBefore('?')
        raw.contains("/api/stream/") -> {
            val tail = raw.substringAfter("/api/stream/").substringBefore('?')
            when {
                tail.startsWith("saavn:") -> tail.removePrefix("saavn:")
                ':' !in tail -> tail
                else -> null
            }
        }
        else -> null
    }

    /** The cache key our resolver uses for one of our addresses, or null for a plain web address. */
    fun keyOf(raw: String): String? = jsIdOf(raw)?.let { "js:$it" }
        ?: if (raw.startsWith("yt:")) "yt:${raw.removePrefix("yt:").substringBefore('?')}" else null

    /** The file address for one of our addresses, or null when it is already a plain web address. */
    fun resolve(raw: String): Target? {
        val jsId = jsIdOf(raw)
        if (jsId != null) {
            val query = Regex("[?&]q=([^&]*)").find(raw)?.groupValues?.get(1)?.let { Uri.decode(it) }.orEmpty()
            try {
                val url = ExtensionServer.streamBlocking(jsId)
                return Target(url, mapOf("Referer" to "https://www.jiosaavn.com/"), "js:$jsId")
            } catch (e: Exception) {
                android.util.Log.w("LuvMusic", "worker stream $jsId failed: ${e.message}")
                if (!ExtensionServer.custom && query.isNotBlank()) {
                    val hit = runCatching { YTMusic.searchSongsBlocking(query, 5).firstOrNull() }.getOrNull()
                    val videoId = hit?.ref?.removePrefix("yt:")?.takeIf { it.isNotEmpty() }
                    if (videoId != null) {
                        try {
                            val s = YTMusic.resolveBlocking(videoId)
                            return Target(s.url, s.headers, "yt:$videoId")
                        } catch (f: Exception) {
                            android.util.Log.w("LuvMusic", "yt fallback $videoId failed: ${f.message}")
                        }
                    }
                }
                throw IOException("worker stream $jsId failed: ${e.message}", e)
            }
        }
        if (raw.startsWith("yt:")) {
            val id = raw.removePrefix("yt:").substringBefore('?')
            try {
                val s = YTMusic.resolveBlocking(id)
                return Target(s.url, s.headers, "yt:$id")
            } catch (e: Exception) {
                android.util.Log.w("LuvMusic", "yt stream $id failed: ${e.message}")
                throw IOException("yt stream $id failed: ${e.message}", e)
            }
        }
        return null
    }

    /** The file address and headers for a song's download, the same way playback finds them. */
    fun resolveForDownload(song: Song): Pair<String, Map<String, String>> {
        var target = resolve(song.url)
        if (target == null && !ExtensionServer.custom && "/api/stream/" in song.url) {
            val hit = runCatching { YTMusic.searchSongsBlocking("${song.title} ${song.leadArtist}", 1).firstOrNull() }.getOrNull()
            target = hit?.let { resolve(it.stream) }
        }
        return if (target != null) target.url to target.headers else song.url to emptyMap()
    }

    override fun resolveDataSpec(dataSpec: DataSpec): DataSpec {
        val raw = dataSpec.uri.toString()
        val target = resolve(raw) ?: return dataSpec
        val headers = HashMap(dataSpec.httpRequestHeaders).apply { putAll(target.headers) }
        return dataSpec.buildUpon().setUri(Uri.parse(target.url)).setHttpRequestHeaders(headers).setKey(target.key).build()
    }
}

/**
 * Playback resolver with the phone's own cache in front: a song still whole in the cache plays straight from the
 * phone (no call to the Worker at all), and every play marks the song as recently heard for [CacheKeeper].
 */
class PlaybackResolver(private val context: Context) : ResolvingDataSource.Resolver {
    override fun resolveDataSpec(dataSpec: DataSpec): DataSpec {
        val raw = dataSpec.uri.toString()
        val key = MusicResolver.keyOf(raw)
        if (key != null) {
            CacheKeeper.touch(context, key)
            if (runCatching { CacheKeeper.whole(PlayService.cache(context), key) }.getOrDefault(false)) {
                return dataSpec.buildUpon().setUri(Uri.parse("https://cached.invalid/$key")).setKey(key).build()
            }
        }
        return MusicResolver.resolveDataSpec(dataSpec)
    }
}
