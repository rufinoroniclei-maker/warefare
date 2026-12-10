package com.blackwave.music

import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import org.json.JSONArray
import org.json.JSONObject

/** Durable playback snapshot, including queue, current position and transport modes. */
object PlaybackSnapshotStore {
    private const val PREFS = "blackwave_session"
    private const val KEY_PLAYBACK = "playback"

    fun save(context: Context, player: Player) {
        runCatching {
            val queue = JSONArray()
            for (index in 0 until player.mediaItemCount) {
                val item = player.getMediaItemAt(index)
                queue.put(JSONObject()
                    .put("uri", item.localConfiguration?.uri?.toString().orEmpty())
                    .put("title", item.mediaMetadata.title?.toString().orEmpty())
                    .put("artist", item.mediaMetadata.artist?.toString().orEmpty())
                    .put("album", item.mediaMetadata.albumTitle?.toString().orEmpty()))
            }
            val snapshot = JSONObject()
                .put("queue", queue)
                .put("index", player.currentMediaItemIndex)
                .put("position", player.currentPosition.coerceAtLeast(0L))
                .put("playWhenReady", player.playWhenReady)
                .put("shuffle", player.shuffleModeEnabled)
                .put("repeat", player.repeatMode)
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putString(KEY_PLAYBACK, snapshot.toString()).apply()
        }
    }

    fun restore(context: Context, player: Player) {
        runCatching {
            val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(KEY_PLAYBACK, null) ?: return
            val snapshot = JSONObject(raw)
            val queue = snapshot.optJSONArray("queue") ?: return
            if (queue.length() == 0) return
            val items = ArrayList<MediaItem>(queue.length())
            for (index in 0 until queue.length()) {
                val item = queue.optJSONObject(index) ?: continue
                val uri = item.optString("uri")
                if (uri.isBlank()) continue
                val metadata = MediaMetadata.Builder()
                    .setTitle(item.optString("title").ifBlank { "Faixa" })
                    .setArtist(item.optString("artist"))
                    .setAlbumTitle(item.optString("album"))
                    .build()
                items += MediaItem.Builder().setUri(Uri.parse(uri)).setMediaMetadata(metadata).build()
            }
            if (items.isEmpty()) return
            val startIndex = snapshot.optInt("index", 0).coerceIn(items.indices)
            val position = snapshot.optLong("position", 0L).coerceAtLeast(0L)
            player.setMediaItems(items, startIndex, position)
            player.shuffleModeEnabled = snapshot.optBoolean("shuffle", false)
            player.repeatMode = snapshot.optInt("repeat", Player.REPEAT_MODE_OFF)
                .coerceIn(Player.REPEAT_MODE_OFF, Player.REPEAT_MODE_ALL)
            player.prepare()
            player.playWhenReady = snapshot.optBoolean("playWhenReady", false)
        }
    }
}

/** Small UI snapshot: reopening the app returns to the same library section and filter. */
object AppUiState {
    private const val PREFS = "blackwave_session"

    fun load(context: Context, key: String, fallback: String): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("ui_$key", fallback) ?: fallback

    fun save(context: Context, key: String, value: String?) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("ui_$key", value).apply()
    }
}
