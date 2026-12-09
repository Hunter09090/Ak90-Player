package com.ak90.player

import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem as ExoItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.MediaItem.SubtitleConfiguration
import androidx.media3.common.PlaybackParameters
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView

class PlayerActivity : ComponentActivity() {
    private var player: ExoPlayer? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val uri = Uri.parse(intent.getStringExtra("uri") ?: run { finish(); return })
        val title = intent.getStringExtra("title") ?: "Now Playing"
        val video = intent.getBooleanExtra("video", true)
        val uris = intent.getStringArrayListExtra("queue") ?: arrayListOf(uri.toString())
        val titles = intent.getStringArrayListExtra("titles") ?: arrayListOf(title)
        val exo = ExoPlayer.Builder(this).build()
        player = exo
        val queue = uris.mapIndexed { i, value ->
            ExoItem.Builder().setUri(Uri.parse(value)).setMediaId(titles.getOrElse(i) { "Track" }).build()
        }
        exo.setMediaItems(queue)
        exo.prepare()
        exo.playWhenReady = true
        exo.seekTo(uris.indexOf(uri.toString()).coerceAtLeast(0), 0L)

        setContent {
            var speed by remember { mutableFloatStateOf(1f) }
            var speedMenu by remember { mutableStateOf(false) }
            var subtitleMessage by remember { mutableStateOf("Subtitles") }
            val subtitlePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { subtitleUri ->
                if (subtitleUri != null) {
                    try {
                        contentResolver.takePersistableUriPermission(subtitleUri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    } catch (_: Exception) { }
                    val index = exo.currentMediaItemIndex.coerceAtLeast(0)
                    val currentUri = exo.currentMediaItem?.localConfiguration?.uri ?: uri
                    val currentTitle = exo.currentMediaItem?.mediaId ?: title
                    val extension = subtitleUri.lastPathSegment?.substringAfterLast('.', "")?.lowercase()
                    val mime = if (extension == "srt") MimeTypes.APPLICATION_SUBRIP else MimeTypes.TEXT_VTT
                    val config = SubtitleConfiguration.Builder(subtitleUri)
                        .setMimeType(mime).setLanguage("und")
                        .setSelectionFlags(androidx.media3.common.C.SELECTION_FLAG_DEFAULT).build()
                    val replacement = ExoItem.Builder().setUri(currentUri).setMediaId(currentTitle)
                        .setSubtitleConfigurations(listOf(config)).build()
                    val position = exo.currentPosition
                    val wasPlaying = exo.isPlaying
                    exo.replaceMediaItem(index, replacement)
                    exo.seekTo(index, position)
                    exo.playWhenReady = wasPlaying
                    subtitleMessage = "Subtitle loaded"
                }
            }

            MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFF9B7BFF), background = Color(0xFF090B10))) {
                Column(Modifier.fillMaxSize().background(Color(0xFF090B10))) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { finish() }) { Icon(Icons.Default.ArrowBack, "Back") }
                        Text(title, modifier = Modifier.weight(1f), maxLines = 1)
                    }
                    if (video) {
                        AndroidView(factory = { ctx -> PlayerView(ctx).apply {
                            player = exo
                            useController = true
                            controllerShowTimeoutMs = 3500
                            setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                        } }, modifier = Modifier.fillMaxWidth().weight(1f))
                    } else {
                        Column(Modifier.fillMaxWidth().weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                            Text("AK90", style = MaterialTheme.typography.displayLarge, color = Color(0xFF9B7BFF))
                            Spacer(Modifier.height(14.dp))
                            Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 2)
                            Spacer(Modifier.height(24.dp))
                            AndroidView(factory = { ctx -> PlayerView(ctx).apply { player = exo; useController = true } },
                                modifier = Modifier.fillMaxWidth().height(110.dp))
                        }
                    }
                    Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box {
                            OutlinedButton(onClick = { speedMenu = true }) { Text(speed.toString() + "x") }
                            DropdownMenu(expanded = speedMenu, onDismissRequest = { speedMenu = false }) {
                                listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f).forEach { value ->
                                    DropdownMenuItem(text = { Text(value.toString() + "x") }, onClick = {
                                        speed = value
                                        exo.playbackParameters = PlaybackParameters(value)
                                        speedMenu = false
                                    })
                                }
                            }
                        }
                        OutlinedButton(onClick = { subtitlePicker.launch(arrayOf("text/*", "application/x-subrip", "application/octet-stream")) }) {
                            Icon(Icons.Default.Subtitles, null)
                            Spacer(Modifier.width(6.dp))
                            Text(subtitleMessage)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }
            }
        }
    }

    override fun onDestroy() {
        player?.release()
        player = null
        super.onDestroy()
    }
}
