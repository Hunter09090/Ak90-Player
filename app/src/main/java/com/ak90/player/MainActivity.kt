package com.ak90.player

import android.Manifest
import android.content.ContentUris
import android.content.Intent
import android.widget.ImageView
import android.graphics.Matrix
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.util.Size
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.GestureDetector
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.animateContentSize
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

private val Bg = Color(0xFF080B16)
private val SurfaceDark = Color(0xFF121A2B)
private val SurfaceLight = Color(0xFF1A2540)
private val Purple = Color(0xFF9B7BFF)
private val Blue = Color(0xFF438BFF)
private val Cyan = Color(0xFF36D7E8)
private val SecondaryText = Color(0xFFA5B0C6)

@Composable
private fun secondaryTextColor(): Color =
    if (MaterialTheme.colorScheme.onBackground == Color.White) SecondaryText else Color(0xFF64748B)
private val AccentGradient = Brush.linearGradient(listOf(Purple, Blue, Cyan))
private val CardGradient = Brush.linearGradient(listOf(Color(0xFF24214A), Color(0xFF142D50), Color(0xFF102B39)))

@Composable
private fun themeCardBrush(): Brush =
    if (MaterialTheme.colorScheme.onBackground == Color.White) CardGradient
    else Brush.linearGradient(listOf(Color.White, Color(0xFFEAF0FA)))

