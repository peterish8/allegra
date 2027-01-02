package com.peterish8.luvlyrics.live

import com.peterish8.luvlyrics.core.objects
import org.json.JSONArray
import org.json.JSONObject

data class SavedRoom(
    val id: String, val title: String, val icon: Int, val colour: Int,
    val owned: Boolean, val friends: List<String>, val here: List<String>
)

private fun JSONObject.names(key: String): List<String> {
    val array = optJSONArray(key) ?: return emptyList()
    return List(array.length()) { array.optString(it) }.filter { it.isNotBlank() }
}

fun readRooms(value: Any?): List<SavedRoom> = (value as? JSONArray).objects().mapNotNull {
    val id = it.optString("id")
    val title = it.optString("title")
    val icon = it.optInt("icon")
    val colour = it.optInt("colour")
    if (id.isBlank() || title.isBlank() || icon !in 0..5 || colour !in 0..4) null
    else SavedRoom(id, title, icon, colour, it.optBoolean("owned"), it.names("friends"), it.names("here"))
}

/** Only the shelf watches this list. Playback and presence belong to the session the listener enters. */
class SavedRooms(private val wire: () -> com.peterish8.luvlyrics.social.Wire) {
    fun watch(show: (List<SavedRoom>) -> Unit) = wire().watch("savedRooms:savedRooms", JSONObject()) { show(readRooms(it)) }

    suspend fun save(names: List<String>, title: String, icon: Int, colour: Int): String {
        return wire().ask("savedRooms:saveRoom", JSONObject().put("names", JSONArray(names)).put("title", title.trim()).put("icon", icon).put("colour", colour)) as String
    }

    suspend fun remove(id: String) {
        wire().ask("savedRooms:forgetRoom", JSONObject().put("id", id))
    }

    suspend fun open(id: String, displayName: String): String =
        wire().ask("luvLink:openSaved", JSONObject().put("id", id).put("displayName", displayName)) as String
}
