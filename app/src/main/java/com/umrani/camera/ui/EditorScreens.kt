package com.umrani.camera.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.umrani.camera.data.MediaItem
import com.umrani.camera.data.MediaRepo
import com.umrani.camera.util.Adjustments
import com.umrani.camera.util.BitmapUtils
import com.umrani.camera.util.PhotoStyle
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Photo Editor. All edits are applied with a ColorMatrix to a COPY of the
 * bitmap; saving always writes a NEW MediaStore entry — the original photo
 * is never overwritten (Revert simply resets the sliders).
 * Sharpness is an approximation (contrast + saturation lift) and the
 * Portrait blur applies the blur to the whole copy — both are labelled as
 * best-effort in the UI notes.
 */
@Composable
fun PhotoEditorScreen(itemId: Long, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var item by remember { mutableStateOf<MediaItem?>(null) }
    var original by remember { mutableStateOf<Bitmap?>(null) }
    var preview by remember { mutableStateOf<Bitmap?>(null) }

    var style by remember { mutableStateOf(PhotoStyle.Standard) }
    var styleIntensity by remember { mutableFloatStateOf(1f) }
    var exposure by remember { mutableFloatStateOf(0f) }
    var contrast by remember { mutableFloatStateOf(0f) }
    var saturation by remember { mutableFloatStateOf(0f) }
    var warmth by remember { mutableFloatStateOf(0f) }
    var sharpness by remember { mutableFloatStateOf(0f) }
    var blurDepth by remember { mutableFloatStateOf(0f) }
    var rotation by remember { mutableFloatStateOf(0f) }
    var cropRatio by remember { mutableFloatStateOf(0f) } // 0 = free
    var status by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(itemId) {
        val found = withContext(Dispatchers.IO) { MediaRepo.findById(context, itemId) }
        item = found
        if (found != null) {
            original = withContext(Dispatchers.IO) {
                BitmapUtils.loadBitmap(context, found.uri, 2048)
            }
            preview = original
        }
    }

    fun recompute() {
        val src = original ?: return
        scope.launch {
            preview = withContext(Dispatchers.Default) {
                var bmp = BitmapUtils.rotate(src, rotation)
                if (cropRatio > 0f) bmp = BitmapUtils.centerCropToRatio(bmp, cropRatio)
                val matrix = BitmapUtils.buildMatrix(
                    style,
                    Adjustments(
                        exposure = exposure,
                        contrast = contrast,
                        saturation = saturation,
                        warmth = warmth,
                        sharpness = sharpness
                    ),
                    styleIntensity
                )
                bmp = BitmapUtils.applyMatrix(bmp, matrix)
                if (blurDepth > 0.01f) bmp = BitmapUtils.blur(bmp, blurDepth)
                bmp
            }
        }
    }

    Column(Modifier.fillMaxSize().background(Color.Black)) {
        SubTopBar("Photo Editor", onBack)
        val bmp = preview
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = item?.name,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxWidth().height(300.dp)
            )
        } else {
            Text(
                "Loading photo…", color = Color.Gray,
                modifier = Modifier.padding(24.dp)
            )
        }
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    // Auto enhance: a gentle fixed lift, same for every photo.
                    exposure = 0.06f
                    contrast = 0.12f
                    saturation = 0.15f
                    sharpness = 0.25f
                    recompute()
                }) { Text("Auto Enhance") }
                Button(onClick = {
                    exposure = 0f; contrast = 0f; saturation = 0f
                    warmth = 0f; sharpness = 0f; blurDepth = 0f
                    rotation = 0f; cropRatio = 0f
                    style = PhotoStyle.Standard; styleIntensity = 1f
                    preview = original
                }) { Text("Revert") }
            }
            Spacer(Modifier.height(6.dp))

            EditSlider("Exposure / Brightness", exposure, -0.5f..0.5f) {
                exposure = it; recompute()
            }
            EditSlider("Contrast", contrast, -0.5f..0.5f) { contrast = it; recompute() }
            EditSlider("Saturation", saturation, -0.5f..0.8f) {
                saturation = it; recompute()
            }
            EditSlider("Warmth", warmth, -0.4f..0.4f) { warmth = it; recompute() }
            EditSlider("Sharpness (approx.)", sharpness, 0f..1f) {
                sharpness = it; recompute()
            }
            EditSlider("Portrait blur (whole copy)", blurDepth, 0f..1f) {
                blurDepth = it; recompute()
            }

            Spacer(Modifier.height(8.dp))
            Text("Style", color = Color.White, fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PhotoStyle.entries.forEach { s ->
                    TextButton(onClick = { style = s; recompute() }) {
                        Text(
                            s.label,
                            color = if (style == s) Color.Yellow else Color.White
                        )
                    }
                }
            }
            EditSlider("Style intensity", styleIntensity, 0f..1f) {
                styleIntensity = it; recompute()
            }

            Spacer(Modifier.height(8.dp))
            Text("Crop / Rotate", color = Color.White, fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(
                    "Free" to 0f, "1:1" to 1f, "16:9" to 16f / 9f, "4:3" to 4f / 3f
                ).forEach { (label, ratio) ->
                    TextButton(onClick = { cropRatio = ratio; recompute() }) {
                        Text(
                            label,
                            color = if (cropRatio == ratio) Color.Yellow else Color.White
                        )
                    }
                }
                TextButton(onClick = {
                    rotation = (rotation + 90f) % 360f
                    recompute()
                }) { Text("Rotate 90°", color = Color.White) }
            }

            Spacer(Modifier.height(14.dp))
            status?.let { Text(it, color = Color.Yellow, fontSize = 13.sp) }
            Button(
                onClick = {
                    val toSave = preview ?: return@Button
                    scope.launch {
                        val ok = withContext(Dispatchers.IO) {
                            val name = "EDIT_" + SimpleDateFormat(
                                "yyyyMMdd_HHmmss", Locale.US
                            ).format(Date()) + ".jpg"
                            val entry = MediaRepo.createPhotoEntry(context, name)
                            if (entry == null) {
                                false
                            } else {
                                val (uri, stream) = entry
                                val saved = stream.use {
                                    toSave.compress(Bitmap.CompressFormat.JPEG, 92, it)
                                }
                                MediaRepo.finishPhotoEntry(context, uri)
                                saved
                            }
                        }
                        status = if (ok) {
                            "Saved as a new copy — the original is unchanged"
                        } else {
                            "Save failed"
                        }
                    }
                },
                modifier = Modifier.align(Alignment.CenterHorizontally)
            ) { Text("Save as Copy") }
            Spacer(Modifier.height(8.dp))
            Text(
                "Markup/drawing is not included in v1. Portrait blur applies to " +
                    "the whole copy (best-effort) — it is not subject-aware.",
                color = Color.Gray, fontSize = 12.sp
            )
        }
    }
}

