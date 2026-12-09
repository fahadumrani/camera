package com.umrani.camera.ui

import android.content.Intent
import android.media.MediaPlayer
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.exifinterface.media.ExifInterface
import com.umrani.camera.data.MediaItem
import com.umrani.camera.data.MediaRepo
import com.umrani.camera.data.MetaStore
import com.umrani.camera.util.BitmapUtils
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * In-app photo viewer. Swipe between items (HorizontalPager), pinch /
 * double-tap zoom, swipe down to close, swipe up for the info panel.
 * It never hands the photo to an external gallery app.
 */
@Composable
fun PhotoViewerScreen(
    startId: Long,
    onBack: () -> Unit,
    onOpenEditor: (Long) -> Unit,
    onOpenInfo: (Long) -> Unit,
    onOpenVideoPlayer: (Long) -> Unit,
    onOpenLivePhoto: (Long) -> Unit
) {
    val context = LocalContext.current
    val all = rememberMediaItems()
    val trashed = MetaStore.trashed(context)
    val hidden = MetaStore.hidden(context)
    val items = all.filter { it.id !in trashed && it.id !in hidden }
    if (items.isEmpty()) {
        Column(Modifier.fillMaxSize().background(Color.Black)) {
            SubTopBar("Viewer", onBack)
            Text("Nothing to show.", color = Color.Gray, modifier = Modifier.padding(24.dp))
        }
        return
    }
    val startIndex = items.indexOfFirst { it.id == startId }.coerceAtLeast(0)
    val pagerState = rememberPagerState(initialPage = startIndex) { items.size }
    val current = items[pagerState.currentPage]

    var showInfo by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var isFav by remember(current.id) { mutableStateOf(MetaStore.isFavorite(context, current.id)) }
    var reloadKey by remember { mutableIntStateOf(0) }

    // Reload after delete/hide so the pager drops the item
    val visibleItems = rememberMediaItems(reloadKey).filter {
        it.id !in MetaStore.trashed(context) && it.id !in MetaStore.hidden(context)
    }
    val displayItems = if (reloadKey == 0) items else visibleItems

    Column(Modifier.fillMaxSize().background(Color.Black)) {
        Box(Modifier.weight(1f)) {
            if (displayItems.isNotEmpty()) {
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize()
                ) { page ->
                    val item = displayItems[page]
                    if (item.isVideo) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            MediaThumbnail(item, Modifier.fillMaxSize())
                            IconButton(
                                onClick = { onOpenVideoPlayer(item.id) },
                                modifier = Modifier
                                    .background(Color.Black.copy(alpha = 0.5f))
                            ) {
                                Icon(
                                    Icons.Filled.PlayArrow,
                                    contentDescription = "Play video",
                                    tint = Color.White
                                )
                            }
                        }
                    } else {
                        ZoomablePhoto(
                            item = item,
                            onSwipeDown = onBack,
                            onSwipeUp = { showInfo = true }
                        )
                    }
                }
            }
            IconButton(
                onClick = onBack,
                modifier = Modifier.align(Alignment.TopStart).padding(6.dp)
            ) {
                Icon(Icons.Filled.Close, contentDescription = "Close", tint = Color.White)
            }
            Text(
                "${pagerState.currentPage + 1} / ${displayItems.size}",
                color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp,
                modifier = Modifier.align(Alignment.TopEnd).padding(16.dp)
            )
        }

        // Action bar
        Row(
            Modifier.fillMaxWidth().padding(vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            ViewerAction(
                if (isFav) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                if (isFav) "Unfavorite" else "Favorite"
            ) {
                isFav = !isFav
                MetaStore.setFavorite(context, current.id, isFav)
            }
            if (!current.isVideo) {
                ViewerAction(Icons.Filled.Edit, "Edit") { onOpenEditor(current.id) }
            }
            ViewerAction(Icons.Filled.Share, "Share") {
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = current.mimeType.ifBlank {
                        if (current.isVideo) "video/*" else "image/*"
                    }
                    putExtra(Intent.EXTRA_STREAM, current.uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(intent, "Share"))
            }
            ViewerAction(Icons.Filled.VisibilityOff, "Hide") {
                MetaStore.setHidden(context, current.id, true)
                reloadKey++
            }
            ViewerAction(Icons.Filled.Delete, "Delete") { confirmDelete = true }
            ViewerAction(Icons.Filled.Info, "Info") { onOpenInfo(current.id) }
        }
        if (!current.isVideo) {
            TextButton(
                onClick = { onOpenLivePhoto(current.id) },
                modifier = Modifier.align(Alignment.CenterHorizontally)
            ) {
                Text("Live Photo effects", color = Color.Yellow, fontSize = 13.sp)
            }
        }
    }

    if (showInfo) {
        AlertDialog(
            onDismissRequest = { showInfo = false },
            title = { Text(current.name) },
            text = { InfoText(item = current) },
            confirmButton = {
                TextButton(onClick = { showInfo = false }) { Text("Close") }
            }
        )
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Move to Trash?") },
            text = { Text("You can restore it from Trash inside this app.") },
            confirmButton = {
                TextButton(onClick = {
                    MetaStore.setTrashed(context, current.id, true)
                    confirmDelete = false
                    reloadKey++
                }) { Text("Move to Trash") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun ViewerAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.clickable { onClick() }.padding(6.dp)
    ) {
        Icon(icon, contentDescription = label, tint = Color.White)
        Text(label, color = Color.White, fontSize = 10.sp)
    }
}

@Composable
private fun ZoomablePhoto(item: MediaItem, onSwipeDown: () -> Unit, onSwipeUp: () -> Unit) {
    val context = LocalContext.current
    var bitmap by remember(item.id) {
        mutableStateOf<android.graphics.Bitmap?>(null)
    }
    LaunchedEffect(item.id) {
        bitmap = withContext(Dispatchers.IO) { BitmapUtils.loadBitmap(context, item.uri, 2048) }
    }
    var scale by remember(item.id) { mutableFloatStateOf(1f) }
    var offset by remember(item.id) { mutableStateOf(Offset.Zero) }
    var verticalTravel by remember(item.id) { mutableFloatStateOf(0f) }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val bmp = bitmap
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = item.name,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(item.id) {
                        detectTapGestures(
                            onDoubleTap = {
                                if (scale > 1f) {
                                    scale = 1f
                                    offset = Offset.Zero
                                } else {
                                    scale = 2.5f
                                }
                            }
                        )
                    }
                    .pointerInput(item.id) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            if (scale > 1f || zoom != 1f) {
                                scale = (scale * zoom).coerceIn(1f, 5f)
                                offset += pan
                                if (scale == 1f) offset = Offset.Zero
                            } else {
                                verticalTravel += pan.y
                            }
                        }
                    }
                    .pointerInput(item.id) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent()
                                if (event.changes.all { !it.pressed }) {
                                    if (scale == 1f) {
                                        if (verticalTravel > 260f) onSwipeDown()
                                        else if (verticalTravel < -260f) onSwipeUp()
                                    }
                                    verticalTravel = 0f
                                }
                            }
                        }
                    }
                    .graphicsLayer(
                        scaleX = scale, scaleY = scale,
                        translationX = offset.x, translationY = offset.y
                    )
            )
        } else {
            MediaThumbnail(item, Modifier.fillMaxSize())
        }
    }
}

