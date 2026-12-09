package com.blackwave.music

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class StemTrack(val name: String, val uri: Uri)

data class StemSeparation(
    val id: String,
    val title: String,
    val artist: String,
    val createdAt: Long,
    val tracks: List<StemTrack>
)

object StemLibrary {
    private const val PREFS = "blackwave_stem_library"
    private const val KEY = "separations"

    fun load(context: Context): List<StemSeparation> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "[]") ?: "[]"
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { i ->
                val item = array.optJSONObject(i) ?: return@mapNotNull null
                val files = item.optJSONArray("tracks") ?: JSONArray()
                val tracks = (0 until files.length()).mapNotNull { j ->
                    val track = files.optJSONObject(j) ?: return@mapNotNull null
                    val uri = track.optString("uri")
                    if (uri.isBlank()) null else StemTrack(track.optString("name", "Faixa"), Uri.parse(uri))
                }
                if (tracks.isEmpty()) null else StemSeparation(
                    item.optString("id", UUID.randomUUID().toString()),
                    item.optString("title", "Música"),
                    item.optString("artist", "Artista desconhecido"),
                    item.optLong("createdAt"),
                    tracks
                )
            }
        }.getOrDefault(emptyList())
    }

    fun add(context: Context, separation: StemSeparation) {
        val updated = (listOf(separation) + load(context).filterNot { it.id == separation.id }).take(50)
        val array = JSONArray()
        updated.forEach { item ->
            val tracks = JSONArray()
            item.tracks.forEach { tracks.put(JSONObject().put("name", it.name).put("uri", it.uri.toString())) }
            array.put(JSONObject().put("id", item.id).put("title", item.title)
                .put("artist", item.artist).put("createdAt", item.createdAt).put("tracks", tracks))
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, array.toString()).apply()
    }

    fun remove(context: Context, id: String) {
        val array = JSONArray()
        load(context).filterNot { it.id == id }.forEach { item ->
            val tracks = JSONArray()
            item.tracks.forEach { tracks.put(JSONObject().put("name", it.name).put("uri", it.uri.toString())) }
            array.put(JSONObject().put("id", item.id).put("title", item.title)
                .put("artist", item.artist).put("createdAt", item.createdAt).put("tracks", tracks))
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, array.toString()).apply()
    }
}