@Composable
private fun EditSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit
) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = Color.White, fontSize = 13.sp, modifier = Modifier.weight(0.9f))
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            modifier = Modifier.weight(1.4f)
        )
        Text(
            String.format("%.2f", value), color = Color.Yellow, fontSize = 12.sp,
            modifier = Modifier.weight(0.35f)
        )
    }
}

/**
 * Video Editor (v1): in-app player with play/pause, seek, playback speed,
 * mute/volume and clip information.
 * HONEST LIMIT: trim export is NOT faked here — re-encoding a trimmed copy
 * needs a transcoder pipeline that is out of v1 scope, so this screen says
 * so plainly instead of pretending to save a trimmed file.
 */
@Composable
fun VideoEditorScreen(itemId: Long, onBack: () -> Unit) {
    val context = LocalContext.current
    var item by remember { mutableStateOf<MediaItem?>(null) }
    LaunchedEffect(itemId) {
        item = withContext(Dispatchers.IO) { MediaRepo.findById(context, itemId) }
    }
    Column(Modifier.fillMaxSize().background(Color.Black)) {
        SubTopBar("Video Editor", onBack)
        val found = item
        if (found == null) {
            Text("Video not found.", color = Color.Gray, modifier = Modifier.padding(24.dp))
        } else {
            VideoPlayerCore(found, Modifier.weight(1f))
            Column(Modifier.padding(16.dp)) {
                Text("Save quality", color = Color.White, fontWeight = FontWeight.SemiBold)
                Text(
                    "Original quality is kept — this app never re-encodes or " +
                        "lowers the quality of your videos in v1.",
                    color = Color.Gray, fontSize = 13.sp
                )
                Spacer(Modifier.height(8.dp))
                Text("Trim", color = Color.White, fontWeight = FontWeight.SemiBold)
                Text(
                    "Trim export is not included in v1: saving a trimmed copy " +
                        "requires a video transcoder, which is planned for a " +
                        "later version. Use the seek bar above to preview any " +
                        "part of the clip.",
                    color = Color.Gray, fontSize = 13.sp
                )
                Spacer(Modifier.height(8.dp))
                InfoText(found)
            }
        }
    }
}