/** Shared info text (viewer panel + Photo Info screen). */
@Composable
fun InfoText(item: MediaItem) {
    val context = LocalContext.current
    var exifLines by remember(item.id) { mutableStateOf<List<String>>(emptyList()) }
    LaunchedEffect(item.id) {
        exifLines = withContext(Dispatchers.IO) {
            val lines = mutableListOf<String>()
            try {
                context.contentResolver.openInputStream(item.uri)?.use { stream ->
                    val exif = ExifInterface(stream)
                    val dateTime = exif.getAttribute(ExifInterface.TAG_DATETIME)
                    val make = exif.getAttribute(ExifInterface.TAG_MAKE)
                    val model = exif.getAttribute(ExifInterface.TAG_MODEL)
                    val iso = exif.getAttribute(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY)
                    val exposure = exif.getAttribute(ExifInterface.TAG_EXPOSURE_TIME)
                    val focal = exif.getAttribute(ExifInterface.TAG_FOCAL_LENGTH)
                    if (dateTime != null) lines.add("Captured: $dateTime")
                    if (make != null || model != null) {
                        lines.add("Camera: ${make ?: ""} ${model ?: ""}".trim())
                    }
                    if (iso != null) lines.add("ISO: $iso")
                    if (exposure != null) lines.add("Exposure: ${exposure}s")
                    if (focal != null) lines.add("Focal length: ${focal}mm")
                    val latLong = exif.latLong
                    if (latLong != null) {
                        lines.add(
                            String.format(
                                "Location: %.5f, %.5f", latLong[0], latLong[1]
                            )
                        )
                    }
                }
            } catch (e: Exception) {
                // EXIF is best-effort; MediaStore fields below still show.
            }
            lines
        }
    }
    val dateText = remember(item.dateTakenMillis) {
        SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.US).format(Date(item.dateTakenMillis))
    }
    Column {
        Text("Name: ${item.name}", fontSize = 13.sp)
        Text("Date: $dateText", fontSize = 13.sp)
        Text("Size: ${formatBytes(item.sizeBytes)}", fontSize = 13.sp)
        if (item.width > 0) {
            Text("Dimensions: ${item.width} × ${item.height}", fontSize = 13.sp)
        }
        if (item.isVideo) {
            Text("Duration: ${formatDuration(item.durationMillis)}", fontSize = 13.sp)
        }
        exifLines.forEach { Text(it, fontSize = 13.sp) }
    }
}

