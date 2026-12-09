package com.blackwave.music

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class MusicPlaylist(
    val id: String,
    val name: String,
    val songIds: List<Long>
)

object PlaylistStore {
    private const val PREFS = "blackwave_playlists"
    private const val KEY = "items"

    fun load(context: Context): List<MusicPlaylist> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "[]") ?: "[]"
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                val ids = item.optJSONArray("songs") ?: JSONArray()
                MusicPlaylist(
                    id = item.optString("id", UUID.randomUUID().toString()),
                    name = item.optString("name", "Playlist"),
                    songIds = (0 until ids.length()).map { ids.optLong(it) }.filter { it > 0L }
                )
            }
        }.getOrDefault(emptyList())
    }

    fun save(context: Context, playlists: List<MusicPlaylist>) {
        val array = JSONArray()
        playlists.forEach { playlist ->
            val songs = JSONArray()
            playlist.songIds.distinct().forEach(songs::put)
            array.put(JSONObject().put("id", playlist.id).put("name", playlist.name).put("songs", songs))
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, array.toString()).apply()
    }

    fun create(context: Context, name: String): MusicPlaylist? {
        val cleanName = name.trim().take(40)
        if (cleanName.isBlank()) return null
        val current = load(context)
        val created = MusicPlaylist(UUID.randomUUID().toString(), cleanName, emptyList())
        save(context, current + created)
        return created
    }

    fun addSong(context: Context, playlistId: String, songId: Long) {
        val updated = load(context).map { playlist ->
            if (playlist.id == playlistId) playlist.copy(songIds = (playlist.songIds + songId).distinct()) else playlist
        }
        save(context, updated)
    }

    fun removeSong(context: Context, playlistId: String, songId: Long) {
        val updated = load(context).map { playlist ->
            if (playlist.id == playlistId) playlist.copy(songIds = playlist.songIds.filterNot { it == songId }) else playlist
        }
        save(context, updated)
    }

    fun delete(context: Context, playlistId: String) {
        save(context, load(context).filterNot { it.id == playlistId })
    }
}
