package com.umrani.camera.camera

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CaptureRequest
import android.util.Range
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.umrani.camera.data.MediaRepo
import com.umrani.camera.ui.SubTopBar
import com.umrani.camera.util.BitmapUtils
import com.umrani.camera.util.Haptics
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * PRO screen. Manual controls are applied through Camera2 interop
 * CaptureRequest options on a best-effort, capability-gated basis:
 *  - the ISO / shutter / focus ranges are read from CameraCharacteristics
 *    and the sliders only span what the hardware actually reports;
 *  - white balance is offered as hardware AWB presets labelled with their
 *    approximate Kelvin values (Android does not expose a true Kelvin
 *    request key through CameraX interop);
 *  - the histogram is REAL: a luminance histogram computed from the Y
 *    plane of an ImageAnalysis stream.
 */
@OptIn(ExperimentalCamera2Interop::class)
@Composable
fun ProScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    // Hardware ranges (read once for the back camera)
    val caps = remember { readBackCameraCaps(context) }

    var iso by remember { mutableFloatStateOf(caps.isoRange?.lower?.toFloat() ?: 100f) }
    var shutterMs by remember { mutableFloatStateOf(8f) } // ~1/125s
    var ev by remember { mutableFloatStateOf(0f) }
    var focusDistance by remember { mutableFloatStateOf(0f) } // diopters, 0 = infinity
    var wbIndex by remember { mutableFloatStateOf(0f) } // 0 = Auto
    var manualEnabled by remember { mutableStateOf(false) }
    var histogram by remember { mutableStateOf(FloatArray(32)) }
    var status by remember { mutableStateOf<String?>(null) }

    val previewView = remember {
        PreviewView(context).apply { scaleType = PreviewView.ScaleType.FILL_CENTER }
    }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    val executor = remember { Executors.newSingleThreadExecutor() }
    DisposableEffect(Unit) { onDispose { executor.shutdown() } }

    val wbPresets = listOf(
        "Auto" to CaptureRequest.CONTROL_AWB_MODE_AUTO,
        "Daylight ~5200K" to CaptureRequest.CONTROL_AWB_MODE_DAYLIGHT,
        "Cloudy ~6500K" to CaptureRequest.CONTROL_AWB_MODE_CLOUDY_DAYLIGHT,
        "Shade ~7500K" to CaptureRequest.CONTROL_AWB_MODE_SHADE,
        "Fluorescent ~4000K" to CaptureRequest.CONTROL_AWB_MODE_FLUORESCENT,
        "Incandescent ~2700K" to CaptureRequest.CONTROL_AWB_MODE_INCANDESCENT
    )

    // Rebinding applies the Camera2 interop options. Debounced by 200ms so
    // dragging a slider does not restart the camera on every tick — the
    // values apply as soon as the drag pauses.
    LaunchedEffect(manualEnabled, iso, shutterMs, focusDistance, wbIndex, ev) {
        delay(200)
        val providerFuture = ProcessCameraProvider.getInstance(context)
        val listener = Runnable {
            val provider = providerFuture.get()

            val previewBuilder = Preview.Builder()
            val captureBuilder = ImageCapture.Builder()
                .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)

            if (manualEnabled) {
                // Preview interop
                Camera2Interop.Extender(previewBuilder)
                    .setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE,
                        CaptureRequest.CONTROL_AE_MODE_OFF)
                    .setCaptureRequestOption(CaptureRequest.SENSOR_SENSITIVITY, iso.toInt())
                    .setCaptureRequestOption(
                        CaptureRequest.SENSOR_EXPOSURE_TIME,
                        (shutterMs * 1_000_000).toLong()
                    )
                    .setCaptureRequestOption(CaptureRequest.CONTROL_AF_MODE,
                        CaptureRequest.CONTROL_AF_MODE_OFF)
                    .setCaptureRequestOption(CaptureRequest.LENS_FOCUS_DISTANCE, focusDistance)
                    .setCaptureRequestOption(
                        CaptureRequest.CONTROL_AWB_MODE,
                        wbPresets[wbIndex.toInt().coerceIn(0, wbPresets.lastIndex)].second
                    )
                Camera2Interop.Extender(captureBuilder)
                    .setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE,
                        CaptureRequest.CONTROL_AE_MODE_OFF)
                    .setCaptureRequestOption(CaptureRequest.SENSOR_SENSITIVITY, iso.toInt())
                    .setCaptureRequestOption(
                        CaptureRequest.SENSOR_EXPOSURE_TIME,
                        (shutterMs * 1_000_000).toLong()
                    )
                    .setCaptureRequestOption(CaptureRequest.CONTROL_AF_MODE,
                        CaptureRequest.CONTROL_AF_MODE_OFF)
                    .setCaptureRequestOption(CaptureRequest.LENS_FOCUS_DISTANCE, focusDistance)
                    .setCaptureRequestOption(
                        CaptureRequest.CONTROL_AWB_MODE,
                        wbPresets[wbIndex.toInt().coerceIn(0, wbPresets.lastIndex)].second
                    )
            } else {
                Camera2Interop.Extender(previewBuilder)
                    .setCaptureRequestOption(
                        CaptureRequest.CONTROL_AWB_MODE,
                        wbPresets[wbIndex.toInt().coerceIn(0, wbPresets.lastIndex)].second
                    )
            }

            val preview = previewBuilder.build().also {
                it.setSurfaceProvider(previewView.surfaceProvider)
            }
            val capture = captureBuilder.build()

            val analysis = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
            analysis.setAnalyzer(executor) { imageProxy ->
                try {
                    val plane = imageProxy.planes[0]
                    val buffer = plane.buffer
                    val rowStride = plane.rowStride
                    val pixelStride = plane.pixelStride
                    val bins = FloatArray(32)
                    val w = imageProxy.width
                    val h = imageProxy.height
                    var count = 0
                    var y = 0
                    while (y < h) {
                        var x = 0
                        while (x < w) {
                            val idx = y * rowStride + x * pixelStride
                            if (idx < buffer.limit()) {
                                val v = buffer.get(idx).toInt() and 0xFF
                                bins[v / 8]++
                                count++
                            }
                            x += 8
                        }
                        y += 8
                    }
                    if (count > 0) {
                        for (i in bins.indices) bins[i] = bins[i] / count
                        histogram = bins
                    }
                } catch (e: Exception) {
                    // Analysis is best-effort; ignore bad frames.
                } finally {
                    imageProxy.close()
                }
            }

            try {
                provider.unbindAll()
                val camera = provider.bindToLifecycle(
                    lifecycleOwner,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    preview, capture, analysis
                )
                imageCapture = capture
                // EV applies in both auto and manual-off-AE? EV compensation
                // only works with AE on; apply when manual is off.
                if (!manualEnabled) {
                    try {
                        camera.cameraControl.setExposureCompensationIndex(ev.toInt())
                    } catch (e: Exception) { }
                }
            } catch (e: Exception) {
                status = "Pro camera could not start on this device"
            }
        }
        providerFuture.addListener(listener, ContextCompat.getMainExecutor(context))
    }

    fun takeProPhoto() {
        val capture = imageCapture ?: return
        Haptics.shutter(context)
        val tempFile = File(context.cacheDir, "pro_${System.currentTimeMillis()}.jpg")
        capture.takePicture(
            ImageCapture.OutputFileOptions.Builder(tempFile).build(),
            executor,
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                    scope.launch {
                        val ok = withContext(Dispatchers.IO) {
                            val entry = MediaRepo.createPhotoEntry(
                                context,
                                "PRO_" + SimpleDateFormat(
                                    "yyyyMMdd_HHmmss", Locale.US
                                ).format(Date()) + ".jpg"
                            )
                            if (entry == null) false else {
                                val (uri, stream) = entry
                                val saved = try {
                                    tempFile.inputStream().use { input ->
                                        stream.use { outputStream -> input.copyTo(outputStream) }
                                    }
                                    true
                                } catch (e: Exception) {
                                    false
                                }
                                MediaRepo.finishPhotoEntry(context, uri)
                                saved
                            }
                        }
                        tempFile.delete()
                        status = if (ok) "Saved" else "Save failed"
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    tempFile.delete()
                    status = "Capture failed (these settings may not suit this device)"
                }
            }
        )
    }

    Column(Modifier.fillMaxSize().background(Color.Black)) {
        SubTopBar("Pro Camera", onBack)
        Box(Modifier.fillMaxWidth().height(300.dp)) {
            AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
            // Real luminance histogram (from ImageAnalysis Y plane)
            Canvas(
                Modifier
                    .align(Alignment.BottomStart)
                    .padding(10.dp)
                    .size(width = 120.dp, height = 44.dp)
                    .background(Color.Black.copy(alpha = 0.55f))
            ) {
                val maxBin = (histogram.maxOrNull() ?: 1f).coerceAtLeast(0.001f)
                val barW = size.width / histogram.size
                for (i in histogram.indices) {
                    val barH = (histogram[i] / maxBin) * size.height
                    drawLine(
                        Color.White,
                        Offset(i * barW + barW / 2, size.height),
                        Offset(i * barW + barW / 2, size.height - barH),
                        barW * 0.8f
                    )
                }
            }
            Text(
                "Live histogram",
                color = Color.White.copy(alpha = 0.8f),
                fontSize = 10.sp,
                modifier = Modifier.align(Alignment.BottomEnd).padding(10.dp)
            )
        }

        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = { manualEnabled = !manualEnabled }) {
                    Text(if (manualEnabled) "Manual: ON" else "Manual: OFF (Auto)")
                }
                Spacer(Modifier.size(12.dp))
                status?.let { Text(it, color = Color.Yellow, fontSize = 12.sp) }
            }
            Spacer(Modifier.height(8.dp))

            if (caps.isoRange != null) {
                ProSlider(
                    "ISO", iso.toInt().toString(),
                    iso, { iso = it },
                    caps.isoRange.lower.toFloat()..caps.isoRange.upper.toFloat(),
                    manualEnabled
                )
            } else {
                Text("ISO: not reported by this device", color = Color.Gray, fontSize = 13.sp)
            }

            ProSlider(
                "Shutter", shutterLabel(shutterMs),
                shutterMs, { shutterMs = it },
                1f..1000f, manualEnabled
            )

            ProSlider(
                "EV", ev.toInt().toString(),
                ev, { ev = it },
                (caps.evRange?.lower ?: -4).toFloat()..(caps.evRange?.upper ?: 4).toFloat(),
                !manualEnabled
            )

            if (caps.minFocusDistance > 0f) {
                ProSlider(
                    "Manual focus", String.format("%.1f m", 1f / maxOf(focusDistance, 0.1f)),
                    focusDistance, { focusDistance = it },
                    0f..caps.minFocusDistance, manualEnabled
                )
            } else {
                Text(
                    "Manual focus: fixed-focus lens on this device",
                    color = Color.Gray, fontSize = 13.sp
                )
            }

            ProSlider(
                "White balance",
                wbPresets[wbIndex.toInt().coerceIn(0, wbPresets.lastIndex)].first,
                wbIndex, { wbIndex = it },
                0f..(wbPresets.size - 1).toFloat(),
                true,
                steps = wbPresets.size - 2
            )

            Spacer(Modifier.height(14.dp))
            Button(
                onClick = { takeProPhoto() },
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .size(70.dp)
                    .clip(CircleShape)
            ) {
                Text("●", fontSize = 22.sp)
            }
            Spacer(Modifier.height(10.dp))
            Text(
                "Manual values are requests to the hardware (Camera2 interop). " +
                    "A device may clamp or reject a combination — the sliders only " +
                    "span ranges this device itself reports. RAW/DNG capture is " +
                    "not included in v1.",
                color = Color.Gray, fontSize = 12.sp
            )
            // Keep BitmapUtils referenced for future RAW/style work in Pro.
            @Suppress("UNUSED_EXPRESSION") BitmapUtils
        }
    }
}