data class LocalMedia(val uri: Uri, val name: String, val size: String, val folder: String, val video: Boolean, val sizeBytes: Long = 0L, val dateAdded: Long = 0L, val durationMs: Long = 0L, val mimeType: String = "", val width: Int = 0, val height: Int = 0)
data class LocalPicture(val uri: Uri, val name: String, val folder: String)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.rgb(8, 11, 22)
        window.navigationBarColor = android.graphics.Color.rgb(18, 26, 43)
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
    var picturesGranted by remember { mutableStateOf(false) }
    var pictures by remember { mutableStateOf(emptyList<LocalPicture>()) }
    var moreExpanded by remember { mutableStateOf(false) }
    var compactUi by remember { mutableStateOf(prefs.getBoolean("compact_ui", true)) }
    var busy by remember { mutableStateOf(false) }
    var search by remember { mutableStateOf("") }
    var alphabetical by remember { mutableStateOf(prefs.getBoolean("alphabetical", false)) }
    var videoSortMode by remember { mutableStateOf(prefs.getString("video_sort_mode", prefs.getString("sort_mode", "Name (A–Z)")) ?: "Name (A–Z)") }
    var musicSortMode by remember { mutableStateOf(prefs.getString("music_sort_mode", "Name (A–Z)") ?: "Name (A–Z)") }
    val sortMode = if (tab == 1) musicSortMode else videoSortMode
    var sortMenu by remember { mutableStateOf(false) }
    var videoGridView by remember { mutableStateOf(prefs.getBoolean("video_grid_view", prefs.getBoolean("grid_view", false))) }
    var musicGridView by remember { mutableStateOf(prefs.getBoolean("music_grid_view", false)) }
    val gridView = if (tab == 1) musicGridView else videoGridView
    fun updateSortMode(value: String) {
        if (tab == 1) { musicSortMode = value; prefs.edit().putString("music_sort_mode", value).apply() }
        else { videoSortMode = value; prefs.edit().putString("video_sort_mode", value).apply() }
    }
    fun updateGridView(value: Boolean) {
        if (tab == 1) { musicGridView = value; prefs.edit().putBoolean("music_grid_view", value).apply() }
        else { videoGridView = value; prefs.edit().putBoolean("video_grid_view", value).apply() }
    }
    var selectionMode by remember { mutableStateOf(false) }
    var selectedUris by remember { mutableStateOf<Set<String>>(emptySet()) }
    var themeMode by remember { mutableStateOf((prefs.getString("theme_mode", "Gradient") ?: "Gradient").let { if (it in listOf("Premium", "Luxury", "Default", "AMOLED Black")) "Gradient" else it }) }
    var favorites by remember { mutableStateOf(prefs.getStringSet("favorites", emptySet())?.toSet() ?: emptySet()) }
    var recentUri by remember { mutableStateOf(prefs.getString("recent_uri", null)) }
    val requested = remember {
        if (Build.VERSION.SDK_INT >= 34) arrayOf(Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_AUDIO, Manifest.permission.READ_MEDIA_IMAGES, "android.permission.READ_MEDIA_VISUAL_USER_SELECTED")
        else if (Build.VERSION.SDK_INT >= 33) arrayOf(Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_AUDIO, Manifest.permission.READ_MEDIA_IMAGES)
        else arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }
    fun refreshPermissions() {
        if (Build.VERSION.SDK_INT >= 33) {
            videoGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_VIDEO) == PackageManager.PERMISSION_GRANTED
            audioGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_AUDIO) == PackageManager.PERMISSION_GRANTED
            picturesGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED || (Build.VERSION.SDK_INT >= 34 && ContextCompat.checkSelfPermission(context, "android.permission.READ_MEDIA_VISUAL_USER_SELECTED") == PackageManager.PERMISSION_GRANTED)
        } else {
            val allowed = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
            videoGranted = allowed
            audioGranted = allowed
            picturesGranted = allowed
        }
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { refreshPermissions() }
    LaunchedEffect(Unit) { refreshPermissions() }
    LaunchedEffect(videoGranted, audioGranted, picturesGranted) {
        busy = true
        val found = withContext(Dispatchers.IO) {
            val v = if (videoGranted) scan(context, MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true) else emptyList()
            val a = if (audioGranted) scan(context, MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, false) else emptyList()
            val images = if (picturesGranted) scanPictures(context) else emptyList()
            Triple(v, a, images)
        }
        videos = found.first
        audios = found.second
        pictures = found.third
        busy = false
    }
    val allMedia = videos + audios
    val baseList = when (tab) {
        0 -> videos
        1 -> audios
        3 -> allMedia.filter { it.uri.toString() in favorites }
        6 -> prefs.getString("history_uris", "").orEmpty().split("\n").filter { it.isNotBlank() }.mapNotNull { saved -> allMedia.firstOrNull { it.uri.toString() == saved } }
        else -> allMedia
    }
    val filtered = baseList.filter { it.name.contains(search, ignoreCase = true) }.let { list ->
        when (sortMode) {
            "Name (Z–A)" -> list.sortedByDescending { it.name.lowercase(Locale.getDefault()) }
            "File size (largest)" -> list.sortedByDescending { it.sizeBytes }
            "File size (smallest)" -> list.sortedBy { it.sizeBytes }
            "Date added (newest)" -> list.sortedByDescending { it.dateAdded }
            "Date added (oldest)" -> list.sortedBy { it.dateAdded }
            "Duration (longest)" -> list.sortedByDescending { it.durationMs }
            "Duration (shortest)" -> list.sortedBy { it.durationMs }
            "Resolution (highest)" -> list.sortedByDescending { it.width.toLong() * it.height.toLong() }
            "Resolution (lowest)" -> list.sortedBy { it.width.toLong() * it.height.toLong() }
            "File type" -> list.sortedBy { it.mimeType.lowercase(Locale.getDefault()) }
            "Folder" -> list.sortedWith(compareBy<LocalMedia> { it.folder.lowercase(Locale.getDefault()) }.thenBy { it.name.lowercase(Locale.getDefault()) })
            "Media type" -> list.sortedBy { if (it.video) 0 else 1 }
            else -> list.sortedBy { it.name.lowercase(Locale.getDefault()) }
        }
    }
    fun toggleSelected(media: LocalMedia) {
        val key = media.uri.toString()
        selectedUris = selectedUris.toMutableSet().also { if (!it.add(key)) it.remove(key) }
    }
    val recentMedia = allMedia.firstOrNull { it.uri.toString() == recentUri }
    fun playMedia(media: LocalMedia, queue: List<LocalMedia>) {
        recentUri = media.uri.toString()
        val history = prefs.getString("history_uris", "").orEmpty().split("\n").filter { it.isNotBlank() }
        val updatedHistory = (listOf(media.uri.toString()) + history).distinct().take(40)
        prefs.edit().putString("recent_uri", recentUri).putString("history_uris", updatedHistory.joinToString("\n")).apply()
        onPlay(media, queue)
    }
    fun handleMediaTap(media: LocalMedia, queue: List<LocalMedia>) {
        if (selectionMode) toggleSelected(media) else playMedia(media, queue)
    }

    MaterialTheme(colorScheme = when (themeMode) {
        "White" -> lightColorScheme(primary = Blue, secondary = Color(0xFF53627A), tertiary = Cyan, background = Color.White, surface = Color.White, onBackground = Color(0xFF182033), onSurface = Color(0xFF182033))
        "Gold + White" -> lightColorScheme(primary = Color(0xFFB8872B), secondary = Color(0xFF8A641D), tertiary = Color(0xFFD8B66A), background = Color(0xFFFFFDF8), surface = Color.White, onBackground = Color(0xFF292316), onSurface = Color(0xFF292316))
        "Green + White" -> lightColorScheme(primary = Color(0xFF168653), secondary = Color(0xFF247A56), tertiary = Color(0xFF5DBB8A), background = Color(0xFFF8FFFB), surface = Color.White, onBackground = Color(0xFF14271E), onSurface = Color(0xFF14271E))
        else -> darkColorScheme(primary = if (themeMode == "Dark") Color(0xFF8EA4C8) else Blue, secondary = Cyan, tertiary = Purple, background = if (themeMode == "Dark") Color(0xFF090B0F) else Bg, surface = if (themeMode == "Dark") Color(0xFF15191F) else SurfaceDark, onBackground = Color.White, onSurface = Color.White)
    }) {
        Scaffold(containerColor = Color.Transparent, contentColor = MaterialTheme.colorScheme.onBackground, bottomBar = {
            NavigationBar(containerColor = when (themeMode) { "White" -> Color.White; "Gold + White" -> Color(0xFFFFF9EA); "Green + White" -> Color(0xFFEFFAF3); "Dark" -> Color(0xFF15191F); else -> MaterialTheme.colorScheme.surface }, contentColor = if (themeMode in listOf("White", "Gold + White", "Green + White")) Color(0xFF182033) else Color.White) {
                NavigationBarItem(selected = tab == 0, onClick = { tab = 0 }, icon = { Icon(Icons.Default.VideoLibrary, null) }, label = { Text("Videos", maxLines = 1) })
                NavigationBarItem(selected = tab == 1, onClick = { tab = 1 }, icon = { Icon(Icons.Default.MusicNote, null) }, label = { Text("Music", maxLines = 1) })
                NavigationBarItem(selected = tab == 7, onClick = { tab = 7 }, icon = { Icon(Icons.Default.PhotoLibrary, null) }, label = { Text("Pictures", maxLines = 1) })
                NavigationBarItem(selected = tab in listOf(2, 3, 4, 5, 6), onClick = { moreExpanded = true }, icon = {
                    Box {
                        Icon(Icons.Default.MoreHoriz, null)
                        DropdownMenu(expanded = moreExpanded, onDismissRequest = { moreExpanded = false }) {
                            listOf(Triple(2, "Folders", Icons.Default.Folder), Triple(3, "Saved", Icons.Default.Favorite), Triple(5, "Playlists", Icons.Default.QueueMusic), Triple(6, "History", Icons.Default.History), Triple(4, "Settings", Icons.Default.Settings)).forEach { item ->
                                DropdownMenuItem(text = { Text(item.second) }, leadingIcon = { Icon(item.third, null) }, onClick = { tab = item.first; moreExpanded = false })
                            }
                        }
                    }
                }, label = { Text("More", maxLines = 1) })
            }
        }) { padding ->
            val screenConfig = androidx.compose.ui.platform.LocalConfiguration.current
            val compactScreen = compactUi || screenConfig.screenWidthDp < 340
            Column(Modifier.fillMaxSize().background(when (themeMode) { "White" -> Brush.verticalGradient(listOf(Color.White, Color(0xFFF2F6FC))); "Gold + White" -> Brush.verticalGradient(listOf(Color(0xFFFFFDF8), Color(0xFFF7EEDB))); "Green + White" -> Brush.verticalGradient(listOf(Color(0xFFF8FFFB), Color(0xFFE7F5EC))); "Dark" -> Brush.verticalGradient(listOf(Color(0xFF090B0F), Color(0xFF171D27))); else -> Brush.linearGradient(listOf(Color(0xFF080B16), Color(0xFF17264A), Color(0xFF101B35))) }).padding(padding).padding(horizontal = if (compactScreen) 12.dp else 18.dp).animateContentSize(tween(260))) {
                Spacer(Modifier.height(if (compactScreen) 8.dp else 14.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Image(painter = painterResource(R.drawable.ic_launcher), contentDescription = "Ak90 Player", modifier = Modifier.size(if (compactScreen) 40.dp else 48.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text("AK90 PLAYER", style = if (compactScreen) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("A NEW WAY TO EXPERIENCE MEDIA", color = secondaryTextColor(), style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    IconButton(onClick = { tab = 4 }) { Icon(Icons.Default.Settings, "Settings", tint = Cyan) }
                }
                Spacer(Modifier.height(if (compactScreen) 8.dp else 14.dp))
                if (tab !in listOf(4, 5, 6, 7)) {
                    HeroPanel(videos.size, audios.size, tab, compactScreen)
                    Spacer(Modifier.height(if (compactScreen) 8.dp else 14.dp))
                    OutlinedTextField(
                        value = search, onValueChange = { search = it }, modifier = Modifier.fillMaxWidth().height(50.dp),
                        singleLine = true, placeholder = { Text("Search...", style = MaterialTheme.typography.bodySmall) },
                        leadingIcon = { Icon(Icons.Default.Search, null, tint = Cyan) },
                        trailingIcon = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (search.isNotEmpty()) IconButton(onClick = { search = "" }) { Icon(Icons.Default.Close, "Clear search") }
                                IconButton(onClick = {
                                    updateSortMode(if (sortMode == "Name (A–Z)") "Name (Z–A)" else "Name (A–Z)")
                                }) {
                                    Icon(Icons.Default.SortByAlpha, "Toggle name sorting", tint = Purple)
                                }
                            }
                        }, shape = RoundedCornerShape(13.dp), textStyle = MaterialTheme.typography.bodySmall, colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Purple, unfocusedBorderColor = MaterialTheme.colorScheme.surfaceVariant,
                            focusedContainerColor = MaterialTheme.colorScheme.surface, unfocusedContainerColor = MaterialTheme.colorScheme.surface
                        )
                    )
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(filtered.size.toString() + " items", color = secondaryTextColor(), style = MaterialTheme.typography.labelSmall)
                        Spacer(Modifier.weight(1f))
                        Box {
                            TextButton(onClick = { sortMenu = true }, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)) {
                                Icon(Icons.Default.Sort, null, tint = Cyan, modifier = Modifier.size(17.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Sort: " + sortMode, maxLines = 1, style = MaterialTheme.typography.labelSmall)
                            }
                            DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                                listOf("Name (A–Z)", "Name (Z–A)", "File size (largest)", "File size (smallest)", "Date added (newest)", "Date added (oldest)", "Duration (longest)", "Duration (shortest)", "Resolution (highest)", "Resolution (lowest)", "File type", "Folder", "Media type").forEach { option ->
                                    DropdownMenuItem(text = { Text(option) }, onClick = { updateSortMode(option); sortMenu = false })
                                }
                            }
                        }
                        IconButton(onClick = { updateGridView(!gridView) }) {
                            Icon(if (gridView) Icons.Default.ViewList else Icons.Default.GridView, if (gridView) "List view" else "Grid view", tint = Cyan)
                        }
                        IconButton(onClick = { selectionMode = !selectionMode; if (!selectionMode) selectedUris = emptySet() }) {
                            Icon(if (selectionMode) Icons.Default.Close else Icons.Default.Checklist, if (selectionMode) "Exit selection" else "Select multiple", tint = Purple)
                        }
                    }
                    if (selectionMode) {
                        Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface, RoundedCornerShape(12.dp)).padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("${selectedUris.size} selected", color = Cyan, style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                            TextButton(onClick = { selectedUris = filtered.map { it.uri.toString() }.toSet() }) { Text("Select all") }
                            TextButton(onClick = {
                                favorites = favorites + selectedUris
                                prefs.edit().putStringSet("favorites", favorites).apply()
                                selectedUris = emptySet()
                                selectionMode = false
                            }, enabled = selectedUris.isNotEmpty()) { Text("Save") }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                } else {
                    Text(when (tab) { 4 -> "Settings"; 5 -> "Playlists"; 6 -> "History"; 7 -> "Pictures"; else -> "Library" }, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 1)
                    Spacer(Modifier.height(8.dp))
                }
                when {
                    tab == 4 -> SettingsScreen(videos.size, audios.size, compactUi, themeMode, { enabled -> compactUi = enabled; prefs.edit().putBoolean("compact_ui", enabled).apply() }, { value -> themeMode = value; prefs.edit().putString("theme_mode", value).apply() })
                    tab == 5 -> PlaylistScreen(allMedia) { media, queue -> playMedia(media, queue) }
                    tab == 7 && !picturesGranted -> EmptyPanel("Allow picture access", "Ak90 Player needs photo access to show your device pictures.") { permissionLauncher.launch(requested) }
                    tab == 7 && busy -> Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Cyan) }
                    tab == 7 -> PicturesScreen(pictures)
                    tab == 6 && filtered.isEmpty() -> EmptyPanel("No playback history", "Videos and songs you play will appear here.") {}
                    !videoGranted && !audioGranted && tab != 7 -> EmptyPanel("Find your media", "Allow access to scan videos and music saved on this device.") { permissionLauncher.launch(requested) }
                    busy -> Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = Cyan)
                    }
                    tab == 3 && filtered.isEmpty() -> EmptyPanel("No favorites yet", "Tap the heart on any video or song to save it.") {}
                    filtered.isEmpty() -> EmptyPanel("Nothing here yet", "Your local media will appear here after scanning.") { permissionLauncher.launch(requested) }
                    else -> {
                        if (tab == 2 && !gridView) {
                            val groups = filtered.groupBy { it.folder }.toSortedMap()
                            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                groups.forEach { (folder, folderItems) ->
                                    item(key = "folder_" + folder) {
                                        Row(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Icon(Icons.Default.Folder, null, tint = Cyan)
                                            Spacer(Modifier.width(8.dp))
                                            Text(folder, fontWeight = FontWeight.Bold)
                                            Spacer(Modifier.weight(1f))
                                            Text(folderItems.size.toString(), color = secondaryTextColor())
                                        }
                                    }
                                    items(folderItems, key = { it.uri.toString() }) { media ->
                                        MediaCard(media, media.uri.toString() in favorites, { handleMediaTap(media, folderItems) }, selected = media.uri.toString() in selectedUris, selectionMode = selectionMode) {
                                            val updated = favorites.toMutableSet()
                                            if (!updated.add(media.uri.toString())) updated.remove(media.uri.toString())
                                            favorites = updated
                                            prefs.edit().putStringSet("favorites", updated).apply()
                                        }
                                    }
                                }
                            }
                        } else if (gridView) {
                            LazyVerticalGrid(columns = GridCells.Adaptive(minSize = 145.dp), verticalArrangement = Arrangement.spacedBy(9.dp), horizontalArrangement = Arrangement.spacedBy(9.dp), contentPadding = PaddingValues(bottom = 12.dp)) {
                                gridItems(filtered, key = { it.uri.toString() }) { media ->
                                    MediaGridCard(media, media.uri.toString() in favorites, { handleMediaTap(media, filtered) }, selected = media.uri.toString() in selectedUris, selectionMode = selectionMode) {
                                        val updated = favorites.toMutableSet()
                                        if (!updated.add(media.uri.toString())) updated.remove(media.uri.toString())
                                        favorites = updated
                                        prefs.edit().putStringSet("favorites", updated).apply()
                                    }
                                }
                            }
                        } else {
                            LazyColumn(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                                items(filtered, key = { it.uri.toString() }) { media ->
                                    MediaCard(media, media.uri.toString() in favorites, { handleMediaTap(media, filtered) }, selected = media.uri.toString() in selectedUris, selectionMode = selectionMode) {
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

@Composable
private fun HeroPanel(videoCount: Int, audioCount: Int, tab: Int, compact: Boolean) {
    val pulseTransition = rememberInfiniteTransition(label = "heroPulse")
    val pulse by pulseTransition.animateFloat(initialValue = 0.94f, targetValue = 1f, animationSpec = infiniteRepeatable(animation = tween(1200), repeatMode = RepeatMode.Reverse), label = "heroPulseAlpha")
    Row(
        Modifier.fillMaxWidth().background(AccentGradient, RoundedCornerShape(18.dp)).padding(horizontal = 14.dp, vertical = 11.dp).animateContentSize(tween(260)),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                when (tab) { 0 -> "Your videos. Your big screen."; 1 -> "Your music. Your sound."; 2 -> "Your folders. One library."; 3 -> "Your personal collection."; else -> "Play it your way." },
                color = Color.White, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Text("$videoCount VIDEOS  •  $audioCount SONGS", color = Cyan, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
        Icon(Icons.Default.GraphicEq, null, tint = Color.White, modifier = Modifier.size(27.dp).graphicsLayer { alpha = pulse; scaleX = pulse; scaleY = pulse })
    }
}

@Composable
private fun MiniStat(label: String, value: String, compact: Boolean) {
    Column(Modifier.background(Color(0x33242F55), RoundedCornerShape(9.dp)).padding(horizontal = if (compact) 7.dp else 9.dp, vertical = if (compact) 3.dp else 5.dp)) {
        Text(value, color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
        Text(label, color = secondaryTextColor(), style = MaterialTheme.typography.labelSmall, maxLines = 1)
    }
}

private fun scan(context: android.content.Context, source: Uri, video: Boolean): List<LocalMedia> {
    val common = listOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.SIZE, MediaStore.MediaColumns.RELATIVE_PATH, MediaStore.MediaColumns.DATE_ADDED, MediaStore.MediaColumns.MIME_TYPE)
    val fields = (common + if (video) listOf(MediaStore.Video.VideoColumns.DURATION, MediaStore.Video.VideoColumns.WIDTH, MediaStore.Video.VideoColumns.HEIGHT) else listOf(MediaStore.Audio.AudioColumns.DURATION)).toTypedArray()
    val output = mutableListOf<LocalMedia>()
    context.contentResolver.query(source, fields, null, null, MediaStore.MediaColumns.DATE_ADDED + " DESC")?.use { cursor ->
        val idIndex = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
        val nameIndex = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
        val sizeIndex = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
        val folderIndex = cursor.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)
        val dateIndex = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_ADDED)
        val mimeIndex = cursor.getColumnIndex(MediaStore.MediaColumns.MIME_TYPE)
        val durationIndex = cursor.getColumnIndex(if (video) MediaStore.Video.VideoColumns.DURATION else MediaStore.Audio.AudioColumns.DURATION)
        val widthIndex = if (video) cursor.getColumnIndex(MediaStore.Video.VideoColumns.WIDTH) else -1
        val heightIndex = if (video) cursor.getColumnIndex(MediaStore.Video.VideoColumns.HEIGHT) else -1
        while (cursor.moveToNext()) {
            val id = cursor.getLong(idIndex)
            val name = cursor.getString(nameIndex) ?: "Untitled"
            val mb = cursor.getLong(sizeIndex) / (1024 * 1024)
            val path = if (folderIndex >= 0) cursor.getString(folderIndex).orEmpty() else ""
            val folder = path.trimEnd('/').substringAfterLast('/').ifBlank { "Internal storage" }
            output.add(LocalMedia(ContentUris.withAppendedId(source, id), name, "$mb MB", folder, video, cursor.getLong(sizeIndex), if (dateIndex >= 0) cursor.getLong(dateIndex) else 0L, if (durationIndex >= 0) cursor.getLong(durationIndex) else 0L, if (mimeIndex >= 0) cursor.getString(mimeIndex).orEmpty() else "", if (widthIndex >= 0) cursor.getInt(widthIndex) else 0, if (heightIndex >= 0) cursor.getInt(heightIndex) else 0))
        }
    }
    return output
}


private fun scanPictures(context: android.content.Context): List<LocalPicture> {
    val source = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
    val fields = arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.RELATIVE_PATH)
    val output = mutableListOf<LocalPicture>()
    context.contentResolver.query(source, fields, null, null, MediaStore.MediaColumns.DATE_ADDED + " DESC")?.use { cursor ->
        val idIndex = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
        val nameIndex = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
        val folderIndex = cursor.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)
        while (cursor.moveToNext()) {
            val id = cursor.getLong(idIndex)
            val name = cursor.getString(nameIndex) ?: "Picture"
            val path = if (folderIndex >= 0) cursor.getString(folderIndex).orEmpty() else ""
            val folder = path.trimEnd('/').substringAfterLast('/').ifBlank { "Pictures" }
            output.add(LocalPicture(ContentUris.withAppendedId(source, id), name, folder))
        }
    }
    return output
}

@Composable
private fun PicturesScreen(pictures: List<LocalPicture>) {
    var selectedIndex by remember { mutableIntStateOf(-1) }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("All pictures", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(pictures.size.toString() + " images on this device", color = secondaryTextColor(), style = MaterialTheme.typography.bodySmall)
            }
            Icon(Icons.Default.PhotoLibrary, null, tint = Cyan)
        }
        if (pictures.isEmpty()) {
            EmptyPanel("No pictures found", "Images from your device folders will appear here.") {}
        } else {
            LazyVerticalGrid(columns = GridCells.Adaptive(minSize = 104.dp), modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                gridItems(pictures, key = { it.uri.toString() }) { picture ->
                    Column(Modifier.fillMaxWidth().clickable { selectedIndex = pictures.indexOf(picture) }, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        AndroidView(factory = { ctx -> ImageView(ctx).apply {
                            scaleType = ImageView.ScaleType.CENTER_CROP
                            setBackgroundColor(android.graphics.Color.rgb(24, 34, 55))
                        } }, update = { if (it.tag != picture.uri) { it.tag = picture.uri; it.setImageURI(picture.uri) } }, modifier = Modifier.fillMaxWidth().aspectRatio(1f))
                        Text(picture.name, color = MaterialTheme.colorScheme.onBackground, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
    if (selectedIndex >= 0 && selectedIndex < pictures.size) {
        val picture = pictures[selectedIndex]
        var resetToken by remember(selectedIndex) { mutableIntStateOf(0) }
        Dialog(onDismissRequest = { selectedIndex = -1 }, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
            Column(Modifier.fillMaxSize().background(Color.Black)) {
                Row(Modifier.fillMaxWidth().background(Color(0xEE101827)).padding(horizontal = 5.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { selectedIndex = -1 }) { Icon(Icons.Default.Close, "Close viewer", tint = Color.White) }
                    Column(Modifier.weight(1f)) {
                        Text(picture.name, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                        Text((selectedIndex + 1).toString() + " / " + pictures.size + "  •  " + picture.folder, color = secondaryTextColor(), style = MaterialTheme.typography.labelSmall, maxLines = 1)
                    }
                    IconButton(onClick = { resetToken++ }) { Icon(Icons.Default.ZoomOutMap, "Reset zoom", tint = Cyan) }
                    IconButton(onClick = { if (selectedIndex > 0) selectedIndex-- }) { Icon(Icons.Default.ChevronLeft, "Previous picture", tint = Color.White) }
                    IconButton(onClick = { if (selectedIndex < pictures.lastIndex) selectedIndex++ }) { Icon(Icons.Default.ChevronRight, "Next picture", tint = Color.White) }
                }
                AndroidView(factory = { ctx -> ZoomableImageView(ctx).apply { onSwipe = { direction -> selectedIndex = (selectedIndex + direction).coerceIn(0, pictures.lastIndex) } } }, update = { view ->
                    if (view.tag != picture.uri) { view.tag = picture.uri; view.setImageURI(picture.uri) }
                    view.resetToken = resetToken
                    view.onSwipe = { direction -> selectedIndex = (selectedIndex + direction).coerceIn(0, pictures.lastIndex) }
                }, modifier = Modifier.fillMaxWidth().weight(1f))
                Row(Modifier.fillMaxWidth().background(Color(0xEE101827)).padding(vertical = 7.dp), horizontalArrangement = Arrangement.Center) {
                    Text("Swipe left/right for next/previous  •  Pinch to zoom  •  Double tap to zoom", color = secondaryTextColor(), style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

private class ZoomableImageView(context: android.content.Context) : ImageView(context) {
    private val matrixValues = Matrix()
    private var scaleFactor = 1f
    private var lastX = 0f
    private var lastY = 0f
    private var downX = 0f
    private var downY = 0f
    var onSwipe: ((Int) -> Unit)? = null
    private var appliedReset = -1
    var resetToken: Int = 0
        set(value) { field = value; if (appliedReset != value) { appliedReset = value; fitImage() } }
    private val scaleDetector = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(detector: ScaleGestureDetector): Boolean {
            val next = (scaleFactor * detector.scaleFactor).coerceIn(1f, 6f)
            matrixValues.postScale(next / scaleFactor, next / scaleFactor, detector.focusX, detector.focusY)
            scaleFactor = next
            imageMatrix = matrixValues
            return true
        }
    })
    private val gestureDetector = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDoubleTap(e: MotionEvent): Boolean {
            val next = if (scaleFactor > 1.05f) 1f else 2.5f
            matrixValues.postScale(next / scaleFactor, next / scaleFactor, e.x, e.y)
            scaleFactor = next
            imageMatrix = matrixValues
            return true
        }
    })
    init { scaleType = ScaleType.MATRIX; setBackgroundColor(android.graphics.Color.BLACK) }
    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) { super.onSizeChanged(w, h, oldw, oldh); fitImage() }
    override fun setImageURI(uri: Uri?) { super.setImageURI(uri); post { fitImage() } }
    private fun fitImage() {
        val d = drawable ?: return
        if (width <= 0 || height <= 0 || d.intrinsicWidth <= 0 || d.intrinsicHeight <= 0) return
        val scale = minOf(width.toFloat() / d.intrinsicWidth, height.toFloat() / d.intrinsicHeight)
        val dx = (width - d.intrinsicWidth * scale) / 2f
        val dy = (height - d.intrinsicHeight * scale) / 2f
        matrixValues.reset()
        matrixValues.setScale(scale, scale)
        matrixValues.postTranslate(dx, dy)
        scaleFactor = 1f
        imageMatrix = matrixValues
    }
    override fun onTouchEvent(event: MotionEvent): Boolean {
        gestureDetector.onTouchEvent(event)
        scaleDetector.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> { lastX = event.x; lastY = event.y; downX = event.x; downY = event.y }
            MotionEvent.ACTION_UP -> {
                val dx = event.x - downX
                val dy = event.y - downY
                if (!scaleDetector.isInProgress && scaleFactor <= 1.05f && kotlin.math.abs(dx) > 90f && kotlin.math.abs(dx) > kotlin.math.abs(dy) * 1.25f) {
                    onSwipe?.invoke(if (dx < 0f) 1 else -1)
                }
            }
            MotionEvent.ACTION_MOVE -> if (!scaleDetector.isInProgress && scaleFactor > 1f) {
                matrixValues.postTranslate(event.x - lastX, event.y - lastY)
                imageMatrix = matrixValues
                lastX = event.x; lastY = event.y
            }
        }
        return true
    }
}

@Composable
private fun VideoThumbnail(media: LocalMedia, modifier: Modifier = Modifier) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var bitmap by remember(media.uri) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(media.uri) {
        bitmap = withContext(Dispatchers.IO) {
            try {
                if (Build.VERSION.SDK_INT >= 29) context.contentResolver.loadThumbnail(media.uri, Size(640, 360), null)
                else {
                    val retriever = MediaMetadataRetriever()
                    try {
                        retriever.setDataSource(context, media.uri)
                        retriever.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    } finally { retriever.release() }
                }
            } catch (_: Exception) { null }
        }
    }
    if (bitmap != null) {
        AndroidView(factory = { ImageView(it).apply { scaleType = ImageView.ScaleType.CENTER_CROP } }, update = { view ->
            if (view.tag != media.uri) { view.tag = media.uri; view.setImageBitmap(bitmap) }
        }, modifier = modifier)
    } else {
        Box(modifier.background(AccentGradient), contentAlignment = Alignment.Center) {
            Icon(Icons.Default.Movie, null, tint = Color.White, modifier = Modifier.size(34.dp))
        }
    }
}

@Composable
private fun MediaGridCard(media: LocalMedia, favorite: Boolean, onClick: () -> Unit, selected: Boolean = false, selectionMode: Boolean = false, onFavorite: () -> Unit) {
    Column(Modifier.fillMaxWidth().background(if (selected) Brush.linearGradient(listOf(Color(0xFF34436D), Color(0xFF214D62))) else themeCardBrush(), RoundedCornerShape(16.dp)).clickable(onClick = onClick).padding(10.dp).animateContentSize(tween(220)), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(1.35f).background(AccentGradient, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
            if (media.video) VideoThumbnail(media, Modifier.fillMaxSize())
            else Icon(Icons.Default.MusicNote, null, tint = Color.White, modifier = Modifier.size(38.dp))
            if (selectionMode) Checkbox(checked = selected, onCheckedChange = { onClick() }, modifier = Modifier.align(Alignment.TopEnd))
            if (media.video && media.width > 0 && media.height > 0) Text("${media.width}×${media.height}", color = Color.White, style = MaterialTheme.typography.labelSmall, modifier = Modifier.align(Alignment.BottomEnd).background(Color(0x99000000), RoundedCornerShape(5.dp)).padding(horizontal = 5.dp, vertical = 2.dp))
        }
        Text(media.name, maxLines = 2, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodySmall, minLines = 2)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(media.size, color = secondaryTextColor(), style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
            if (!selectionMode) IconButton(onClick = onFavorite, modifier = Modifier.size(30.dp)) { Icon(if (favorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder, "Favorite", tint = if (favorite) Purple else secondaryTextColor(), modifier = Modifier.size(18.dp)) }
        }
    }
}

@Composable
private fun MediaCard(media: LocalMedia, favorite: Boolean, onClick: () -> Unit, selected: Boolean = false, selectionMode: Boolean = false, onFavorite: () -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .background(if (selected) Brush.linearGradient(listOf(Color(0xFF34436D), Color(0xFF214D62))) else themeCardBrush(), RoundedCornerShape(18.dp))
            .clickable(onClick = onClick).padding(12.dp).animateContentSize(tween(220)),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(50.dp).background(AccentGradient, RoundedCornerShape(15.dp)), contentAlignment = Alignment.Center) {
            if (media.video) VideoThumbnail(media, Modifier.fillMaxSize()) else Icon(Icons.Default.MusicNote, null, tint = Color.White)
        }
        if (selectionMode) Checkbox(checked = selected, onCheckedChange = { onClick() })
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(media.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
            Text(media.folder + " • " + media.size, color = secondaryTextColor(), style = MaterialTheme.typography.bodySmall, maxLines = 1)
        }
        if (!selectionMode) IconButton(onClick = onFavorite) {
            Icon(if (favorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder, "Favorite", tint = if (favorite) Purple else secondaryTextColor())
        }
        Icon(Icons.Default.PlayCircle, null, tint = Cyan, modifier = Modifier.size(28.dp))
    }
}

@Composable
private fun EmptyPanel(title: String, message: String, action: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(top = 24.dp).background(AccentGradient, RoundedCornerShape(24.dp)).padding(22.dp).animateContentSize(tween(260)),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(Icons.Default.FolderOpen, null, tint = Cyan, modifier = Modifier.size(44.dp))
        Spacer(Modifier.height(12.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Text(message, color = secondaryTextColor())
        Spacer(Modifier.height(16.dp))
        Button(onClick = action, colors = ButtonDefaults.buttonColors(containerColor = Blue)) { Text("Continue") }
    }
}

@Composable
private fun PlaylistScreen(allMedia: List<LocalMedia>, onPlay: (LocalMedia, List<LocalMedia>) -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember { context.getSharedPreferences("ak90_playlists", android.content.Context.MODE_PRIVATE) }
    var names by remember { mutableStateOf(prefs.all.keys.filter { it.startsWith("playlist:") }.map { it.removePrefix("playlist:") }.sorted()) }
    var selected by remember { mutableStateOf<String?>(null) }
    var createDialog by remember { mutableStateOf(false) }
    var addDialog by remember { mutableStateOf(false) }
    var renameDialog by remember { mutableStateOf(false) }
    var deleteDialog by remember { mutableStateOf(false) }
    var menuFor by remember { mutableStateOf<String?>(null) }
    var newName by remember { mutableStateOf("") }
    var renameText by remember { mutableStateOf("") }
    var playlistRevision by remember { mutableIntStateOf(0) }

    fun refreshNames() {
        names = prefs.all.keys.filter { it.startsWith("playlist:") }.map { it.removePrefix("playlist:") }.sorted()
        playlistRevision++
    }
    fun itemsFor(name: String): List<LocalMedia> {
        playlistRevision
        val ids = prefs.getStringSet("playlist:$name", emptySet())?.toSet().orEmpty()
        return allMedia.filter { it.uri.toString() in ids }
    }
    fun renamePlaylist(old: String, new: String) {
        val clean = new.trim()
        if (clean.isNotEmpty() && (clean == old || clean !in names)) {
            val tracks = prefs.getStringSet("playlist:$old", emptySet())?.toSet().orEmpty()
            prefs.edit().putStringSet("playlist:$clean", tracks).remove("playlist:$old").apply()
            if (selected == old) selected = clean
            refreshNames()
        }
    }
    fun deletePlaylist(name: String) {
        prefs.edit().remove("playlist:$name").apply()
        if (selected == name) selected = null
        refreshNames()
    }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(if (selected == null) "Your playlists" else selected!!, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("Saved on this device • Works offline", color = secondaryTextColor(), style = MaterialTheme.typography.labelSmall)
            }
            if (selected != null) {
                Box {
                    IconButton(onClick = { menuFor = selected }) { Icon(Icons.Default.MoreVert, "Playlist options", tint = Cyan) }
                    DropdownMenu(expanded = menuFor == selected, onDismissRequest = { menuFor = null }) {
                        DropdownMenuItem(text = { Text("Rename") }, leadingIcon = { Icon(Icons.Default.Edit, null) }, onClick = {
                            renameText = selected.orEmpty(); renameDialog = true; menuFor = null
                        })
                        DropdownMenuItem(text = { Text("Delete") }, leadingIcon = { Icon(Icons.Default.Delete, null) }, onClick = {
                            deleteDialog = true; menuFor = null
                        })
                    }
                }
                TextButton(onClick = { selected = null }) { Text("Back") }
            } else {
                Button(onClick = { createDialog = true }, colors = ButtonDefaults.buttonColors(containerColor = Blue)) {
                    Icon(Icons.Default.Add, null); Spacer(Modifier.width(5.dp)); Text("New")
                }
            }
            if (selected != null) {
                Button(onClick = { addDialog = true }, colors = ButtonDefaults.buttonColors(containerColor = Blue)) {
                    Icon(Icons.Default.LibraryAdd, null); Spacer(Modifier.width(5.dp)); Text("Add tracks")
                }
            }
        }
        if (selected == null) {
            if (names.isEmpty()) {
                EmptyPanel("No playlists yet", "Create a playlist and keep your favourite tracks together.") { createDialog = true }
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    items(names, key = { it }) { name ->
                        val count = itemsFor(name).size
                        Row(Modifier.fillMaxWidth().background(AccentGradient, RoundedCornerShape(18.dp)).padding(14.dp).animateContentSize(tween(240)),
                            verticalAlignment = Alignment.CenterVertically) {
                            Row(Modifier.weight(1f).clickable { selected = name }, verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(46.dp).background(AccentGradient, RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
                                    Icon(Icons.Default.QueueMusic, null, tint = Color.White)
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(name, fontWeight = FontWeight.Bold)
                                    Text("$count available tracks", color = secondaryTextColor(), style = MaterialTheme.typography.bodySmall)
                                }
                                Icon(Icons.Default.ChevronRight, null, tint = Cyan)
                            }
                            Box {
                                IconButton(onClick = { menuFor = name }) { Icon(Icons.Default.MoreVert, "Playlist options", tint = secondaryTextColor()) }
                                DropdownMenu(expanded = menuFor == name, onDismissRequest = { menuFor = null }) {
                                    DropdownMenuItem(text = { Text("Rename") }, leadingIcon = { Icon(Icons.Default.Edit, null) }, onClick = {
                                        selected = name; renameText = name; renameDialog = true; menuFor = null
                                    })
                                    DropdownMenuItem(text = { Text("Delete") }, leadingIcon = { Icon(Icons.Default.Delete, null) }, onClick = {
                                        selected = name; deleteDialog = true; menuFor = null
                                    })
                                }
                            }
                        }
                    }
                }
            }
        } else {
            val tracks = itemsFor(selected!!)
            if (tracks.isEmpty()) {
                EmptyPanel("This playlist is empty", "Add music or videos from your local library.") { addDialog = true }
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(tracks, key = { it.uri.toString() }) { media ->
                        Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface, RoundedCornerShape(16.dp)).padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Icon(if (media.video) Icons.Default.Movie else Icons.Default.MusicNote, null, tint = Cyan)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f).clickable { onPlay(media, tracks) }) {
                                Text(media.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                                Text(media.folder, color = secondaryTextColor(), style = MaterialTheme.typography.labelSmall)
                            }
                            IconButton(onClick = { onPlay(media, tracks) }) { Icon(Icons.Default.PlayArrow, "Play", tint = Cyan) }
                            IconButton(onClick = {
                                val updated = prefs.getStringSet("playlist:$selected", emptySet())?.toMutableSet() ?: mutableSetOf()
                                updated.remove(media.uri.toString())
                                prefs.edit().putStringSet("playlist:$selected", updated).apply()
                                playlistRevision++
                            }) { Icon(Icons.Default.RemoveCircleOutline, "Remove", tint = secondaryTextColor()) }
                        }
                    }
                }
            }
        }
    }
    if (createDialog) {
        AlertDialog(onDismissRequest = { createDialog = false }, title = { Text("Create playlist") },
            text = { OutlinedTextField(value = newName, onValueChange = { newName = it.take(40) }, singleLine = true, label = { Text("Playlist name") }) },
            confirmButton = { TextButton(onClick = {
                val clean = newName.trim()
                if (clean.isNotEmpty() && clean !in names) {
                    prefs.edit().putStringSet("playlist:$clean", emptySet()).apply()
                    refreshNames(); selected = clean
                }
                newName = ""; createDialog = false
            }) { Text("Create") } },
            dismissButton = { TextButton(onClick = { createDialog = false }) { Text("Cancel") } })
    }
    if (renameDialog) {
        AlertDialog(onDismissRequest = { renameDialog = false }, title = { Text("Rename playlist") },
            text = { OutlinedTextField(value = renameText, onValueChange = { renameText = it.take(40) }, singleLine = true, label = { Text("New name") }) },
            confirmButton = { TextButton(onClick = {
                val old = selected
                if (old != null) renamePlaylist(old, renameText)
                renameDialog = false
            }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { renameDialog = false }) { Text("Cancel") } })
    }
    if (deleteDialog) {
        AlertDialog(onDismissRequest = { deleteDialog = false }, title = { Text("Delete playlist?") },
            text = { Text("This removes the playlist and its saved list. Your media files will not be deleted.") },
            confirmButton = { TextButton(onClick = {
                selected?.let { deletePlaylist(it) }
                deleteDialog = false
            }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { deleteDialog = false }) { Text("Cancel") } })
    }
    if (addDialog && selected != null) {
        AlertDialog(onDismissRequest = { addDialog = false }, title = { Text("Add tracks to $selected") },
            text = {
                if (allMedia.isEmpty()) Text("No media is available. Scan your library first.")
                else LazyColumn(Modifier.heightIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(allMedia, key = { it.uri.toString() }) { media ->
                        val current = prefs.getStringSet("playlist:$selected", emptySet())?.toSet().orEmpty()
                        val included = media.uri.toString() in current
                        Row(Modifier.fillMaxWidth().clickable {
                            val updated = current.toMutableSet()
                            if (included) updated.remove(media.uri.toString()) else updated.add(media.uri.toString())
                            prefs.edit().putStringSet("playlist:$selected", updated).apply()
                            playlistRevision++
                        }.padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = included, onCheckedChange = { checked ->
                                val updated = current.toMutableSet()
                                if (checked) updated.add(media.uri.toString()) else updated.remove(media.uri.toString())
                                prefs.edit().putStringSet("playlist:$selected", updated).apply()
                                playlistRevision++
                            })
                            Spacer(Modifier.width(6.dp))
                            Text(media.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { addDialog = false }) { Text("Done") } })
    }
}


@Composable
private fun SettingsScreen(videoCount: Int, audioCount: Int, compactUi: Boolean, themeMode: String, onCompactUiChange: (Boolean) -> Unit, onThemeChange: (String) -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val audioPrefs = remember { context.getSharedPreferences("ak90_audio", android.content.Context.MODE_PRIVATE) }
    val libraryPrefs = remember { context.getSharedPreferences("ak90_library", android.content.Context.MODE_PRIVATE) }
    val playbackPrefs = remember { context.getSharedPreferences("ak90_playback", android.content.Context.MODE_PRIVATE) }
    val playlistPrefs = remember { context.getSharedPreferences("ak90_playlists", android.content.Context.MODE_PRIVATE) }
    val videoPrefs = remember { context.getSharedPreferences("ak90_video", android.content.Context.MODE_PRIVATE) }
    var resumePlayback by remember { mutableStateOf(playbackPrefs.getBoolean("resume_playback", true)) }
    var backupMessage by remember { mutableStateOf("Export your preferences and playlists to a JSON backup file.") }
    val exportBackup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) try {
            val root = org.json.JSONObject()
            listOf("library" to libraryPrefs, "audio" to audioPrefs, "playback" to playbackPrefs, "playlists" to playlistPrefs, "video" to videoPrefs).forEach { (name, pref) ->
                val obj = org.json.JSONObject()
                pref.all.forEach { (key, value) ->
                    when (value) {
                        is Set<*> -> obj.put(key, org.json.JSONArray(value.map { it.toString() }))
                        is String, is Boolean, is Int, is Long, is Float -> obj.put(key, value)
                    }
                }
                root.put(name, obj)
            }
            context.contentResolver.openOutputStream(uri)?.use { it.write(root.toString(2).toByteArray(Charsets.UTF_8)) }
            backupMessage = "Backup exported successfully."
        } catch (e: Exception) { backupMessage = "Export failed: " + (e.message ?: "unknown error") }
    }
    val importBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) try {
            val raw = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: error("Unable to read backup")
            val root = org.json.JSONObject(raw)
            listOf("library" to libraryPrefs, "audio" to audioPrefs, "playback" to playbackPrefs, "playlists" to playlistPrefs, "video" to videoPrefs).forEach { (name, pref) ->
                val obj = root.optJSONObject(name) ?: return@forEach
                val editor = pref.edit().clear()
                obj.keys().forEach { key ->
                    val value = obj.get(key)
                    when (value) {
                        is org.json.JSONArray -> editor.putStringSet(key, (0 until value.length()).map { value.getString(it) }.toSet())
                        is Boolean -> editor.putBoolean(key, value)
                        is Int -> editor.putInt(key, value)
                        is Long -> editor.putLong(key, value)
                        is Double -> editor.putFloat(key, value.toFloat())
                        else -> if (value != org.json.JSONObject.NULL) editor.putString(key, value.toString())
                    }
                }
                editor.apply()
            }
            backupMessage = "Backup restored. Reopen the app to apply all restored preferences."
        } catch (e: Exception) { backupMessage = "Restore failed: " + (e.message ?: "invalid backup") }
    }
    var eqExpanded by remember { mutableStateOf(false) }
    var bands by remember { mutableStateOf((0..4).map { audioPrefs.getFloat("band_" + it, 0f) }) }
    var bass by remember { mutableFloatStateOf(audioPrefs.getFloat("bass", 0f)) }
    var widen by remember { mutableFloatStateOf(audioPrefs.getFloat("virtualizer", 0f)) }
    fun applyEq() {
        audioPrefs.edit().apply { bands.forEachIndexed { index, value -> putFloat("band_" + index, value) }; putFloat("bass", bass); putFloat("virtualizer", widen) }.apply()
        val intent = Intent("com.ak90.player.AUDIO_EFFECTS").setPackage(context.packageName)
            .putExtra("bands", ShortArray(bands.size) { (bands[it] * 100f).toInt().toShort() })
            .putExtra("bass", (bass * 10f).toInt()).putExtra("virtualizer", (widen * 10f).toInt())
        context.sendBroadcast(intent)
    }
    Column(Modifier.fillMaxSize().verticalScroll(androidx.compose.foundation.rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth().background(themeCardBrush(), RoundedCornerShape(18.dp)).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text((videoCount + audioCount).toString(), color = Cyan, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text("VIDEOS & AUDIO FILES", color = secondaryTextColor(), style = MaterialTheme.typography.labelSmall)
            }
            Icon(Icons.Default.Storage, null, tint = Cyan, modifier = Modifier.size(30.dp))
        }
        Text("DISPLAY & LAYOUT", color = Cyan, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
        SettingsSwitchRow("Compact layout", "Use tighter spacing and smaller cards to fit more content.", compactUi, onCompactUiChange)
        SettingsInfoRow(Icons.Default.ViewQuilt, "Independent library layouts", "Video and Music each remember their own Grid/List view and sorting. Change them directly on the relevant library tab.")
        var themeExpanded by remember { mutableStateOf(false) }
        Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface, RoundedCornerShape(15.dp)).clickable { themeExpanded = true }.padding(13.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Palette, null, tint = Cyan); Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) { Text("Appearance", fontWeight = FontWeight.SemiBold); Text(themeMode, color = secondaryTextColor(), style = MaterialTheme.typography.bodySmall) }
            Icon(Icons.Default.ExpandMore, null, tint = secondaryTextColor())
            DropdownMenu(expanded = themeExpanded, onDismissRequest = { themeExpanded = false }) {
                listOf("White", "Dark", "Gradient", "Gold + White", "Green + White").forEach { mode -> DropdownMenuItem(text = { Text(mode) }, onClick = { onThemeChange(mode); themeExpanded = false }) }
            }
        }
        Text("PLAYBACK & LIBRARY", color = Cyan, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
        SettingsInfoRow(Icons.Default.OfflinePin, "Offline library", "Your local files stay on this device.")
        SettingsInfoRow(Icons.Default.History, "Playback history", "Recently played videos and songs.")
        SettingsInfoRow(Icons.Default.Subtitles, "Subtitle preferences", "Subtitle size and colour are saved.")
        SettingsSwitchRow("Resume playback", "Continue videos and songs from the last saved position.", resumePlayback) { resumePlayback = it; playbackPrefs.edit().putBoolean("resume_playback", it).apply() }
        SettingsInfoRow(Icons.Default.Headphones, "Background playback", "Audio playback continues through the media service when you leave the player.")
        SettingsInfoRow(Icons.Default.Timer, "Sleep timer", "Use the Sleep control in the player toolbar to stop playback automatically.")
        Text("BACKUP & RESTORE", color = Cyan, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
        Column(Modifier.fillMaxWidth().background(themeCardBrush(), RoundedCornerShape(15.dp)).padding(13.dp).animateContentSize(tween(220)), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Library backup", fontWeight = FontWeight.SemiBold)
            Text(backupMessage, color = secondaryTextColor(), style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { exportBackup.launch("Ak90-Player-Backup.json") }, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = Blue)) { Icon(Icons.Default.Backup, null); Spacer(Modifier.width(4.dp)); Text("Export") }
                OutlinedButton(onClick = { importBackup.launch(arrayOf("application/json", "text/*")) }, modifier = Modifier.weight(1f)) { Icon(Icons.Default.Restore, null); Spacer(Modifier.width(4.dp)); Text("Restore") }
            }
        }
        Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface, RoundedCornerShape(15.dp)).clickable { eqExpanded = !eqExpanded }.padding(13.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Equalizer, null, tint = Cyan)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) { Text("Equalizer & sound", fontWeight = FontWeight.SemiBold); Text("Adjust 5 bands, Bass Boost and Stereo Widening here.", color = secondaryTextColor(), style = MaterialTheme.typography.bodySmall) }
            Icon(if (eqExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null, tint = Cyan)
        }
        if (eqExpanded) {
            Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface, RoundedCornerShape(15.dp)).padding(13.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("60 Hz", "230 Hz", "910 Hz", "3.6 kHz", "14 kHz").forEachIndexed { index, label ->
                    Text(label + "  " + bands[index].toInt() + " dB", color = secondaryTextColor(), style = MaterialTheme.typography.labelSmall)
                    Slider(value = bands[index], onValueChange = { value -> bands = bands.toMutableList().also { it[index] = value }; applyEq() }, valueRange = -12f..12f)
                }
                Text("Bass Boost  " + bass.toInt() + "%", color = secondaryTextColor(), style = MaterialTheme.typography.labelSmall)
                Slider(value = bass, onValueChange = { bass = it; applyEq() }, valueRange = 0f..100f)
                Text("Stereo Widening  " + widen.toInt() + "%", color = secondaryTextColor(), style = MaterialTheme.typography.labelSmall)
                Slider(value = widen, onValueChange = { widen = it; applyEq() }, valueRange = 0f..100f)
                TextButton(onClick = { bands = List(5) { 0f }; bass = 0f; widen = 0f; applyEq() }) { Text("Reset sound settings") }
            }
        }
        SettingsInfoRow(Icons.Default.OfflinePin, "Offline library", "Your media files stay on this device.")
        SettingsInfoRow(Icons.Default.History, "Playback history", "Recently played videos and songs.")
        SettingsInfoRow(Icons.Default.Subtitles, "Subtitle preferences", "Subtitle size and colour can be changed in the player.")
        Spacer(Modifier.height(4.dp))
        Text("Ak90 Player • Version 3.0.0", color = secondaryTextColor(), style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun SettingsSwitchRow(title: String, description: String, checked: Boolean, onChecked: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().background(themeCardBrush(), RoundedCornerShape(15.dp)).padding(horizontal = 13.dp, vertical = 10.dp).animateContentSize(tween(220)), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(description, color = secondaryTextColor(), style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Switch(checked = checked, onCheckedChange = onChecked)
    }
}

@Composable
private fun SettingsInfoRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, description: String) {
    Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface, RoundedCornerShape(15.dp)).padding(13.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = Cyan)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(description, color = secondaryTextColor(), style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}
