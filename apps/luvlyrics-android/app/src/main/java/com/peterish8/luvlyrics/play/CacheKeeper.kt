package com.peterish8.luvlyrics.play

import android.content.Context
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.ContentMetadata
import org.json.JSONObject

/**
 * Keeps the songs someone played recently on the phone for two days.
 *
 * Every play records when its cache key was last used. A song that is still whole in the cache plays from the
 * phone without asking the music server at all, and anything not played for [TTL_MS] is thrown out on the next
 * start, so the cache holds what the listener actually hears instead of filling with old songs.
 */
object CacheKeeper {
    /** Two days. */
    const val TTL_MS = 2L * 24 * 60 * 60 * 1000
    private const val PREFS = "play"
    private const val KEY = "cacheAt"

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun read(context: Context): JSONObject = runCatching { JSONObject(prefs(context).getString(KEY, "{}").orEmpty()) }.getOrElse { JSONObject() }

    /** Marks [key] as heard now. */
    @Synchronized fun touch(context: Context, key: String) {
        val o = read(context); o.put(key, System.currentTimeMillis())
        prefs(context).edit().putString(KEY, o.toString()).apply()
    }

    /** True when the whole file for [key] is in the cache, so no network is needed to play it. */
    fun whole(cache: Cache, key: String): Boolean {
        val length = cache.getContentMetadata(key).get(ContentMetadata.KEY_CONTENT_LENGTH, -1L)
        return length > 0 && cache.isCached(key, 0, length)
    }

    /** Removes cache entries not played within [TTL_MS]. Call off the main thread. */
    fun evict(context: Context, cache: Cache) {
        val o = read(context); val now = System.currentTimeMillis(); val keep = JSONObject(); var changed = false
        for (key in cache.keys.toList()) {
            val at = o.optLong(key, 0L)
            if (at <= 0L || now - at > TTL_MS) { runCatching { cache.removeResource(key) }; changed = true } else keep.put(key, at)
        }
        for (key in o.keys()) if (!keep.has(key)) changed = true
        if (changed) prefs(context).edit().putString(KEY, keep.toString()).apply()
    }
}
