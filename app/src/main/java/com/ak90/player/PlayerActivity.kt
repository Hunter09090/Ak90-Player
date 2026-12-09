package com.ak90.player

import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem as ExoItem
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
        exo.setMediaItems(uris.mapIndexed { i, value ->
            ExoItem.Builder().setUri(Uri.parse(value)).setMediaId(titles.getOrElse(i) { "Track" }).build()
        })
        exo.prepare()
        exo.playWhenReady = true
        exo.seekTo(uris.indexOf(uri.toString()).coerceAtLeast(0), 0L)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFF9B7BFF), background = Color(0xFF090B10))) {
                Column(Modifier.fillMaxSize().background(Color(0xFF090B10))) {
                    Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { finish() }) { Icon(Icons.Default.ArrowBack, "Back") }
                        Text(title, modifier = Modifier.weight(1f), maxLines = 1)
                    }
                    if (video) {
                        AndroidView(factory = { ctx -> PlayerView(ctx).apply { player = exo; useController = true } },
                            modifier = Modifier.fillMaxWidth().weight(1f))
                    } else {
                        Column(Modifier.fillMaxSize().weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                            Text("AK90", style = MaterialTheme.typography.displayLarge, color = Color(0xFF9B7BFF))
                            Spacer(Modifier.height(16.dp))
                            Text(title, style = MaterialTheme.typography.titleLarge)
                            AndroidView(factory = { ctx -> PlayerView(ctx).apply { player = exo; useController = true } },
                                modifier = Modifier.fillMaxWidth().height(130.dp))
                        }
                    }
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