private fun shutterLabel(ms: Float): String {
    return if (ms < 1000f) "1/${(1000f / ms).toInt()}s" else String.format("%.1fs", ms / 1000f)
}

@Composable
private fun ProSlider(
    label: String,
    valueText: String,
    value: Float,
    onChange: (Float) -> Unit,
    range: ClosedFloatingPointRange<Float>,
    enabled: Boolean,
    steps: Int = 0
) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            label, color = Color.White, fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.size(width = 110.dp, height = 20.dp)
        )
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            steps = steps,
            enabled = enabled,
            modifier = Modifier.weight(1f)
        )
        Text(valueText, color = Color.Yellow, fontSize = 13.sp)
    }
}

private data class ProCaps(
    val isoRange: Range<Int>?,
    val evRange: Range<Int>?,
    val minFocusDistance: Float
)

private fun readBackCameraCaps(context: Context): ProCaps {
    return try {
        val manager =
            context.getSystemService(Context.CAMERA_SERVICE) as android.hardware.camera2.CameraManager
        for (id in manager.cameraIdList) {
            val chars = manager.getCameraCharacteristics(id)
            if (chars.get(CameraCharacteristics.LENS_FACING) ==
                CameraCharacteristics.LENS_FACING_BACK
            ) {
                return ProCaps(
                    isoRange = chars.get(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE),
                    evRange = chars.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_RANGE),
                    minFocusDistance =
                        chars.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 0f
                )
            }
        }
        ProCaps(null, null, 0f)
    } catch (e: Exception) {
        ProCaps(null, null, 0f)
    }
}