/** Dedicated Photo Info screen (same data as the viewer's info panel). */
@Composable
fun PhotoInfoScreen(itemId: Long, onBack: () -> Unit) {
    val context = LocalContext.current
    var item by remember { mutableStateOf<MediaItem?>(null) }
    LaunchedEffect(itemId) {
        item = withContext(Dispatchers.IO) { MediaRepo.findById(context, itemId) }
    }
    Column(Modifier.fillMaxSize().background(Color.Black)) {
        SubTopBar("Photo Info", onBack)
        val found = item
        if (found == null) {
            Text("Item not found.", color = Color.Gray, modifier = Modifier.padding(24.dp))
        } else {
            Column(Modifier.padding(18.dp)) { InfoText(found) }
        }
    }
}

/** In-app video player (SurfaceView + MediaPlayer: speed + volume control). */
@Composable
fun VideoPlayerScreen(
    itemId: Long,
    onBack: () -> Unit,
    onOpenEditor: (Long) -> Unit
) {
    val context = LocalContext.current
    var item by remember { mutableStateOf<MediaItem?>(null) }
    LaunchedEffect(itemId) {
        item = withContext(Dispatchers.IO) { MediaRepo.findById(context, itemId) }
    }
    Column(Modifier.fillMaxSize().background(Color.Black)) {
        SubTopBar("Video", onBack)
        val found = item
        if (found == null) {
            Text("Video not found.", color = Color.Gray, modifier = Modifier.padding(24.dp))
        } else {
            VideoPlayerCore(found, Modifier.weight(1f))
            TextButton(
                onClick = { onOpenEditor(found.id) },
                modifier = Modifier.align(Alignment.CenterHorizontally)
            ) {
                Text("Open in Video Editor", color = Color.Yellow)
            }
        }
    }
}

@Composable
fun VideoPlayerCore(item: MediaItem, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val player = remember(item.id) { MediaPlayer() }
    var isPlaying by remember(item.id) { mutableStateOf(false) }
    var positionMs by remember(item.id) { mutableIntStateOf(0) }
    var durationMs by remember(item.id) { mutableIntStateOf(0) }
    var speed by remember(item.id) { mutableFloatStateOf(1f) }
    var muted by remember(item.id) { mutableStateOf(false) }

    DisposableEffect(item.id) {
        onDispose {
            try { player.release() } catch (e: Exception) { }
        }
    }
    LaunchedEffect(isPlaying) {
        while (isPlaying) {
            try {
                positionMs = player.currentPosition
                durationMs = player.duration
            } catch (e: Exception) { }
            delay(300)
        }
    }

    Column(modifier.background(Color.Black)) {
        AndroidView(
            factory = { ctx ->
                SurfaceView(ctx).apply {
                    holder.addCallback(object : SurfaceHolder.Callback {
                        override fun surfaceCreated(holder: SurfaceHolder) {
                            try {
                                player.setDisplay(holder)
                                player.setDataSource(ctx, item.uri)
                                player.setOnPreparedListener {
                                    durationMs = it.duration
                                    it.start()
                                    isPlaying = true
                                }
                                player.setOnCompletionListener { isPlaying = false }
                                player.prepareAsync()
                            } catch (e: Exception) { }
                        }

                        override fun surfaceChanged(
                            holder: SurfaceHolder, format: Int, width: Int, height: Int
                        ) { }

                        override fun surfaceDestroyed(holder: SurfaceHolder) {
                            try { player.setDisplay(null) } catch (e: Exception) { }
                        }
                    })
                }
            },
            modifier = Modifier.weight(1f).fillMaxWidth()
        )
        Slider(
            value = positionMs.toFloat(),
            onValueChange = { value ->
                positionMs = value.toInt()
                try { player.seekTo(value.toInt()) } catch (e: Exception) { }
            },
            valueRange = 0f..durationMs.toFloat().coerceAtLeast(1f),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)
        )
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = {
                try {
                    if (player.isPlaying) {
                        player.pause()
                        isPlaying = false
                    } else {
                        player.start()
                        isPlaying = true
                    }
                } catch (e: Exception) { }
            }) {
                Text(if (isPlaying) "Pause" else "Play", color = Color.White)
            }
            Row {
                listOf(0.5f, 1f, 2f).forEach { s ->
                    TextButton(onClick = {
                        speed = s
                        try {
                            player.playbackParams =
                                player.playbackParams.setSpeed(s)
                        } catch (e: Exception) { }
                    }) {
                        Text(
                            "${s}x",
                            color = if (speed == s) Color.Yellow else Color.White,
                            fontWeight = if (speed == s) FontWeight.Bold else FontWeight.Normal
                        )
                    }
                }
            }
            TextButton(onClick = {
                muted = !muted
                try {
                    val v = if (muted) 0f else 1f
                    player.setVolume(v, v)
                } catch (e: Exception) { }
            }) {
                Text(if (muted) "Unmute" else "Mute", color = Color.White)
            }
        }
        Text(
            "${formatDuration(positionMs.toLong())} / ${formatDuration(durationMs.toLong())}",
            color = Color.Gray, fontSize = 12.sp,
            modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 8.dp)
        )
    }
}

