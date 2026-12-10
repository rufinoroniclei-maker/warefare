package com.blackwave.music

import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService

class PlaybackService : MediaSessionService() {
    private var mediaSession: MediaSession? = null
    private val handler = Handler(Looper.getMainLooper())
    private var removingTask = false

    private val snapshotTicker = object : Runnable {
        override fun run() {
            if (!removingTask) {
                mediaSession?.player?.let { PlaybackSnapshotStore.save(this@PlaybackService, it) }
                handler.postDelayed(this, 1000L)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        val player = ExoPlayer.Builder(this).build()
        player.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                AudioEffects.attach(this@PlaybackService, audioSessionId)
            }

            override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) {
                saveSnapshot(player)
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                saveSnapshot(player)
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                saveSnapshot(player)
            }

            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
                saveSnapshot(player)
            }

            override fun onRepeatModeChanged(repeatMode: Int) {
                saveSnapshot(player)
            }
        })
        if (player.audioSessionId > 0) AudioEffects.attach(this, player.audioSessionId)
        mediaSession = MediaSession.Builder(this, player).build()
        // Restore the last queue only after the player and session are ready.
        PlaybackSnapshotStore.restore(this, player)
        handler.postDelayed(snapshotTicker, 1000L)
    }

    private fun saveSnapshot(player: Player) {
        if (!removingTask) PlaybackSnapshotStore.save(this, player)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    /**
     * Preserve the last playback position before stopping the service when
     * the task is dismissed from Recents. The next launch restores the queue.
     */
    override fun onTaskRemoved(rootIntent: Intent?) {
        removingTask = true
        handler.removeCallbacks(snapshotTicker)
        mediaSession?.player?.let { player ->
            PlaybackSnapshotStore.save(this, player)
            runCatching { player.pause() }
            runCatching { player.stop() }
            runCatching { player.clearMediaItems() }
        }
        AudioEffects.release()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        stopSelf()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        handler.removeCallbacks(snapshotTicker)
        if (!removingTask) mediaSession?.player?.let { PlaybackSnapshotStore.save(this, it) }
        AudioEffects.release()
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        super.onDestroy()
    }
}
