package com.ak90.player

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.IntentFilter
import android.media.AudioManager
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.Virtualizer
import android.os.Build
import android.content.Intent
import android.os.Handler
import android.os.Looper
import androidx.media3.common.Player
import androidx.media3.common.AudioAttributes
import androidx.media3.common.AudioListener
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.RgbFilter
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService

@androidx.annotation.OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    companion object { const val ACTION_AUDIO_EFFECTS = "com.ak90.player.AUDIO_EFFECTS"
        const val ACTION_VIDEO_FILTER = "com.ak90.player.VIDEO_FILTER" }
    private var mediaSession: MediaSession? = null
    private lateinit var player: ExoPlayer
    private var audioSessionId: Int = 0
    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var virtualizer: Virtualizer? = null
    private val effectsReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: android.content.Context?, intent: Intent?) {
            if (intent?.action == ACTION_VIDEO_FILTER) {
                try {
                    val effects = when (intent.getStringExtra("filter") ?: "Original") {
                        "Grayscale" -> listOf(RgbFilter.createGrayscaleFilter())
                        "Inverted" -> listOf(RgbFilter.createInvertedFilter())
                        else -> emptyList()
                    }
                    player.setVideoEffects(effects)
                } catch (_: Exception) { }
                return
            }
            if (intent?.action != ACTION_AUDIO_EFFECTS) return
            try {
                if (audioSessionId <= 0) return
                if (equalizer == null) equalizer = Equalizer(0, audioSessionId).apply { enabled = true }
                if (bassBoost == null) bassBoost = BassBoost(0, audioSessionId).apply { enabled = true }
                if (virtualizer == null) virtualizer = try { Virtualizer(0, audioSessionId).apply { enabled = true } } catch (_: Exception) { null }
                val levels = intent.getShortArrayExtra("bands")
                applyEffectLevels(levels, intent.getIntExtra("bass", 0), intent.getIntExtra("virtualizer", 0))
            } catch (_: Exception) { }
        }
    }
    private fun applyEffectLevels(levels: ShortArray?, bass: Int, widen: Int = 0) {
        try {
            if (equalizer == null) equalizer = Equalizer(0, audioSessionId).apply { enabled = true }
            if (bassBoost == null) bassBoost = BassBoost(0, audioSessionId).apply { enabled = true }
            levels?.let { values ->
                val effect = equalizer ?: return@let
                val range = effect.bandLevelRange
                val count = minOf(effect.numberOfBands.toInt(), values.size)
                for (index in 0 until count) {
                    effect.setBandLevel(index.toShort(), values[index].coerceIn(range[0], range[1]))
                }
            }
            bassBoost?.setStrength(bass.coerceIn(0, 1000).toShort())
            virtualizer?.setStrength(widen.coerceIn(0, 1000).toShort())
        } catch (_: Exception) { }
    }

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
        // ExoPlayer must own the active AudioTrack session; do not inject a separately
        // generated ID because vendor audio effects can bind to an inactive session.
        player = ExoPlayer.Builder(this)
            .setAudioAttributes(AudioAttributes.DEFAULT, true)
            .build()
        player.setVideoEffects(emptyList())
        player.addAudioListener(object : AudioListener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                this@PlaybackService.audioSessionId = audioSessionId
                if (audioSessionId > 0) {
                    try {
                        val prefs = getSharedPreferences("ak90_audio", MODE_PRIVATE)
                        val bands = ShortArray(5) { index -> (prefs.getFloat("band_$index", 0f) * 100f).toInt().toShort() }
                        applyEffectLevels(bands, (prefs.getFloat("bass", 0f) * 10f).toInt(), (prefs.getFloat("virtualizer", 0f) * 10f).toInt())
                    } catch (_: Exception) { }
                }
            }
        })
        val effectsFilter = IntentFilter().apply { addAction(ACTION_AUDIO_EFFECTS); addAction(ACTION_VIDEO_FILTER) }
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(effectsReceiver, effectsFilter, RECEIVER_NOT_EXPORTED)
        else registerReceiver(effectsReceiver, effectsFilter)
        val audioPrefs = getSharedPreferences("ak90_audio", MODE_PRIVATE)
        val storedBands = ShortArray(5) { index -> (audioPrefs.getFloat("band_$index", 0f) * 100f).toInt().toShort() }
        // Audio effects are attached only after ExoPlayer reports its actual audio session ID.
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
            .putLong("position:$currentUri", player.currentPosition.coerceAtLeast(0L))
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
        try { unregisterReceiver(effectsReceiver) } catch (_: Exception) { }
        equalizer?.release(); equalizer = null
        bassBoost?.release(); bassBoost = null
        virtualizer?.release(); virtualizer = null
        mediaSession?.release()
        mediaSession = null
        player.release()
        super.onDestroy()
    }
}
