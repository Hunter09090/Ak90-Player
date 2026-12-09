package com.ak90.player

import android.Manifest
import android.content.ContentUris
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val Bg = Color(0xFF090B10)
private val SurfaceDark = Color(0xFF151A25)
private val Purple = Color(0xFF9B7BFF)
private val SecondaryText = Color(0xFF9AA2B2)

data class LocalMedia(val uri: Uri, val name: String, val size: String, val video: Boolean)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.rgb(9, 11, 16)
        window.navigationBarColor = android.graphics.Color.rgb(9, 11, 16)
        setContent { Ak90Home { media, queue -> openMedia(media, queue) } }
    }
    private fun openMedia(media: LocalMedia, queue: List<LocalMedia>) {
        startActivity(Intent(this, PlayerActivity::class.java).apply {
            putExtra("uri", media.uri.toString())
            putExtra("title", media.name)
            putExtra("video", media.video)
            putStringArrayListExtra("queue", ArrayList(queue.map { it.uri.toString() }))
            putStringArrayListExtra("titles", ArrayList(queue.map { it.name }))
        })
    }
}

@Composable
private fun Ak90Home(onPlay: (LocalMedia, List<LocalMedia>) -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var tab by remember { mutableIntStateOf(0) }
    var videos by remember { mutableStateOf(emptyList<LocalMedia>()) }
    var audios by remember { mutableStateOf(emptyList<LocalMedia>()) }
    var granted by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val requested = remember {
        if (Build.VERSION.SDK_INT >= 33) arrayOf(Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_AUDIO)
        else arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        granted = requested.any { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }
    }
    LaunchedEffect(Unit) {
        granted = requested.any { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }
    }
    LaunchedEffect(granted) {
        if (granted) {
            busy = true
            val found = withContext(Dispatchers.IO) {
                scan(context, MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true) to
                    scan(context, MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, false)
            }
            videos = found.first
            audios = found.second
            busy = false
        }
    }
    MaterialTheme(colorScheme = darkColorScheme(primary = Purple, background = Bg, surface = SurfaceDark)) {
        Scaffold(containerColor = Bg, bottomBar = {
            NavigationBar(containerColor = SurfaceDark) {
                NavigationBarItem(tab == 0, { tab = 0 }, icon = { Icon(Icons.Default.VideoLibrary, null) }, label = { Text("Videos") })
                NavigationBarItem(tab == 1, { tab = 1 }, icon = { Icon(Icons.Default.MusicNote, null) }, label = { Text("Music") })
                NavigationBarItem(tab == 2, { tab = 2 }, icon = { Icon(Icons.Default.Folder, null) }, label = { Text("Folders") })
                NavigationBarItem(tab == 3, { tab = 3 }, icon = { Icon(Icons.Default.Settings, null) }, label = { Text("Settings") })
            }
        }) { padding ->
            Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 20.dp)) {
                Spacer(Modifier.height(22.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(46.dp).background(Purple, RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.PlayArrow, null, tint = Color.White, modifier = Modifier.size(32.dp))
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("AK90 PLAYER", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black)
                        Text("YOUR MEDIA. YOUR SPACE.", color = SecondaryText, style = MaterialTheme.typography.labelSmall)
                    }
                    IconButton(onClick = { if (granted) tab = 0 else permissionLauncher.launch(requested) }) {
                        Icon(Icons.Default.Refresh, "Refresh", tint = Purple)
                    }
                }
                Spacer(Modifier.height(26.dp))
                Text(listOf("Your videos", "Your music", "Browse folders", "Preferences")[tab],
                    style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(16.dp))
                if (!granted) {
                    EmptyPanel("Find your media", "Allow access to scan videos and music saved on this device.") { permissionLauncher.launch(requested) }
                } else if (tab == 3) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        listOf("Premium Dark appearance", "Offline-first playback", "Your media stays on this device").forEach {
                            Row(Modifier.fillMaxWidth().background(SurfaceDark, RoundedCornerShape(14.dp)).padding(16.dp)) {
                                Icon(Icons.Default.CheckCircle, null, tint = Purple)
                                Spacer(Modifier.width(12.dp))
                                Text(it)
                            }
                        }
                    }
                } else {
                    val current = when (tab) { 1 -> audios; 2 -> videos + audios; else -> videos }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CountTile("VIDEOS", videos.size.toString(), Modifier.weight(1f))
                        CountTile("SONGS", audios.size.toString(), Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(16.dp))
                    when {
                        busy -> Box(Modifier.fillMaxWidth().padding(30.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                        current.isEmpty() -> EmptyPanel("Nothing here yet", "Your local media will appear here after scanning.") { permissionLauncher.launch(requested) }
                        else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                            items(current, key = { it.uri.toString() }) { item -> MediaCard(item) { onPlay(item, current) } }
                        }
                    }
                }
            }
        }
    }
}

private fun scan(context: android.content.Context, source: Uri, video: Boolean): List<LocalMedia> {
    val fields = arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.SIZE)
    val output = mutableListOf<LocalMedia>()
    context.contentResolver.query(source, fields, null, null, MediaStore.MediaColumns.DATE_ADDED + " DESC")?.use { cursor ->
        val idIndex = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
        val nameIndex = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
        val sizeIndex = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
        while (cursor.moveToNext()) {
            val id = cursor.getLong(idIndex)
            val name = cursor.getString(nameIndex) ?: "Untitled"
            val mb = cursor.getLong(sizeIndex) / (1024 * 1024)
            output.add(LocalMedia(ContentUris.withAppendedId(source, id), name, mb.toString() + " MB", video))
        }
    }
    return output
}

@Composable
private fun CountTile(label: String, count: String, modifier: Modifier) {
    Column(modifier.background(SurfaceDark, RoundedCornerShape(17.dp)).padding(16.dp)) {
        Text(count, color = Purple, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text(label, color = SecondaryText, style = MaterialTheme.typography.labelSmall)
    }
}
@Composable
private fun MediaCard(media: LocalMedia, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().background(SurfaceDark, RoundedCornerShape(16.dp)).clickable(onClick = onClick).padding(13.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(48.dp).background(Color(0xFF272D3B), RoundedCornerShape(13.dp)), contentAlignment = Alignment.Center) {
            Icon(if (media.video) Icons.Default.Movie else Icons.Default.MusicNote, null, tint = Purple)
        }
        Spacer(Modifier.width(13.dp))
        Column(Modifier.weight(1f)) {
            Text(media.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
            Text(media.size, color = SecondaryText, style = MaterialTheme.typography.bodySmall)
        }
        Icon(Icons.Default.PlayCircle, null, tint = Purple, modifier = Modifier.size(28.dp))
    }
}
@Composable
private fun EmptyPanel(title: String, message: String, action: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 30.dp).background(SurfaceDark, RoundedCornerShape(22.dp)).padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(Icons.Default.FolderOpen, null, tint = Purple, modifier = Modifier.size(42.dp))
        Spacer(Modifier.height(12.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Text(message, color = SecondaryText)
        Spacer(Modifier.height(16.dp))
        Button(onClick = action) { Text("Continue") }
    }
}
