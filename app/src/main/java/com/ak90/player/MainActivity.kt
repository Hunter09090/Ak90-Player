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
import java.util.Locale

private val Bg = Color(0xFF090B10)
private val SurfaceDark = Color(0xFF151A25)
private val Purple = Color(0xFF9B7BFF)
private val SecondaryText = Color(0xFF9AA2B2)

data class LocalMedia(val uri: Uri, val name: String, val size: String, val folder: String, val video: Boolean)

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
    val prefs = remember { context.getSharedPreferences("ak90_library", android.content.Context.MODE_PRIVATE) }
    var tab by remember { mutableIntStateOf(0) }
    var videos by remember { mutableStateOf(emptyList<LocalMedia>()) }
    var audios by remember { mutableStateOf(emptyList<LocalMedia>()) }
    var videoGranted by remember { mutableStateOf(false) }
    var audioGranted by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var search by remember { mutableStateOf("") }
    var alphabetical by remember { mutableStateOf(false) }
    var favorites by remember { mutableStateOf(prefs.getStringSet("favorites", emptySet())?.toSet() ?: emptySet()) }
    val requested = remember {
        if (Build.VERSION.SDK_INT >= 33) arrayOf(Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_AUDIO)
        else arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }
    fun refreshPermissions() {
        if (Build.VERSION.SDK_INT >= 33) {
            videoGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_VIDEO) == PackageManager.PERMISSION_GRANTED
            audioGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_AUDIO) == PackageManager.PERMISSION_GRANTED
        } else {
            val allowed = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
            videoGranted = allowed
            audioGranted = allowed
        }
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { refreshPermissions() }
    LaunchedEffect(Unit) { refreshPermissions() }
    LaunchedEffect(videoGranted, audioGranted) {
        busy = true
        val found = withContext(Dispatchers.IO) {
            val v = if (videoGranted) scan(context, MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true) else emptyList()
            val a = if (audioGranted) scan(context, MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, false) else emptyList()
            v to a
        }
        videos = found.first
        audios = found.second
        busy = false
    }
    val allMedia = videos + audios
    val baseList = when (tab) {
        0 -> videos
        1 -> audios
        3 -> allMedia.filter { it.uri.toString() in favorites }
        else -> allMedia
    }
    val filtered = baseList.filter { it.name.contains(search, ignoreCase = true) }
        .let { if (alphabetical) it.sortedBy { item -> item.name.lowercase(Locale.getDefault()) } else it }

    MaterialTheme(colorScheme = darkColorScheme(primary = Purple, background = Bg, surface = SurfaceDark)) {
        Scaffold(containerColor = Bg, bottomBar = {
            NavigationBar(containerColor = SurfaceDark) {
                NavigationBarItem(tab == 0, { tab = 0 }, icon = { Icon(Icons.Default.VideoLibrary, null) }, label = { Text("Videos") })
                NavigationBarItem(tab == 1, { tab = 1 }, icon = { Icon(Icons.Default.MusicNote, null) }, label = { Text("Music") })
                NavigationBarItem(tab == 2, { tab = 2 }, icon = { Icon(Icons.Default.Folder, null) }, label = { Text("Folders") })
                NavigationBarItem(tab == 3, { tab = 3 }, icon = { Icon(Icons.Default.Favorite, null) }, label = { Text("Saved") })
                NavigationBarItem(tab == 4, { tab = 4 }, icon = { Icon(Icons.Default.Settings, null) }, label = { Text("Settings") })
            }
        }) { padding ->
            Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 18.dp)) {
                Spacer(Modifier.height(20.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(44.dp).background(Purple, RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.PlayArrow, null, tint = Color.White, modifier = Modifier.size(31.dp))
                    }
                    Spacer(Modifier.width(11.dp))
                    Column(Modifier.weight(1f)) {
                        Text("AK90 PLAYER", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black)
                        Text("YOUR MEDIA. YOUR SPACE.", color = SecondaryText, style = MaterialTheme.typography.labelSmall)
                    }
                    IconButton(onClick = { refreshPermissions() }) { Icon(Icons.Default.Refresh, "Refresh library", tint = Purple) }
                }
                Spacer(Modifier.height(22.dp))
                Text(listOf("Your videos", "Your music", "Browse folders", "Your favorites", "Preferences")[tab],
                    style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(12.dp))
                if (tab != 4) {
                    OutlinedTextField(
                        value = search, onValueChange = { search = it }, modifier = Modifier.fillMaxWidth(),
                        singleLine = true, placeholder = { Text("Search your media") },
                        leadingIcon = { Icon(Icons.Default.Search, null) },
                        trailingIcon = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (search.isNotEmpty()) IconButton(onClick = { search = "" }) { Icon(Icons.Default.Close, "Clear search") }
                                IconButton(onClick = { alphabetical = !alphabetical }) {
                                    Icon(if (alphabetical) Icons.Default.SortByAlpha else Icons.Default.Sort, "Change sorting")
                                }
                            }
                        }, shape = RoundedCornerShape(16.dp)
                    )
                    Spacer(Modifier.height(14.dp))
                }
                when {
                    tab == 4 -> SettingsScreen(videos.size, audios.size)
                    !videoGranted && !audioGranted -> EmptyPanel("Find your media", "Allow access to scan videos and music saved on this device.") { permissionLauncher.launch(requested) }
                    busy -> Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Purple) }
                    tab == 3 && filtered.isEmpty() -> EmptyPanel("No favorites yet", "Tap the heart on any video or song to save it.") {}
                    filtered.isEmpty() -> EmptyPanel("Nothing here yet", "Your local media will appear here after scanning.") { permissionLauncher.launch(requested) }
                    else -> {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            CountTile("VIDEOS", videos.size.toString(), Modifier.weight(1f))
                            CountTile("SONGS", audios.size.toString(), Modifier.weight(1f))
                        }
                        Spacer(Modifier.height(12.dp))
                        if (tab == 2) {
                            val groups = filtered.groupBy { it.folder }.toSortedMap()
                            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                groups.forEach { (folder, folderItems) ->
                                    item(key = "folder_" + folder) {
                                        Row(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Icon(Icons.Default.Folder, null, tint = Purple)
                                            Spacer(Modifier.width(8.dp))
                                            Text(folder, fontWeight = FontWeight.Bold)
                                            Spacer(Modifier.weight(1f))
                                            Text(folderItems.size.toString(), color = SecondaryText)
                                        }
                                    }
                                    items(folderItems, key = { it.uri.toString() }) { media ->
                                        MediaCard(media, media.uri.toString() in favorites, { onPlay(media, folderItems) }) {
                                            val updated = favorites.toMutableSet()
                                            if (!updated.add(media.uri.toString())) updated.remove(media.uri.toString())
                                            favorites = updated
                                            prefs.edit().putStringSet("favorites", updated).apply()
                                        }
                                    }
                                }
                            }
                        } else {
                            LazyColumn(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                                items(filtered, key = { it.uri.toString() }) { media ->
                                    MediaCard(media, media.uri.toString() in favorites, { onPlay(media, filtered) }) {
                                        val updated = favorites.toMutableSet()
                                        if (!updated.add(media.uri.toString())) updated.remove(media.uri.toString())
                                        favorites = updated
                                        prefs.edit().putStringSet("favorites", updated).apply()
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun scan(context: android.content.Context, source: Uri, video: Boolean): List<LocalMedia> {
    val fields = arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.SIZE, MediaStore.MediaColumns.RELATIVE_PATH)
    val output = mutableListOf<LocalMedia>()
    context.contentResolver.query(source, fields, null, null, MediaStore.MediaColumns.DATE_ADDED + " DESC")?.use { cursor ->
        val idIndex = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
        val nameIndex = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
        val sizeIndex = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
        val folderIndex = cursor.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)
        while (cursor.moveToNext()) {
            val id = cursor.getLong(idIndex)
            val name = cursor.getString(nameIndex) ?: "Untitled"
            val mb = cursor.getLong(sizeIndex) / (1024 * 1024)
            val path = if (folderIndex >= 0) cursor.getString(folderIndex).orEmpty() else ""
            val folder = path.trimEnd('/').substringAfterLast('/').ifBlank { "Internal storage" }
            output.add(LocalMedia(ContentUris.withAppendedId(source, id), name, "$mb MB", folder, video))
        }
    }
    return output
}

@Composable
private fun CountTile(label: String, count: String, modifier: Modifier) {
    Column(modifier.background(SurfaceDark, RoundedCornerShape(17.dp)).padding(15.dp)) {
        Text(count, color = Purple, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text(label, color = SecondaryText, style = MaterialTheme.typography.labelSmall)
    }
}
@Composable
private fun MediaCard(media: LocalMedia, favorite: Boolean, onClick: () -> Unit, onFavorite: () -> Unit) {
    Row(Modifier.fillMaxWidth().background(SurfaceDark, RoundedCornerShape(16.dp)).clickable(onClick = onClick).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(47.dp).background(Color(0xFF272D3B), RoundedCornerShape(13.dp)), contentAlignment = Alignment.Center) {
            Icon(if (media.video) Icons.Default.Movie else Icons.Default.MusicNote, null, tint = Purple)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(media.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
            Text(media.folder + " • " + media.size, color = SecondaryText, style = MaterialTheme.typography.bodySmall, maxLines = 1)
        }
        IconButton(onClick = onFavorite) {
            Icon(if (favorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder, "Favorite", tint = if (favorite) Purple else SecondaryText)
        }
        Icon(Icons.Default.PlayCircle, null, tint = Purple, modifier = Modifier.size(27.dp))
    }
}
@Composable
private fun EmptyPanel(title: String, message: String, action: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 28.dp).background(SurfaceDark, RoundedCornerShape(22.dp)).padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(Icons.Default.FolderOpen, null, tint = Purple, modifier = Modifier.size(42.dp))
        Spacer(Modifier.height(12.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Text(message, color = SecondaryText)
        Spacer(Modifier.height(16.dp))
        Button(onClick = action) { Text("Continue") }
    }
}
@Composable
private fun SettingsScreen(videoCount: Int, audioCount: Int) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        CountTile("TOTAL MEDIA", (videoCount + audioCount).toString(), Modifier.fillMaxWidth())
        listOf("Premium Dark interface", "Offline-first playback", "Favorites saved on this device", "Search and folder browsing", "Playback speed and subtitle controls").forEach { line ->
            Row(Modifier.fillMaxWidth().background(SurfaceDark, RoundedCornerShape(14.dp)).padding(15.dp)) {
                Icon(Icons.Default.CheckCircle, null, tint = Purple)
                Spacer(Modifier.width(12.dp))
                Text(line)
            }
        }
        Text("Ak90 Player • Version 0.2.0", color = SecondaryText, style = MaterialTheme.typography.labelSmall)
    }
}
