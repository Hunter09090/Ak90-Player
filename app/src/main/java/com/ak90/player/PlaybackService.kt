package com.ak90.player

import android.app.PendingIntent
import android.content.Intent
import android.os.Handler
import android.os.Looper
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService

class PlaybackService : MediaSessionService() {
    private var mediaSession: MediaSession? = null
    private lateinit var player: ExoPlayer
    private val handler = Handler(Looper.getMainLooper())
    private val preferences by lazy { getSharedPreferences("ak90_playback", MODE_PRIVATE) }

    private val progressSaver = object : Runnable {
        override fun run() {
            savePlaybackPosition()
            handler.postDelayed(this, 5_000L)
        }
    }

    private val playerListener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) {
            savePlaybackPosition()
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            savePlaybackPosition()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            savePlaybackPosition()
        }
    }

    override fun onCreate() {
        super.onCreate()
        player = ExoPlayer.Builder(this).build()
        player.addListener(playerListener)
        val sessionActivity = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        mediaSession = MediaSession.Builder(this, player)
            .setSessionActivity(sessionActivity)
            .build()
        handler.postDelayed(progressSaver, 5_000L)
    }

    private fun savePlaybackPosition() {
        val currentUri = player.currentMediaItem?.localConfiguration?.uri?.toString() ?: return
        preferences.edit()
            .putString("last_uri", currentUri)
            .putString("last_title", player.currentMediaItem?.mediaId ?: "")
            .putLong("last_position", player.currentPosition.coerceAtLeast(0L))
            .apply()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        savePlaybackPosition()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        handler.removeCallbacks(progressSaver)
        savePlaybackPosition()
        player.removeListener(playerListener)
        mediaSession?.release()
        mediaSession = null
        player.release()
        super.onDestroy()
    }
}
