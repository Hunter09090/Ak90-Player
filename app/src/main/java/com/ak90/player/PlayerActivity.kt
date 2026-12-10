package com.ak90.player

import android.app.PictureInPictureParams
import android.content.ContentValues
import android.graphics.Bitmap
import android.os.Environment
import android.provider.MediaStore
import android.view.SurfaceView
import android.view.TextureView
import java.io.File
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.ExportException
import android.util.Rational
import android.os.Build
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.content.pm.ActivityInfo
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem as ExoItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.MediaItem.SubtitleConfiguration
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.media3.ui.PlayerView
import androidx.media3.ui.CaptionStyleCompat
import com.google.common.util.concurrent.ListenableFuture
import kotlin.math.roundToInt

private val PlayerBg = Color(0xFF080B16)
private val PlayerPurple = Color(0xFF9B7BFF)
private val PlayerBlue = Color(0xFF438BFF)
private val PlayerCyan = Color(0xFF36D7E8)
private val PlayerGradient = Brush.linearGradient(listOf(PlayerPurple, PlayerBlue, PlayerCyan))

class PlayerActivity : ComponentActivity() {
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var currentIsVideo: Boolean = true
    private var rotationPreference: String = "Auto"
    private var mediaController by mutableStateOf<MediaController?>(null)
    private val timerHandler = Handler(Looper.getMainLooper())
    private var sleepTask: Runnable? = null
    private var pipMode by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.rgb(8, 11, 22)
        window.navigationBarColor = android.graphics.Color.rgb(8, 11, 22)
        val uri = Uri.parse(intent.getStringExtra("uri") ?: run { finish(); return })
        val title = intent.getStringExtra("title") ?: "Now Playing"
        val video = intent.getBooleanExtra("video", true)
        currentIsVideo = video
        rotationPreference = getSharedPreferences("ak90_video", MODE_PRIVATE).getString("rotation_mode", "Auto") ?: "Auto"
        requestedOrientation = when (rotationPreference) { "Portrait" -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT; "Landscape" -> ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE; else -> ActivityInfo.SCREEN_ORIENTATION_SENSOR }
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
                        ExoItem.Builder().setUri(Uri.parse(value)).setMediaId(trackTitle)
                            .setMediaMetadata(MediaMetadata.Builder().setTitle(trackTitle).build()).build()
                    }
                    val selectedIndex = uris.indexOf(uri.toString()).coerceAtLeast(0)
                    val prefs = getSharedPreferences("ak90_playback", MODE_PRIVATE)
                    val savedPosition = if (prefs.getBoolean("resume_playback", true)) prefs.getLong("position:${uri}", 0L) else 0L
                    // Set the initial item and resume point before prepare to avoid a race
                    // between prepare(), seekTo(), and the service's first rendered frame.
                    controller.setMediaItems(items, selectedIndex, savedPosition)
                    controller.prepare()
                    controller.playWhenReady = true
                } catch (error: Exception) {
                    android.util.Log.e("Ak90Player", "Could not start playback", error)
                    runOnUiThread {
                        android.widget.Toast.makeText(this, "Playback could not start: ${error.message ?: "check media access"}", android.widget.Toast.LENGTH_LONG).show()
                        finish()
                    }
                }
            }, ContextCompat.getMainExecutor(this))
        }
        setContent {
            val controller = mediaController
            val inPip = pipMode
            val configuration = LocalConfiguration.current
            val landscape = configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
            var fullScreen by remember { mutableStateOf(false) }
            var chromeVisible by remember { mutableStateOf(true) }
            var speed by remember { mutableFloatStateOf(1f) }
            var speedMenu by remember { mutableStateOf(false) }
            var repeatMode by remember { mutableIntStateOf(Player.REPEAT_MODE_OFF) }
            var shuffle by remember { mutableStateOf(false) }
            var subtitleMessage by remember { mutableStateOf("Subtitles") }
            var duration by remember { mutableLongStateOf(0L) }
            var position by remember { mutableLongStateOf(0L) }
            var dragging by remember { mutableStateOf(false) }
            var sleepMinutes by remember { mutableIntStateOf(0) }
            var gestureMessage by remember { mutableStateOf("") }
            var gestureTick by remember { mutableIntStateOf(0) }
            var equalizerOpen by remember { mutableStateOf(false) }
            val videoPrefs = remember { getSharedPreferences("ak90_video", MODE_PRIVATE) }
            var zoomMode by remember { mutableIntStateOf(videoPrefs.getInt("zoom_mode", androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT)) }
            var subtitleSize by remember { mutableFloatStateOf(videoPrefs.getFloat("subtitle_size", 0.055f)) }
            var subtitleColor by remember { mutableIntStateOf(videoPrefs.getInt("subtitle_color", android.graphics.Color.WHITE)) }
            var videoSettingsOpen by remember { mutableStateOf(false) }
            var trimOpen by remember { mutableStateOf(false) }
            var trimStartMs by remember { mutableLongStateOf(0L) }
            var trimEndMs by remember { mutableLongStateOf(0L) }
            var trimBusy by remember { mutableStateOf(false) }
            var filterOpen by remember { mutableStateOf(false) }
            var filterMode by remember { mutableStateOf(videoPrefs.getString("filter_mode", "Original") ?: "Original") }
            var screenLocked by remember { mutableStateOf(false) }
            var playerMenuExpanded by remember { mutableStateOf(false) }
            var playAsAudio by remember { mutableStateOf(false) }
            var rotationMode by remember { mutableStateOf(rotationPreference) }
            var playerViewRef by remember { mutableStateOf<PlayerView?>(null) }
            val eqPrefs = remember { getSharedPreferences("ak90_audio", MODE_PRIVATE) }
            var eqBands by remember { mutableStateOf((0..4).map { eqPrefs.getFloat("band_$it", 0f) }) }
            var bassAmount by remember { mutableFloatStateOf(eqPrefs.getFloat("bass", 0f)) }
            var virtualizerAmount by remember { mutableFloatStateOf(eqPrefs.getFloat("virtualizer", 0f)) }
            val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val subtitlePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { subtitleUri ->
                if (subtitleUri != null && controller != null) {
                    try { contentResolver.takePersistableUriPermission(subtitleUri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) { }
                    val index = controller.currentMediaItemIndex.coerceAtLeast(0)
                    val currentUri = controller.currentMediaItem?.localConfiguration?.uri ?: uri
                    val currentTitle = controller.currentMediaItem?.mediaId ?: title
                    val mime = if (subtitleUri.lastPathSegment?.substringAfterLast('.', "")?.lowercase() == "srt") MimeTypes.APPLICATION_SUBRIP else MimeTypes.TEXT_VTT
                    val config = SubtitleConfiguration.Builder(subtitleUri).setMimeType(mime).setLanguage("und")
                        .setSelectionFlags(androidx.media3.common.C.SELECTION_FLAG_DEFAULT).build()
                    val replacement = ExoItem.Builder().setUri(currentUri).setMediaId(currentTitle).setSubtitleConfigurations(listOf(config)).build()
                    val oldPosition = controller.currentPosition
                    val wasPlaying = controller.isPlaying
                    controller.replaceMediaItem(index, replacement)
                    controller.seekTo(index, oldPosition)
                    controller.playWhenReady = wasPlaying
                    subtitleMessage = "Subtitle loaded"
                }
            }
            DisposableEffect(controller) {
                val listener = object : Player.Listener {
                    override fun onPlayerError(error: PlaybackException) {
                        android.util.Log.e("Ak90Player", "Media3 playback error", error)
                        android.widget.Toast.makeText(this@PlayerActivity, "Cannot play this file: ${error.errorCodeName}", android.widget.Toast.LENGTH_LONG).show()
                    }
                    override fun onEvents(player: Player, events: Player.Events) {
                        duration = player.duration.coerceAtLeast(0L)
                        if (!dragging) position = player.currentPosition.coerceAtLeast(0L)
                        repeatMode = player.repeatMode
                        shuffle = player.shuffleModeEnabled
                    }
                }
                controller?.addListener(listener)
                onDispose { controller?.removeListener(listener) }
            }
            LaunchedEffect(chromeVisible, video, controller) {
                if (video && chromeVisible && controller?.isPlaying == true) {
                    kotlinx.coroutines.delay(5_000)
                    chromeVisible = false
                }
            }
            LaunchedEffect(gestureTick) {
                if (gestureMessage.isNotEmpty()) {
                    kotlinx.coroutines.delay(1_200)
                    gestureMessage = ""
                }
            }
            LaunchedEffect(controller, video, filterMode) {
                if (controller != null && video) sendVideoFilter(filterMode)
            }
            LaunchedEffect(controller) {
                while (true) {
                    if (controller != null && !dragging) {
                        duration = controller.duration.coerceAtLeast(0L)
                        position = controller.currentPosition.coerceAtLeast(0L)
                    }
                    kotlinx.coroutines.delay(500)
                }
            }
            LaunchedEffect(fullScreen, landscape) {
                val hideBars = fullScreen || (video && landscape)
                WindowCompat.setDecorFitsSystemWindows(window, !hideBars)
                val bars = WindowInsetsControllerCompat(window, window.decorView)
                if (hideBars) {
                    bars.hide(WindowInsetsCompat.Type.systemBars())
                    bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                } else bars.show(WindowInsetsCompat.Type.systemBars())
            }
            MaterialTheme(colorScheme = darkColorScheme(primary = PlayerPurple, secondary = PlayerCyan, background = PlayerBg)) {
            if (trimOpen) {
                AlertDialog(
                    onDismissRequest = { if (!trimBusy) trimOpen = false },
                    title = { Text("Trim video") },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Select the section to export", color = PlayerCyan)
                            Text(formatTime(trimStartMs) + " — " + formatTime(trimEndMs), color = Color.White)
                            if (duration > 0L) RangeSlider(
                                value = trimStartMs.toFloat().coerceIn(0f, duration.toFloat())..trimEndMs.toFloat().coerceIn(1f, duration.toFloat()),
                                onValueChange = { range -> trimStartMs = range.start.toLong(); trimEndMs = range.endInclusive.toLong().coerceAtLeast(trimStartMs + 1000L) },
                                valueRange = 0f..duration.toFloat()
                            )
                            Text("Exported MP4 is saved in Ak90 Player app Movies folder.", color = Color.LightGray, style = MaterialTheme.typography.bodySmall)
                            if (trimBusy) LinearProgressIndicator(Modifier.fillMaxWidth(), color = PlayerCyan)
                        }
                    },
                    confirmButton = {
                        TextButton(enabled = !trimBusy && trimEndMs > trimStartMs, onClick = {
                            val source = controller?.currentMediaItem?.localConfiguration?.uri
                            if (source != null) { trimBusy = true; controller?.pause(); exportTrim(source, trimStartMs, trimEndMs) { _, message -> trimBusy = false; trimOpen = false; android.widget.Toast.makeText(this@PlayerActivity, message, android.widget.Toast.LENGTH_LONG).show() } }
                        }) { Text(if (trimBusy) "Exporting…" else "Export trim") }
                    },
                    dismissButton = { TextButton(enabled = !trimBusy, onClick = { trimOpen = false }) { Text("Cancel") } }
                )
            }
            if (filterOpen) {
                AlertDialog(
                    onDismissRequest = { filterOpen = false },
                    title = { Text("HDR & video filters") },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Live playback effects", color = PlayerCyan)
                            listOf("Original", "Grayscale", "Inverted").forEach { mode ->
                                FilterChip(selected = filterMode == mode, onClick = { filterMode = mode; videoPrefs.edit().putString("filter_mode", mode).apply(); sendVideoFilter(mode) }, label = { Text(mode) })
                            }
                            Text("Adjust brightness with the left-side vertical swipe gesture.", color = Color.LightGray, style = MaterialTheme.typography.bodySmall)
                        }
                    },
                    confirmButton = { TextButton(onClick = { filterOpen = false }) { Text("Done") } }
                )
            }
            if (videoSettingsOpen) {
                AlertDialog(onDismissRequest = { videoSettingsOpen = false },
                    title = { Text("Video & Subtitle Settings") },
                    text = {
                        Column(Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Video size", color = PlayerCyan, style = MaterialTheme.typography.labelLarge)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf("Fit" to androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT, "Fill" to androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FILL, "Zoom" to androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM).forEach { (label, mode) ->
                                    FilterChip(selected = zoomMode == mode, onClick = { zoomMode = mode; videoPrefs.edit().putInt("zoom_mode", mode).apply(); playerViewRef?.resizeMode = mode }, label = { Text(label) })
                                }
                            }
                            Text("Subtitle size", color = PlayerCyan, style = MaterialTheme.typography.labelLarge)
                            Slider(value = subtitleSize, onValueChange = { subtitleSize = it; videoPrefs.edit().putFloat("subtitle_size", it).apply(); playerViewRef?.subtitleView?.setFractionalTextSize(it) }, valueRange = 0.035f..0.09f)
                            Text("Subtitle color", color = PlayerCyan, style = MaterialTheme.typography.labelLarge)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(android.graphics.Color.WHITE, android.graphics.Color.YELLOW, android.graphics.Color.CYAN, android.graphics.Color.GREEN).forEach { color ->
                                    Surface(onClick = { subtitleColor = color; videoPrefs.edit().putInt("subtitle_color", color).apply(); playerViewRef?.subtitleView?.setStyle(CaptionStyleCompat(color, android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT, CaptionStyleCompat.EDGE_TYPE_OUTLINE, android.graphics.Color.BLACK, null)) }, shape = RoundedCornerShape(50), color = Color(color), modifier = Modifier.size(30.dp), border = if (subtitleColor == color) androidx.compose.foundation.BorderStroke(2.dp, PlayerPurple) else null) {}
                                }
                            }
                        }
                    },
                    confirmButton = { TextButton(onClick = { videoSettingsOpen = false }) { Text("Done") } })
            }
            if (equalizerOpen) {
                AlertDialog(onDismissRequest = { equalizerOpen = false },
                    title = { Text("Audio Equalizer") },
                    text = {
                        Column(Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                            Text("5-band sound tuning", color = PlayerCyan, style = MaterialTheme.typography.labelMedium)
                            Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                                listOf("Flat", "Bass", "Rock", "Pop", "Jazz", "Classical", "Vocal", "Treble").forEach { preset ->
                                    FilterChip(selected = false, onClick = {
                                        eqBands = when (preset) {
                                            "Bass" -> listOf(8f, 5f, 0f, 1f, 2f)
                                            "Rock" -> listOf(6f, 3f, -2f, 3f, 6f)
                                            "Pop" -> listOf(-1f, 3f, 5f, 2f, -1f)
                                            "Jazz" -> listOf(4f, 2f, -1f, 2f, 4f)
                                            "Classical" -> listOf(5f, 3f, 0f, 3f, 5f)
                                            "Vocal" -> listOf(-2f, 1f, 5f, 4f, 1f)
                                            "Treble" -> listOf(-2f, -1f, 1f, 5f, 8f)
                                            else -> listOf(0f, 0f, 0f, 0f, 0f)
                                        }
                                        bassAmount = if (preset == "Bass") 45f else 0f
                                        sendAudioEffects(eqBands, bassAmount, virtualizerAmount)
                                    }, label = { Text(preset) })
                                }
                            }
                            listOf("60 Hz", "230 Hz", "910 Hz", "3.6 kHz", "14 kHz").forEachIndexed { index, label ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(label, modifier = Modifier.width(58.dp), style = MaterialTheme.typography.labelSmall)
                                    Slider(value = eqBands[index], onValueChange = { value ->
                                        eqBands = eqBands.toMutableList().also { it[index] = value }
                                        sendAudioEffects(eqBands, bassAmount, virtualizerAmount)
                                    }, valueRange = -12f..12f, modifier = Modifier.weight(1f))
                                    Text(eqBands[index].toInt().toString(), modifier = Modifier.width(28.dp))
                                }
                            }
                            Text("Bass Boost", color = PlayerCyan, style = MaterialTheme.typography.labelMedium)
                            Slider(value = bassAmount, onValueChange = { bassAmount = it; sendAudioEffects(eqBands, bassAmount, virtualizerAmount) }, valueRange = 0f..100f)
                            Text("3D / Stereo widening", color = PlayerCyan, style = MaterialTheme.typography.labelMedium)
                            Slider(value = virtualizerAmount, onValueChange = { virtualizerAmount = it; sendAudioEffects(eqBands, bassAmount, virtualizerAmount) }, valueRange = 0f..100f)
                            Text(virtualizerAmount.toInt().toString() + "%", color = Color.White, style = MaterialTheme.typography.labelSmall)
                        }
                    },
                    confirmButton = { TextButton(onClick = { equalizerOpen = false }) { Text("Done") } })
            }
                val compactVideo = video && landscape
                val compactLayout = configuration.screenWidthDp < 380 || configuration.screenHeightDp < 700
                Column(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(PlayerBg, Color(0xFF17264A), Color(0xFF101B35)))).animateContentSize(tween(260))) {
                    if (!compactVideo && chromeVisible && !inPip) {
                        Row(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(Color(0xCC24214A), Color(0xCC142D50))), RoundedCornerShape(16.dp)).padding(horizontal = if (compactLayout) 2.dp else 8.dp, vertical = 4.dp).animateContentSize(tween(220)), verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { finish() }) { Icon(Icons.Default.ArrowBack, "Back") }
                            Column(Modifier.weight(1f)) {
                                Text(if (video) "VIDEO PLAYER" else "NOW PLAYING", color = PlayerCyan, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                                Text(title, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                            }
                            IconButton(onClick = { captureVideoFrame(playerViewRef) }, enabled = video) { Icon(Icons.Default.PhotoCamera, "Capture frame", tint = PlayerCyan) }
                            IconButton(onClick = { equalizerOpen = true }) { Icon(Icons.Default.Equalizer, "Equalizer", tint = PlayerCyan) }
                            Box {
                                IconButton(onClick = { playerMenuExpanded = true }) { Icon(Icons.Default.MoreVert, "More player controls", tint = PlayerCyan) }
                                DropdownMenu(expanded = playerMenuExpanded, onDismissRequest = { playerMenuExpanded = false }) {
                                    if (video) DropdownMenuItem(text = { Text(if (screenLocked) "Unlock screen" else "Lock screen") }, leadingIcon = { Icon(if (screenLocked) Icons.Default.LockOpen else Icons.Default.Lock, null) }, onClick = { screenLocked = !screenLocked; chromeVisible = true; playerMenuExpanded = false })
                                    if (video) DropdownMenuItem(text = { Text("Video & subtitle settings") }, leadingIcon = { Icon(Icons.Default.Tune, null) }, onClick = { videoSettingsOpen = true; playerMenuExpanded = false })
                                    if (video) DropdownMenuItem(text = { Text("Trim video") }, leadingIcon = { Icon(Icons.Default.ContentCut, null) }, onClick = { trimStartMs = 0L; trimEndMs = duration.coerceAtLeast(1000L); trimOpen = true; playerMenuExpanded = false })
                                    if (video) DropdownMenuItem(text = { Text("HDR & video filters") }, leadingIcon = { Icon(Icons.Default.FilterVintage, null) }, onClick = { filterOpen = true; playerMenuExpanded = false })
                                    if (video) DropdownMenuItem(text = { Text("Capture video frame") }, leadingIcon = { Icon(Icons.Default.PhotoCamera, null) }, onClick = { playerMenuExpanded = false; captureVideoFrame(playerViewRef) })
                                    if (video && Build.VERSION.SDK_INT >= 26) DropdownMenuItem(text = { Text("Floating window (PiP)") }, leadingIcon = { Icon(Icons.Default.PictureInPictureAlt, null) }, onClick = { enterPipMode(); playerMenuExpanded = false })
                                    if (video) DropdownMenuItem(text = { Text(if (playAsAudio) "Play as Video" else "Play as Audio") }, leadingIcon = { Icon(Icons.Default.Headphones, null) }, onClick = { playAsAudio = !playAsAudio; currentIsVideo = !playAsAudio; playerViewRef?.visibility = if (playAsAudio) View.GONE else View.VISIBLE; playerMenuExpanded = false })
                                    if (video) DropdownMenuItem(text = { Text("Rotate: $rotationMode") }, leadingIcon = { Icon(Icons.Default.ScreenRotation, null) }, onClick = { playerMenuExpanded = false; rotationMode = when (rotationMode) { "Auto" -> "Portrait"; "Portrait" -> "Landscape"; else -> "Auto" }; rotationPreference = rotationMode; getSharedPreferences("ak90_video", MODE_PRIVATE).edit().putString("rotation_mode", rotationMode).apply(); requestedOrientation = when (rotationMode) { "Portrait" -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT; "Landscape" -> ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE; else -> ActivityInfo.SCREEN_ORIENTATION_SENSOR } })
                                    if (video) DropdownMenuItem(text = { Text(if (fullScreen) "Exit full screen" else "Full screen") }, leadingIcon = { Icon(Icons.Default.Fullscreen, null) }, onClick = { fullScreen = !fullScreen; playerMenuExpanded = false })
                                    DropdownMenuItem(text = { Text(if (fullScreen) "Exit full screen" else "Full screen") }, leadingIcon = { Icon(Icons.Default.Fullscreen, null) }, onClick = { fullScreen = !fullScreen; playerMenuExpanded = false })
                                }
                            }
                        }
                    }
                    if (controller == null) {
                        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = PlayerCyan) }
                    } else if (video) {
                        Box(
                            Modifier.fillMaxWidth().weight(1f).pointerInput(controller, landscape) {
                                detectHorizontalDragGestures(onHorizontalDrag = { _, drag ->
                                    val target = (controller.currentPosition + (drag * 180).toLong())
                                        .coerceIn(0L, controller.duration.coerceAtLeast(0L))
                                    controller.seekTo(target)
                                })
                            }.pointerInput(controller) {
                                detectTapGestures(
                                    onTap = { chromeVisible = !chromeVisible },
                                    onDoubleTap = { offset ->
                                        val forward = offset.x >= size.width / 2f
                                        val delta = if (forward) 10_000L else -10_000L
                                        val target = (controller.currentPosition + delta)
                                            .coerceIn(0L, controller.duration.coerceAtLeast(0L))
                                        controller.seekTo(target)
                                        gestureMessage = if (forward) "+10 seconds" else "−10 seconds"
                                        gestureTick++
                                    }
                                )
                            }.pointerInput(controller) {
                                detectVerticalDragGestures { change, drag ->
                                    val fraction = (change.position.x / size.width).coerceIn(0f, 1f)
                                    if (fraction < 0.5f) {
                                        val attrs = window.attributes
                                        val currentBrightness = attrs.screenBrightness.takeIf { it >= 0f } ?: 0.5f
                                        val nextBrightness = (currentBrightness - drag / 1200f).coerceIn(0.05f, 1f)
                                        attrs.screenBrightness = nextBrightness
                                        window.attributes = attrs
                                        gestureMessage = "Brightness ${(nextBrightness * 100).roundToInt()}%"
                                    } else {
                                        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                                        val current = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                                        val nextVolume = (current - drag / 18f).roundToInt().coerceIn(0, max)
                                        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, nextVolume, 0)
                                        gestureMessage = "Volume ${(nextVolume * 100 / max.coerceAtLeast(1))}%"
                                    }
                                    gestureTick++
                                }
                            },
                            contentAlignment = Alignment.Center
                        ) {
                            AndroidView(factory = { ctx ->
                                (android.view.LayoutInflater.from(ctx).inflate(R.layout.ak90_player_view, null, false) as PlayerView).apply {
                                    player = controller
                                    resizeMode = zoomMode
                                    playerViewRef = this
                                    subtitleView?.setFractionalTextSize(subtitleSize)
                                    subtitleView?.setStyle(CaptionStyleCompat(subtitleColor, android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT, CaptionStyleCompat.EDGE_TYPE_OUTLINE, android.graphics.Color.BLACK, null))
                                    keepScreenOn = true
                                }
                            }, update = { view ->
                                view.player = controller
                                view.resizeMode = zoomMode
                                view.visibility = if (playAsAudio) View.GONE else View.VISIBLE
                                playerViewRef = view
                                view.subtitleView?.setFractionalTextSize(subtitleSize)
                                view.subtitleView?.setStyle(CaptionStyleCompat(subtitleColor, android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT, CaptionStyleCompat.EDGE_TYPE_OUTLINE, android.graphics.Color.BLACK, null))
                            }, modifier = Modifier.fillMaxSize())
                            if (video && landscape && !inPip) {
                                IconButton(
                                    onClick = {
                                        rotationMode = "Portrait"
                                        rotationPreference = "Portrait"
                                        getSharedPreferences("ak90_video", MODE_PRIVATE).edit().putString("rotation_mode", "Portrait").apply()
                                        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                                        chromeVisible = true
                                    },
                                    modifier = Modifier.align(Alignment.TopEnd).padding(10.dp).background(Color(0x990B1222), RoundedCornerShape(50))
                                ) {
                                    Icon(Icons.Default.StayCurrentPortrait, "Switch to portrait", tint = PlayerCyan)
                                }
                            }
                            if (gestureMessage.isNotEmpty() && !inPip) {
                                Box(
                                    Modifier.align(Alignment.Center)
                                        .background(Color(0xDD111827), RoundedCornerShape(18.dp))
                                        .padding(horizontal = 22.dp, vertical = 14.dp)
                                ) {
                                    Text(gestureMessage, color = Color.White, style = MaterialTheme.typography.titleMedium)
                                }
                            }
                            if (chromeVisible && !inPip) {
                                if (Build.VERSION.SDK_INT >= 26) IconButton(onClick = { enterPipMode() }, modifier = Modifier.align(Alignment.TopStart).padding(8.dp).background(Color(0x77000000), RoundedCornerShape(50))) { Icon(Icons.Default.PictureInPictureAlt, "Picture in picture", tint = Color.White) }
                                Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Brush.verticalGradient(listOf(Color(0xAA080B16), Color(0xF2080B16)))).padding(horizontal = 14.dp, vertical = 10.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(formatTime(position), color = Color.White, style = MaterialTheme.typography.labelSmall)
                                        Slider(value = if (duration > 0) position.toFloat().coerceIn(0f, duration.toFloat()) else 0f,
                                            onValueChange = { dragging = true; position = it.toLong() },
                                            onValueChangeFinished = { controller.seekTo(position); dragging = false },
                                            valueRange = 0f..duration.coerceAtLeast(1L).toFloat(), modifier = Modifier.weight(1f))
                                        Text(formatTime(duration), color = Color.White, style = MaterialTheme.typography.labelSmall)
                                    }
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(onClick = { controller.seekToPreviousMediaItem() }) { Icon(Icons.Default.SkipPrevious, "Previous", tint = Color.White) }
                                        IconButton(onClick = { controller.seekBack() }) { Icon(Icons.Default.Replay10, "Back 10 seconds", tint = PlayerCyan) }
                                        IconButton(onClick = { if (controller.isPlaying) controller.pause() else controller.play() }) {
                                            Icon(if (controller.isPlaying) Icons.Default.PauseCircle else Icons.Default.PlayCircle, "Play or pause", tint = Color.White, modifier = Modifier.size(42.dp))
                                        }
                                        IconButton(onClick = { controller.seekForward() }) { Icon(Icons.Default.Forward10, "Forward 10 seconds", tint = PlayerCyan) }
                                        IconButton(onClick = { controller.seekToNextMediaItem() }) { Icon(Icons.Default.SkipNext, "Next", tint = Color.White) }
                                    }
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        TextButton(onClick = { shuffle = !shuffle; controller.shuffleModeEnabled = shuffle }) { Text(if (shuffle) "Shuffle ON" else "Shuffle", color = if (shuffle) PlayerCyan else Color.White) }
                                        TextButton(onClick = { repeatMode = when (repeatMode) { Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL; Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE; else -> Player.REPEAT_MODE_OFF }; controller.repeatMode = repeatMode }) {
                                            Text(when (repeatMode) { Player.REPEAT_MODE_ALL -> "Repeat All"; Player.REPEAT_MODE_ONE -> "Repeat One"; else -> "Repeat Off" }, color = PlayerCyan)
                                        }
                                    }
                                }
                                IconButton(onClick = { fullScreen = !fullScreen; chromeVisible = !fullScreen },
                                    modifier = Modifier.align(Alignment.TopEnd).padding(8.dp).background(Color(0x77000000), RoundedCornerShape(50))) {
                                    Icon(if (fullScreen) Icons.Default.FullscreenExit else Icons.Default.Fullscreen, "Full screen", tint = Color.White)
                                }
                            }
                            if (screenLocked && !inPip) {
                                Box(Modifier.fillMaxSize().background(Color(0x99080B16)), contentAlignment = Alignment.Center) {
                                    FilledTonalButton(onClick = { screenLocked = false; chromeVisible = true }) {
                                        Icon(Icons.Default.LockOpen, null); Spacer(Modifier.width(8.dp)); Text("Unlock controls")
                                    }
                                }
                            } else if (!chromeVisible) {
                                TextButton(onClick = { chromeVisible = true }) { Text("Show controls", color = Color.White) }
                            }
                        }
                    } else {
                        Column(Modifier.fillMaxWidth().weight(1f).padding(horizontal = if (compactLayout) 12.dp else 22.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                            Box(Modifier.size(if (compactLayout) 104.dp else 150.dp).background(PlayerGradient, RoundedCornerShape(30.dp)), contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.MusicNote, null, tint = Color.White, modifier = Modifier.size(if (compactLayout) 56.dp else 78.dp))
                            }
                            Spacer(Modifier.height(if (compactLayout) 8.dp else 16.dp))
                            Text("AK90 PLAYER", color = PlayerCyan, style = MaterialTheme.typography.labelMedium)
                            Text(title, style = if (compactLayout) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                            Spacer(Modifier.height(if (compactLayout) 6.dp else 14.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(formatTime(position), color = Color.White)
                                Slider(value = if (duration > 0) position.toFloat().coerceIn(0f, duration.toFloat()) else 0f, onValueChange = { position = it.toLong() }, onValueChangeFinished = { controller.seekTo(position) }, valueRange = 0f..duration.coerceAtLeast(1L).toFloat(), modifier = Modifier.weight(1f))
                                Text(formatTime(duration), color = Color.White)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (compactLayout) 2.dp else 14.dp)) {
                                IconButton(onClick = { controller.shuffleModeEnabled = !controller.shuffleModeEnabled }) { Icon(Icons.Default.Shuffle, "Shuffle", tint = PlayerCyan) }
                                IconButton(onClick = { controller.seekToPreviousMediaItem() }) { Icon(Icons.Default.SkipPrevious, "Previous", tint = Color.White) }
                                IconButton(onClick = { if (controller.isPlaying) controller.pause() else controller.play() }) { Icon(if (controller.isPlaying) Icons.Default.PauseCircle else Icons.Default.PlayCircle, "Play or pause", tint = Color.White, modifier = Modifier.size(if (compactLayout) 38.dp else 48.dp)) }
                                IconButton(onClick = { controller.seekToNextMediaItem() }) { Icon(Icons.Default.SkipNext, "Next", tint = Color.White) }
                                IconButton(onClick = { controller.repeatMode = (controller.repeatMode + 1) % 3 }) { Icon(Icons.Default.Repeat, "Repeat", tint = PlayerCyan) }
                            }
                        }
                    }
                    if (chromeVisible && !compactVideo && !inPip) {
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp, vertical = 4.dp).animateContentSize(tween(220)), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box {
                                OutlinedButton(onClick = { speedMenu = true }, colors = ButtonDefaults.outlinedButtonColors(contentColor = PlayerCyan)) { Text("${speed}x") }
                                DropdownMenu(expanded = speedMenu, onDismissRequest = { speedMenu = false }) {
                                    listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f).forEach { value ->
                                        DropdownMenuItem(text = { Text("${value}x") }, onClick = { speed = value; controller?.setPlaybackParameters(PlaybackParameters(value)); speedMenu = false })
                                    }
                                }
                            }
                            OutlinedButton(onClick = { trimStartMs = 0L; trimEndMs = duration.coerceAtLeast(1000L); trimOpen = true }, enabled = video, colors = ButtonDefaults.outlinedButtonColors(contentColor = PlayerCyan)) { Icon(Icons.Default.ContentCut, null); Spacer(Modifier.width(3.dp)); Text("Trim") }
                            OutlinedButton(onClick = { filterOpen = true }, enabled = video, colors = ButtonDefaults.outlinedButtonColors(contentColor = PlayerCyan)) { Icon(Icons.Default.FilterVintage, null); Spacer(Modifier.width(3.dp)); Text("Filters") }
                            OutlinedButton(onClick = { captureVideoFrame(playerViewRef) }, enabled = video, colors = ButtonDefaults.outlinedButtonColors(contentColor = PlayerCyan)) { Icon(Icons.Default.PhotoCamera, null); Spacer(Modifier.width(3.dp)); Text("Capture") }
                            OutlinedButton(onClick = { subtitlePicker.launch(arrayOf("text/*", "application/x-subrip", "application/octet-stream")) }, enabled = video, colors = ButtonDefaults.outlinedButtonColors(contentColor = PlayerPurple)) {
                                Icon(Icons.Default.Subtitles, null); Spacer(Modifier.width(3.dp)); Text(if (subtitleMessage == "Subtitles") "Sub" else "CC", maxLines = 1)
                            }
                            Spacer(Modifier.weight(1f))
                            var timerMenu by remember { mutableStateOf(false) }
                            Box {
                                OutlinedButton(onClick = { timerMenu = true }, colors = ButtonDefaults.outlinedButtonColors(contentColor = PlayerCyan)) { Icon(Icons.Default.Timer, null); Text(if (sleepMinutes == 0) "Sleep" else "${sleepMinutes}m", maxLines = 1) }
                                DropdownMenu(expanded = timerMenu, onDismissRequest = { timerMenu = false }) {
                                    listOf(0, 5, 10, 15, 30, 45, 60).forEach { minutes ->
                                        DropdownMenuItem(text = { Text(if (minutes == 0) "Cancel timer" else "${minutes} minutes") }, onClick = {
                                            sleepMinutes = minutes
                                            sleepTask?.let { timerHandler.removeCallbacks(it) }
                                            if (minutes > 0) {
                                                val task = Runnable { mediaController?.pause(); sleepMinutes = 0 }
                                                sleepTask = task
                                                timerHandler.postDelayed(task, minutes * 60_000L)
                                            }
                                            timerMenu = false
                                        })
                                    }
                                }
                            }
                            IconButton(onClick = { requestedOrientation = if (landscape) ActivityInfo.SCREEN_ORIENTATION_PORTRAIT else ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE; fullScreen = true }) { Icon(Icons.Default.ScreenRotation, "Rotate", tint = PlayerCyan) }
                        }
                    }
                }
            }
        }
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: android.content.res.Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        pipMode = isInPictureInPictureMode
        if (isInPictureInPictureMode) {
            WindowCompat.setDecorFitsSystemWindows(window, true)
            WindowInsetsControllerCompat(window, window.decorView).show(WindowInsetsCompat.Type.systemBars())
        }
    }

    private fun enterPipMode() {
        if (Build.VERSION.SDK_INT >= 26) {
            try {
                val params = PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9)).build()
                enterPictureInPictureMode(params)
            } catch (_: Exception) { }
        }
    }

    @androidx.annotation.OptIn(UnstableApi::class)
    private fun sendVideoFilter(mode: String) {
        sendBroadcast(Intent(PlaybackService.ACTION_VIDEO_FILTER).setPackage(packageName).putExtra("filter", mode))
    }

    @androidx.annotation.OptIn(UnstableApi::class)
    private fun exportTrim(source: Uri, startMs: Long, endMs: Long, callback: (Boolean, String) -> Unit) {
        try {
            val folder = getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: filesDir
            if (!folder.exists()) folder.mkdirs()
            val output = File(folder, "Ak90_Trim_" + System.currentTimeMillis() + ".mp4")
            val clipping = ExoItem.ClippingConfiguration.Builder().setStartPositionMs(startMs).setEndPositionMs(endMs).build()
            val item = ExoItem.Builder().setUri(source).setClippingConfiguration(clipping).build()
            val edited = EditedMediaItem.Builder(item).build()
            val transformer = Transformer.Builder(this).addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    runOnUiThread { callback(true, "Trim saved in app Movies folder: " + output.name) }
                }
                override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                    runOnUiThread { callback(false, "Trim failed: " + (exportException.message ?: "Unsupported video format")) }
                }
            }).build()
            transformer.start(edited, output.absolutePath)
        } catch (error: Exception) {
            callback(false, "Could not start trim: " + (error.message ?: "Unknown error"))
        }
    }

    private fun captureVideoFrame(playerView: PlayerView?) {
        if (playerView == null || playerView.width <= 0 || playerView.height <= 0) {
            android.widget.Toast.makeText(this, "Video frame is not ready", android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        val surface = playerView.videoSurfaceView
        val width = (surface?.width ?: playerView.width).coerceAtLeast(1)
        val height = (surface?.height ?: playerView.height).coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val save: (Bitmap) -> Unit = { frame ->
            try {
                val name = "Ak90_Frame_" + System.currentTimeMillis() + ".jpg"
                if (Build.VERSION.SDK_INT >= 29) {
                    val values = ContentValues().apply {
                        put(MediaStore.Images.Media.DISPLAY_NAME, name)
                        put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                        put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Ak90 Player")
                        put(MediaStore.Images.Media.IS_PENDING, 1)
                    }
                    val imageUri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    if (imageUri == null) throw IllegalStateException("Could not create image file")
                    contentResolver.openOutputStream(imageUri)?.use { frame.compress(Bitmap.CompressFormat.JPEG, 95, it) }
                        ?: throw IllegalStateException("Could not write image")
                    val done = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
                    contentResolver.update(imageUri, done, null, null)
                } else {
                    val folder = getExternalFilesDir(Environment.DIRECTORY_PICTURES) ?: filesDir
                    if (!folder.exists()) folder.mkdirs()
                    File(folder, name).outputStream().use { frame.compress(Bitmap.CompressFormat.JPEG, 95, it) }
                }
                android.widget.Toast.makeText(this, "Video frame captured", android.widget.Toast.LENGTH_SHORT).show()
            } catch (error: Exception) {
                android.widget.Toast.makeText(this, "Capture failed: " + (error.message ?: "Unknown error"), android.widget.Toast.LENGTH_LONG).show()
            }
        }
        when (surface) {
            is SurfaceView -> {
                if (Build.VERSION.SDK_INT >= 26) android.view.PixelCopy.request(surface, bitmap, { result ->
                    if (result == android.view.PixelCopy.SUCCESS) save(bitmap)
                    else android.widget.Toast.makeText(this, "Could not capture this video frame", android.widget.Toast.LENGTH_SHORT).show()
                }, Handler(Looper.getMainLooper()))
                else { playerView.draw(android.graphics.Canvas(bitmap)); save(bitmap) }
            }
            is TextureView -> {
                val frame = surface.bitmap
                if (frame != null) save(frame) else android.widget.Toast.makeText(this, "Frame unavailable", android.widget.Toast.LENGTH_SHORT).show()
            }
            else -> { playerView.draw(android.graphics.Canvas(bitmap)); save(bitmap) }
        }
    }

    private fun sendAudioEffects(bands: List<Float>, bass: Float, virtualizer: Float) {
        getSharedPreferences("ak90_audio", MODE_PRIVATE).edit().apply {
            bands.forEachIndexed { index, value -> putFloat("band_$index", value) }
            putFloat("bass", bass)
            putFloat("virtualizer", virtualizer)
        }.apply()
        val intent = Intent(PlaybackService.ACTION_AUDIO_EFFECTS).setPackage(packageName)
            .putExtra("bands", ShortArray(bands.size) { (bands[it] * 100f).toInt().toShort() })
            .putExtra("bass", (bass * 10f).toInt())
            .putExtra("virtualizer", (virtualizer * 10f).toInt())
        sendBroadcast(intent)
    }

    override fun onStop() {
        if (currentIsVideo && !pipMode) mediaController?.pause()
        super.onStop()
    }

    override fun onDestroy() {
        sleepTask?.let { timerHandler.removeCallbacks(it) }
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
        mediaController = null
        super.onDestroy()
    }
}

private fun formatTime(ms: Long): String {
    val total = (ms.coerceAtLeast(0L) / 1000L)
    return "%d:%02d".format(total / 60, total % 60)
}