/**
 * Live Photo effects screen. Looks for the companion motion clip saved next
 * to the photo (IMG_…_live.mp4). Loop genuinely loops the clip; Bounce and
 * Long Exposure are labelled honestly for v1.
 */
@Composable
fun LivePhotoScreen(itemId: Long, onBack: () -> Unit) {
    val context = LocalContext.current
    val all = rememberMediaItems()
    var photo by remember { mutableStateOf<MediaItem?>(null) }
    var clip by remember { mutableStateOf<MediaItem?>(null) }
    var effect by remember { mutableStateOf("Loop") }

    LaunchedEffect(all, itemId) {
        val found = all.firstOrNull { it.id == itemId }
        photo = found
        if (found != null) {
            clip = all
                .filter { it.isVideo && it.name.contains("_live") }
                .minByOrNull {
                    kotlin.math.abs(it.dateTakenMillis - found.dateTakenMillis)
                }
                ?.takeIf {
                    kotlin.math.abs(it.dateTakenMillis - found.dateTakenMillis) < 10_000
                }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .verticalScroll(rememberScrollState())
    ) {
        SubTopBar("Live Photo", onBack)
        val foundPhoto = photo
        val foundClip = clip
        if (foundPhoto == null) {
            Text("Photo not found.", color = Color.Gray, modifier = Modifier.padding(24.dp))
            return@Column
        }
        if (foundClip != null && effect != "Long Exposure") {
            Box(Modifier.fillMaxWidth().height(420.dp)) {
                LoopingClipPlayer(foundClip)
            }
            Text(
                "Motion clip found. Loop plays it continuously.",
                color = Color.Gray, fontSize = 12.sp, modifier = Modifier.padding(14.dp)
            )
        } else {
            MediaThumbnail(foundPhoto, Modifier.fillMaxWidth().height(420.dp))
            Text(
                if (foundClip == null) {
                    "No motion clip was saved for this photo (Live was off when it was taken)."
                } else {
                    "Long Exposure in v1 shows the key photo only."
                },
                color = Color.Gray, fontSize = 12.sp, modifier = Modifier.padding(14.dp)
            )
        }
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            listOf("Loop", "Bounce", "Long Exposure").forEach { label ->
                TextButton(onClick = { effect = label }) {
                    Text(
                        label,
                        color = if (effect == label) Color.Yellow else Color.White,
                        fontWeight = if (effect == label) FontWeight.Bold else FontWeight.Normal
                    )
                }
            }
        }
        if (effect == "Bounce") {
            Text(
                "Bounce (forward + reverse playback) is not included in v1 — " +
                    "the clip plays forward with Loop.",
                color = Color.Yellow, fontSize = 12.sp, modifier = Modifier.padding(14.dp)
            )
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun LoopingClipPlayer(item: MediaItem) {
    val player = remember(item.id) { MediaPlayer() }
    DisposableEffect(item.id) {
        onDispose {
            try { player.release() } catch (e: Exception) { }
        }
    }
    AndroidView(
        factory = { ctx ->
            SurfaceView(ctx).apply {
                holder.addCallback(object : SurfaceHolder.Callback {
                    override fun surfaceCreated(holder: SurfaceHolder) {
                        try {
                            player.setDisplay(holder)
                            player.setDataSource(ctx, item.uri)
                            player.isLooping = true
                            player.setOnPreparedListener { it.start() }
                            player.prepareAsync()
                        } catch (e: Exception) { }
                    }

                    override fun surfaceChanged(
                        holder: SurfaceHolder, format: Int, width: Int, height: Int
                    ) { }

                    override fun surfaceDestroyed(holder: SurfaceHolder) {
                        try { player.setDisplay(null) } catch (e: Exception) { }
                    }
                })
            }
        },
        modifier = Modifier.fillMaxSize()
    )
}
