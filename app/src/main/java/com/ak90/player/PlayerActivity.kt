package com.ak90.player

import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem as ExoItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.MediaItem.SubtitleConfiguration
import androidx.media3.common.PlaybackParameters
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.media3.ui.PlayerView
import com.google.common.util.concurrent.ListenableFuture

private val PlayerBg = Color(0xFF080B16)
private val PlayerPurple = Color(0xFF9B7BFF)
private val PlayerBlue = Color(0xFF438BFF)
private val PlayerCyan = Color(0xFF36D7E8)
private val PlayerGradient = Brush.linearGradient(listOf(PlayerPurple, PlayerBlue, PlayerCyan))

class PlayerActivity : ComponentActivity() {
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var mediaController by mutableStateOf<MediaController?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.rgb(8, 11, 22)
        window.navigationBarColor = android.graphics.Color.rgb(18, 26, 43)

        val uri = Uri.parse(intent.getStringExtra("uri") ?: run { finish(); return })
        val title = intent.getStringExtra("title") ?: "Now Playing"
        val video = intent.getBooleanExtra("video", true)
        val uris = intent.getStringArrayListExtra("queue") ?: arrayListOf(uri.toString())
        val titles = intent.getStringArrayListExtra("titles") ?: arrayListOf(title)

        val token = SessionToken(this, ComponentName(this, PlaybackService::class.java))
        controllerFuture = MediaController.Builder(this, token).buildAsync().also { future ->
            future.addListener({
                try {
                    val controller = future.get()
                    mediaController = controller
                    val items = uris.mapIndexed { index, value ->
                        val trackTitle = titles.getOrElse(index) { "Track" }
                        ExoItem.Builder().setUri(Uri.parse(value))
                            .setMediaId(trackTitle)
                            .setMediaMetadata(MediaMetadata.Builder().setTitle(trackTitle).build())
                            .build()
                    }
                    controller.setMediaItems(items)
                    controller.prepare()
                    val selectedIndex = uris.indexOf(uri.toString()).coerceAtLeast(0)
                    val playbackPrefs = getSharedPreferences("ak90_playback", MODE_PRIVATE)
                    val savedUri = playbackPrefs.getString("last_uri", null)
                    val savedPosition = playbackPrefs.getLong("last_position", 0L)
                    val resumePosition = if (savedUri == uri.toString()) savedPosition else 0L
                    controller.seekTo(selectedIndex, resumePosition)
                    controller.play()
                } catch (_: Exception) {
                    finish()
                }
            }, ContextCompat.getMainExecutor(this))
        }

        setContent {
            val controller = mediaController
            var speed by remember { mutableFloatStateOf(1f) }
            var speedMenu by remember { mutableStateOf(false) }
            var subtitleMessage by remember { mutableStateOf("Subtitles") }
            val subtitlePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { subtitleUri ->
                if (subtitleUri != null && controller != null) {
                    try {
                        contentResolver.takePersistableUriPermission(
                            subtitleUri, Intent.FLAG_GRANT_READ_URI_PERMISSION
                        )
                    } catch (_: Exception) { }
                    val index = controller.currentMediaItemIndex.coerceAtLeast(0)
                    val currentUri = controller.currentMediaItem?.localConfiguration?.uri ?: uri
                    val currentTitle = controller.currentMediaItem?.mediaId ?: title
                    val extension = subtitleUri.lastPathSegment?.substringAfterLast('.', "")?.lowercase()
                    val mime = if (extension == "srt") MimeTypes.APPLICATION_SUBRIP else MimeTypes.TEXT_VTT
                    val config = SubtitleConfiguration.Builder(subtitleUri)
                        .setMimeType(mime).setLanguage("und")
                        .setSelectionFlags(androidx.media3.common.C.SELECTION_FLAG_DEFAULT).build()
                    val replacement = ExoItem.Builder().setUri(currentUri).setMediaId(currentTitle)
                        .setSubtitleConfigurations(listOf(config)).build()
                    val position = controller.currentPosition
                    val wasPlaying = controller.isPlaying
                    controller.replaceMediaItem(index, replacement)
                    controller.seekTo(index, position)
                    controller.playWhenReady = wasPlaying
                    subtitleMessage = "Subtitle loaded"
                }
            }

            MaterialTheme(colorScheme = darkColorScheme(primary = PlayerPurple, secondary = PlayerCyan, background = PlayerBg)) {
                Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(PlayerBg, Color(0xFF101A32), PlayerBg)))) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = { finish() }) { Icon(Icons.Default.ArrowBack, "Back") }
                        Column(Modifier.weight(1f)) {
                            Text("NOW PLAYING", color = PlayerCyan, style = MaterialTheme.typography.labelSmall)
                            Text(title, maxLines = 1, style = MaterialTheme.typography.titleMedium)
                        }
                        Box(Modifier.size(38.dp).background(PlayerGradient, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                            Text("90", color = Color.White, style = MaterialTheme.typography.titleMedium)
                        }
                        Spacer(Modifier.width(8.dp))
                    }
                    if (controller == null) {
                        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = PlayerCyan)
                        }
                    } else if (video) {
                        AndroidView(factory = { ctx -> PlayerView(ctx).apply {
                            player = controller
                            useController = true
                            controllerShowTimeoutMs = 3500
                            setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                        } }, modifier = Modifier.fillMaxWidth().weight(1f))
                    } else {
                        Column(
                            Modifier.fillMaxWidth().weight(1f).padding(horizontal = 22.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Box(Modifier.size(190.dp).background(PlayerGradient, RoundedCornerShape(42.dp)), contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.MusicNote, null, tint = Color.White, modifier = Modifier.size(100.dp))
                            }
                            Spacer(Modifier.height(25.dp))
                            Text("AK90 PLAYER", color = PlayerCyan, style = MaterialTheme.typography.labelMedium)
                            Spacer(Modifier.height(8.dp))
                            Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 2)
                            Spacer(Modifier.height(20.dp))
                            AndroidView(factory = { ctx -> PlayerView(ctx).apply {
                                player = controller
                                useController = true
                            } }, modifier = Modifier.fillMaxWidth().height(110.dp))
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = { controller?.seekBack() }, enabled = controller != null) {
                            Icon(Icons.Default.Replay10, "Back 10 seconds", tint = PlayerCyan)
                        }
                        IconButton(onClick = { controller?.seekForward() }, enabled = controller != null) {
                            Icon(Icons.Default.Forward10, "Forward 10 seconds", tint = PlayerCyan)
                        }
                        Box {
                            OutlinedButton(onClick = { speedMenu = true }, enabled = controller != null,
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = PlayerCyan)) { Text("${speed}x") }
                            DropdownMenu(expanded = speedMenu, onDismissRequest = { speedMenu = false }) {
                                listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f).forEach { value ->
                                    DropdownMenuItem(text = { Text(value.toString() + "x") }, onClick = {
                                        speed = value
                                        controller?.setPlaybackParameters(PlaybackParameters(value))
                                        speedMenu = false
                                    })
                                }
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        OutlinedButton(
                            onClick = { subtitlePicker.launch(arrayOf("text/*", "application/x-subrip", "application/octet-stream")) },
                            enabled = controller != null,
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = PlayerPurple)
                        ) {
                            Icon(Icons.Default.Subtitles, null)
                            Spacer(Modifier.width(5.dp))
                            Text(subtitleMessage)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }
            }
        }
    }

    override fun onDestroy() {
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
        mediaController = null
        super.onDestroy()
    }
}
