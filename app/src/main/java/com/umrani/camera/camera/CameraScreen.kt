package com.umrani.camera.camera

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CaptureRequest
import android.os.Build
import android.provider.MediaStore
import android.util.Range
import android.view.KeyEvent
import android.widget.Toast
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.extensions.ExtensionMode
import androidx.camera.extensions.ExtensionsManager
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.MediaStoreOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.FlashAuto
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.umrani.camera.data.MediaItem
import com.umrani.camera.data.MediaRepo
import com.umrani.camera.data.MetaStore
import com.umrani.camera.ui.MediaThumbnail
import com.umrani.camera.util.BitmapUtils
import com.umrani.camera.util.Haptics
import com.umrani.camera.util.PhotoStyle
import com.umrani.camera.util.VolumeKeyBus
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.atan2
import kotlin.math.hypot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class CamMode(val label: String) {
    SLOMO("SLO-MO"),
    VIDEO("VIDEO"),
    PHOTO("PHOTO"),
    PORTRAIT("PORTRAIT"),
    PANO("PANO")
}

/** Max AE target FPS range the hardware advertises for the given lens facing. */
private fun maxFpsRange(context: Context, front: Boolean): Range<Int>? {
    return try {
        val manager =
            context.getSystemService(Context.CAMERA_SERVICE) as android.hardware.camera2.CameraManager
        for (id in manager.cameraIdList) {
            val chars = manager.getCameraCharacteristics(id)
            val facing = chars.get(CameraCharacteristics.LENS_FACING)
            val want =
                if (front) CameraCharacteristics.LENS_FACING_FRONT
                else CameraCharacteristics.LENS_FACING_BACK
            if (facing == want) {
                val ranges = chars.get(
                    CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES
                ) ?: return null
                return ranges.maxByOrNull { it.upper }
            }
        }
        null
    } catch (e: Exception) {
        null
    }
}

@Composable
fun CameraScreen(
    hasAudioPermission: Boolean,
    onOpenGallery: () -> Unit,
    onOpenViewer: (Long) -> Unit,
    onOpenPro: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenPano: () -> Unit,
    onOpenDoc: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    // ---------- persisted / remembered state ----------
    var mode by remember {
        mutableStateOf(
            if (MetaStore.preserveSettings(context))
                runCatching { CamMode.valueOf(MetaStore.lastMode(context)) }
                    .getOrDefault(CamMode.PHOTO)
            else CamMode.PHOTO
        )
    }
    var style by remember {
        mutableStateOf(
            if (MetaStore.preserveSettings(context))
                PhotoStyle.fromLabel(MetaStore.lastStyle(context))
            else PhotoStyle.Standard
        )
    }
    var lensFront by remember { mutableStateOf(false) }
    var flashMode by remember { mutableIntStateOf(ImageCapture.FLASH_MODE_OFF) }
    var torchOn by remember { mutableStateOf(false) }
    var showStrip by remember { mutableStateOf(false) }
    var gridOn by remember { mutableStateOf(MetaStore.gridEnabled(context)) }
    var levelOn by remember { mutableStateOf(MetaStore.levelEnabled(context)) }
    var liveOn by remember { mutableStateOf(MetaStore.liveEnabled(context)) }
    var nightOn by remember { mutableStateOf(false) }
    var timerSec by remember { mutableIntStateOf(0) }
    var countdown by remember { mutableIntStateOf(-1) }
    var ratioLabel by remember { mutableStateOf("4:3") }
    var evOffset by remember { mutableIntStateOf(0) }
    var zoomRatio by remember { mutableFloatStateOf(1f) }
    var minZoom by remember { mutableFloatStateOf(1f) }
    var maxZoom by remember { mutableFloatStateOf(1f) }
    var isRecording by remember { mutableStateOf(false) }
    var quickTakeActive by remember { mutableStateOf(false) }
    var recordSeconds by remember { mutableLongStateOf(0L) }
    var focusPoint by remember { mutableStateOf<Offset?>(null) }
    var focusLocked by remember { mutableStateOf(false) }
    var showSunSlider by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<String?>(null) }
    var lastItem by remember { mutableStateOf<MediaItem?>(null) }
    var levelRoll by remember { mutableFloatStateOf(0f) }

    // ---------- camera objects ----------
    val previewView = remember { PreviewView(context).apply {
        scaleType = PreviewView.ScaleType.FILL_CENTER
    } }
    var camera by remember { mutableStateOf<Camera?>(null) }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    var videoCapture by remember { mutableStateOf<VideoCapture<Recorder>?>(null) }
    var activeRecording by remember { mutableStateOf<Recording?>(null) }
    val cameraExecutor = remember { Executors.newSingleThreadExecutor() }
    DisposableEffect(Unit) { onDispose { cameraExecutor.shutdown() } }

    fun refreshLastItem() {
        scope.launch {
            lastItem = withContext(Dispatchers.IO) {
                MediaRepo.queryAll(context).firstOrNull()
            }
        }
    }
    LaunchedEffect(Unit) { refreshLastItem() }

    // Recording timer
    LaunchedEffect(isRecording) {
        if (isRecording) {
            recordSeconds = 0
            while (isRecording) {
                delay(1000)
                recordSeconds++
            }
        }
    }

    // Level sensor
    DisposableEffect(levelOn) {
        if (!levelOn) return@DisposableEffect onDispose { }
        val sensorManager =
            context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val accel = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val x = event.values[0]
                val y = event.values[1]
                levelRoll = Math.toDegrees(atan2(x.toDouble(), y.toDouble())).toFloat()
            }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
        }
        if (accel != null) {
            sensorManager.registerListener(listener, accel, SensorManager.SENSOR_DELAY_UI)
        }
        onDispose { sensorManager.unregisterListener(listener) }
    }

    // Which extension (Bokeh for PORTRAIT, Night for night toggle) to request.
    val extensionMode = when {
        mode == CamMode.PORTRAIT -> ExtensionMode.BOKEH
        nightOn -> ExtensionMode.NIGHT
        else -> ExtensionMode.NONE
    }

    // ---------- bind camera ----------
    DisposableEffect(lensFront, mode, extensionMode) {
        val providerFuture = ProcessCameraProvider.getInstance(context)
        providerFuture.addListener({
            val provider = providerFuture.get()
            val baseSelector = CameraSelector.Builder()
                .requireLensFacing(
                    if (lensFront) CameraSelector.LENS_FACING_FRONT
                    else CameraSelector.LENS_FACING_BACK
                )
                .build()

            val previewBuilder = Preview.Builder()
            val preview = previewBuilder.build().also {
                it.setSurfaceProvider(previewView.surfaceProvider)
            }

            val capture = ImageCapture.Builder()
                .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                .setFlashMode(flashMode)
                .build()

            val recorderBuilder = Recorder.Builder()
                .setQualitySelector(QualitySelector.from(Quality.HIGHEST))
            val videoBuilder = VideoCapture.Builder(recorderBuilder.build())
            if (mode == CamMode.SLOMO) {
                // Best effort: ask Camera2 for the highest AE FPS range the
                // hardware advertises (120/240 on flagships). Devices clamp
                // or ignore ranges they cannot deliver — never faked in UI.
                val fps = maxFpsRange(context, lensFront)
                if (fps != null && fps.upper >= 60) {
                    @Suppress("UNCHECKED_CAST")
                    Camera2Interop.Extender(videoBuilder as VideoCapture.Builder<Recorder>)
                        .setCaptureRequestOption(
                            CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, fps
                        )
                }
            }
            val video = videoBuilder.build()

            var selector = baseSelector
            if (extensionMode != ExtensionMode.NONE) {
                try {
                    val extensionsFuture =
                        ExtensionsManager.getInstanceAsync(context, provider)
                    val manager = extensionsFuture.get()
                    if (manager.isExtensionAvailable(baseSelector, extensionMode)) {
                        selector = manager.getExtensionEnabledCameraSelector(
                            baseSelector, extensionMode
                        )
                    } else if (mode == CamMode.PORTRAIT) {
                        notice = "Portrait effect is not supported on this device"
                    }
                } catch (e: Exception) {
                    // Extensions are optional; fall back to the plain selector.
                }
            }

            try {
                provider.unbindAll()
                val bound = provider.bindToLifecycle(
                    lifecycleOwner, selector, preview, capture, video
                )
                camera = bound
                imageCapture = capture
                videoCapture = video
                bound.cameraInfo.zoomState.value?.let {
                    minZoom = it.minZoomRatio
                    maxZoom = it.maxZoomRatio
                }
                bound.cameraControl.setZoomRatio(zoomRatio.coerceIn(minZoom, maxZoom))
            } catch (e: Exception) {
                notice = "Camera could not start on this device"
            }
        }, ContextCompat.getMainExecutor(context))
        onDispose { }
    }

    // Flash / torch applied without rebinding where possible
    LaunchedEffect(flashMode) { imageCapture?.flashMode = flashMode }
    LaunchedEffect(torchOn) { camera?.cameraControl?.enableTorch(torchOn) }
    LaunchedEffect(evOffset) {
        try {
            camera?.cameraControl?.setExposureCompensationIndex(evOffset)
        } catch (e: Exception) {
            // Exposure range differs per device; ignore out-of-range values.
        }
    }

    fun showNotice(text: String) {
        notice = text
        scope.launch { delay(2600); if (notice == text) notice = null }
    }

    // ---------- capture actions ----------

    fun insertProcessedPhoto(tempFile: File) {
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                var bitmap = BitmapUtils.loadBitmapFromFile(tempFile)
                if (bitmap == null) {
                    false
                } else {
                    if (lensFront && MetaStore.mirrorFront(context)) {
                        val m = android.graphics.Matrix().apply { preScale(-1f, 1f) }
                        bitmap = android.graphics.Bitmap.createBitmap(
                            bitmap, 0, 0, bitmap.width, bitmap.height, m, true
                        )
                    }
                    val ratio = when (ratioLabel) {
                        "16:9" -> 16f / 9f
                        "1:1" -> 1f
                        else -> 0f // 4:3 is the sensor-native guide; no crop
                    }
                    if (ratio > 0f) bitmap = BitmapUtils.centerCropToRatio(bitmap, ratio)
                    if (style != PhotoStyle.Standard) {
                        bitmap = BitmapUtils.applyMatrix(
                            bitmap, BitmapUtils.buildMatrix(style, com.umrani.camera.util.Adjustments())
                        )
                    }
                    val name = "IMG_" +
                        SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date()) + ".jpg"
                    val entry = MediaRepo.createPhotoEntry(context, name)
                    if (entry == null) {
                        false
                    } else {
                        val (uri, stream) = entry
                        val saved = stream.use {
                            bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 92, it)
                        }
                        MediaRepo.finishPhotoEntry(context, uri)
                        saved
                    }
                }
            }
            tempFile.delete()
            if (ok) {
                Haptics.shutter(context)
                refreshLastItem()
            } else {
                showNotice("Photo could not be saved")
            }
        }
    }

    fun recordLiveClip() {
        val vc = videoCapture ?: return
        val name = "IMG_" +
            SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date()) + "_live"
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, name)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Video.Media.RELATIVE_PATH, MediaRepo.RELATIVE_PATH)
            }
        }
        val options = MediaStoreOutputOptions
            .Builder(context.contentResolver, MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
            .setContentValues(values)
            .build()
        var pending = vc.output.prepareRecording(context, options)
        if (hasAudioPermission) pending = pending.withAudioEnabled()
        val rec = pending.start(ContextCompat.getMainExecutor(context)) { }
        scope.launch {
            delay(2500)
            try { rec.stop() } catch (e: Exception) { }
            refreshLastItem()
        }
    }

    fun takePhoto() {
        val capture = imageCapture ?: return
        Haptics.shutter(context)
        val tempFile = File(context.cacheDir, "capture_${System.currentTimeMillis()}.jpg")
        val options = ImageCapture.OutputFileOptions.Builder(tempFile).build()
        capture.takePicture(
            options,
            cameraExecutor,
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                    insertProcessedPhoto(tempFile)
                    if (liveOn) recordLiveClip()
                }

                override fun onError(exception: ImageCaptureException) {
                    tempFile.delete()
                    showNotice("Capture failed")
                }
            }
        )
    }

    fun startRecording(quickTake: Boolean) {
        val vc = videoCapture ?: return
        if (isRecording) return
        val name = (if (mode == CamMode.SLOMO) "SLO_" else "VID_") +
            SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, name)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Video.Media.RELATIVE_PATH, MediaRepo.RELATIVE_PATH)
            }
        }
        val options = MediaStoreOutputOptions
            .Builder(context.contentResolver, MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
            .setContentValues(values)
            .build()
        var pending = vc.output.prepareRecording(context, options)
        if (hasAudioPermission) pending = pending.withAudioEnabled()
        activeRecording = pending.start(ContextCompat.getMainExecutor(context)) { event ->
            if (event is VideoRecordEvent.Finalize) {
                isRecording = false
                activeRecording = null
                refreshLastItem()
            }
        }
        isRecording = true
        Haptics.record(context)
        if (quickTake) showNotice("QuickTake recording")
    }

    fun stopRecording() {
        try { activeRecording?.stop() } catch (e: Exception) { }
        activeRecording = null
        if (isRecording) {
            isRecording = false
            Haptics.record(context)
        }
    }

    fun shutterAction() {
        if (timerSec > 0 && mode != CamMode.VIDEO && mode != CamMode.SLOMO) {
            scope.launch {
                var t = timerSec
                while (t > 0) {
                    countdown = t
                    delay(1000)
                    t--
                }
                countdown = -1
                takePhoto()
            }
            return
        }
        when (mode) {
            CamMode.VIDEO, CamMode.SLOMO -> if (isRecording) stopRecording() else startRecording(false)
            CamMode.PANO -> onOpenPano()
            else -> takePhoto()
        }
    }

    // Volume keys act as a shutter while this screen is visible.
    DisposableEffect(Unit) {
        VolumeKeyBus.onVolumeKey = { shutterAction() }
        onDispose { VolumeKeyBus.onVolumeKey = null }
    }

    fun selectMode(newMode: CamMode) {
        if (newMode == CamMode.PANO) {
            onOpenPano()
            return
        }
        if (isRecording) stopRecording()
        mode = newMode
        Haptics.tick(context)
        if (MetaStore.preserveSettings(context)) MetaStore.setLastMode(context, newMode.name)
    }

    fun doFocus(x: Float, y: Float, lock: Boolean) {
        val cam = camera ?: return
        val point = previewView.meteringPointFactory.createPoint(x, y)
        val action = if (lock) {
            FocusMeteringAction.Builder(point, FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE)
                .disableAutoCancel()
                .build()
        } else {
            FocusMeteringAction.Builder(point, FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE)
                .setAutoCancelDuration(3, java.util.concurrent.TimeUnit.SECONDS)
                .build()
        }
        cam.cameraControl.startFocusAndMetering(action)
        focusLocked = lock
        showSunSlider = true
        if (lock) Haptics.lock(context)
    }

    // ---------- UI ----------
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            factory = { previewView },
            modifier = Modifier.fillMaxSize()
        )

        // Style tint: a light live colour wash approximating the selected
        // Photographic Style on the preview. The exact style matrix is baked
        // into the saved photo by insertProcessedPhoto().
        val tint = when (style) {
            PhotoStyle.Vibrant -> Color(0x18FF8800)
            PhotoStyle.Warm -> Color(0x22FF9900)
            PhotoStyle.Cool -> Color(0x220066FF)
            PhotoStyle.Mono -> Color(0x10000000)
            PhotoStyle.Standard -> Color.Transparent
        }
        if (tint != Color.Transparent) {
            Box(Modifier.fillMaxSize().background(tint))
        }

        // Gesture layer: tap = focus, long-press = AE/AF lock, pinch = zoom.
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(camera, minZoom, maxZoom) {
                    var downTime = 0L
                    var downPos = Offset.Zero
                    var longPressed = false
                    var pinchDist = 0f
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            val changes = event.changes
                            if (changes.size == 2) {
                                val d = hypot(
                                    (changes[0].position.x - changes[1].position.x).toDouble(),
                                    (changes[0].position.y - changes[1].position.y).toDouble()
                                ).toFloat()
                                if (pinchDist > 0f && d > 0f) {
                                    val factor = d / pinchDist
                                    zoomRatio = (zoomRatio * factor)
                                        .coerceIn(minZoom, maxZoom)
                                    camera?.cameraControl?.setZoomRatio(zoomRatio)
                                }
                                pinchDist = d
                                changes.forEach { it.consume() }
                            } else if (changes.size == 1) {
                                val change = changes[0]
                                if (change.pressed) {
                                    if (downTime == 0L) {
                                        downTime = System.currentTimeMillis()
                                        downPos = change.position
                                        longPressed = false
                                    } else if (!longPressed &&
                                        System.currentTimeMillis() - downTime > 600 &&
                                        (change.position - downPos).getDistance() < 40f
                                    ) {
                                        longPressed = true
                                        focusPoint = downPos
                                        doFocus(downPos.x, downPos.y, lock = true)
                                    }
                                } else {
                                    if (downTime != 0L && !longPressed &&
                                        (change.position - downPos).getDistance() < 40f
                                    ) {
                                        focusPoint = downPos
                                        focusLocked = false
                                        doFocus(downPos.x, downPos.y, lock = false)
                                    }
                                    downTime = 0L
                                    pinchDist = 0f
                                }
                            }
                        }
                    }
                }
        )

        // Grid overlay
        if (gridOn) {
            Canvas(Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val lineColor = Color.White.copy(alpha = 0.35f)
                for (i in 1..2) {
                    drawLine(lineColor, Offset(w * i / 3, 0f), Offset(w * i / 3, h), 1.5f)
                    drawLine(lineColor, Offset(0f, h * i / 3), Offset(w, h * i / 3), 1.5f)
                }
            }
        }

        // Ratio guide (16:9 / 1:1 crop guides; 4:3 is native)
        if (ratioLabel != "4:3") {
            Canvas(Modifier.fillMaxSize()) {
                val target = if (ratioLabel == "16:9") 16f / 9f else 1f
                val frameH = size.width / target
                val top = (size.height - frameH) / 2
                if (top > 0) {
                    drawRect(Color.Black.copy(alpha = 0.45f), Offset(0f, 0f),
                        androidx.compose.ui.geometry.Size(size.width, top))
                    drawRect(Color.Black.copy(alpha = 0.45f), Offset(0f, top + frameH),
                        androidx.compose.ui.geometry.Size(size.width, top))
                }
            }
        }

        // Level line
        if (levelOn) {
            Canvas(Modifier.fillMaxSize()) {
                val cx = size.width / 2
                val cy = size.height / 2
                val len = size.width * 0.28f
                val rad = Math.toRadians(levelRoll.toDouble())
                val dx = (kotlin.math.cos(rad) * len).toFloat()
                val dy = (kotlin.math.sin(rad) * len).toFloat()
                val col = if (kotlin.math.abs(levelRoll) < 2f) Color.Yellow else Color.White
                drawLine(col, Offset(cx - dx, cy - dy), Offset(cx + dx, cy + dy), 3f)
            }
        }

        // Yellow focus square + sun exposure slider
        focusPoint?.let { point ->
            val density = LocalDensity.current
            Box(
                Modifier
                    .offset {
                        IntOffset(
                            (point.x - with(density) { 36.dp.toPx() }).toInt(),
                            (point.y - with(density) { 36.dp.toPx() }).toInt()
                        )
                    }
                    .size(72.dp)
                    .border(1.5.dp, Color.Yellow)
            )
            if (showSunSlider) {
                Column(
                    modifier = Modifier
                        .offset {
                            IntOffset(
                                (point.x + with(density) { 44.dp.toPx() }).toInt(),
                                (point.y - with(density) { 70.dp.toPx() }).toInt()
                            )
                        }
                        .width(150.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(Icons.Filled.WbSunny, contentDescription = "Exposure",
                        tint = Color.Yellow, modifier = Modifier.size(18.dp))
                    val expState = camera?.cameraInfo?.exposureState
                    val minEv = expState?.exposureCompensationRange?.lower ?: -4
                    val maxEv = expState?.exposureCompensationRange?.upper ?: 4
                    Slider(
                        value = evOffset.toFloat(),
                        onValueChange = { evOffset = it.toInt() },
                        valueRange = minEv.toFloat()..maxEv.toFloat(),
                        steps = (maxEv - minEv - 1).coerceAtLeast(0),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        if (focusLocked) {
            Text(
                "AE/AF LOCK",
                color = Color.Black,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 64.dp)
                    .background(Color.Yellow, RoundedCornerShape(4.dp))
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            )
        }

        if (countdown > 0) {
            Text(
                countdown.toString(),
                color = Color.White,
                fontSize = 96.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.Center)
            )
        }

        notice?.let {
            Text(
                it,
                color = Color.White,
                fontSize = 13.sp,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 110.dp)
                    .background(Color.Black.copy(alpha = 0.65f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            )
        }

        // ---------- top bar (minimal, iPhone-style) ----------
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .padding(horizontal = 18.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = {
                flashMode = when (flashMode) {
                    ImageCapture.FLASH_MODE_OFF -> ImageCapture.FLASH_MODE_AUTO
                    ImageCapture.FLASH_MODE_AUTO -> ImageCapture.FLASH_MODE_ON
                    else -> ImageCapture.FLASH_MODE_OFF
                }
                Haptics.tick(context)
            }) {
                Icon(
                    when (flashMode) {
                        ImageCapture.FLASH_MODE_AUTO -> Icons.Filled.FlashAuto
                        ImageCapture.FLASH_MODE_ON -> Icons.Filled.FlashOn
                        else -> Icons.Filled.FlashOff
                    },
                    contentDescription = "Flash",
                    tint = if (flashMode == ImageCapture.FLASH_MODE_OFF) Color.White else Color.Yellow
                )
            }
            // Chevron: opens the hidden control strip
            IconButton(onClick = { showStrip = !showStrip }) {
                Icon(Icons.Filled.ExpandLess, contentDescription = "More controls",
                    tint = Color.White)
            }
            Text(
                if (liveOn) "LIVE" else "Live",
                color = if (liveOn) Color.Yellow else Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable {
                        liveOn = !liveOn
                        MetaStore.setLive(context, liveOn)
                        Haptics.tick(context)
                    }
                    .padding(8.dp)
            )
            IconButton(onClick = {
                timerSec = when (timerSec) { 0 -> 3; 3 -> 10; else -> 0 }
                Haptics.tick(context)
            }) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Filled.Timer, contentDescription = "Timer", tint = Color.White)
                    if (timerSec > 0) {
                        Text("${timerSec}s", color = Color.Yellow, fontSize = 10.sp)
                    }
                }
            }
            IconButton(onClick = onOpenSettings) {
                Icon(Icons.Filled.Settings, contentDescription = "Settings", tint = Color.White)
            }
        }

        if (isRecording) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 58.dp)
                    .background(Color.Red, RoundedCornerShape(6.dp))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    String.format("%02d:%02d", recordSeconds / 60, recordSeconds % 60),
                    color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold
                )
            }
        }

        // ---------- hidden swipe-up control strip ----------
        if (showStrip) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 168.dp)
                    .background(Color.Black.copy(alpha = 0.72f))
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    StripToggle("Night", nightOn) {
                        nightOn = !nightOn
                        Haptics.tick(context)
                    }
                    StripToggle("Live", liveOn) {
                        liveOn = !liveOn
                        MetaStore.setLive(context, liveOn)
                    }
                    StripToggle("Grid", gridOn) {
                        gridOn = !gridOn
                        MetaStore.setGrid(context, gridOn)
                    }
                    StripToggle("Level", levelOn) {
                        levelOn = !levelOn
                        MetaStore.setLevel(context, levelOn)
                    }
                    StripToggle("Torch", torchOn) { torchOn = !torchOn }
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    listOf("4:3", "1:1", "16:9").forEach { label ->
                        val ratioText = if (label == "1:1") "Square" else label
                        Text(
                            ratioText,
                            color = if (ratioLabel == label) Color.Yellow else Color.White,
                            fontSize = 13.sp,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { ratioLabel = label }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                    Text(
                        "Style: ${style.label}",
                        color = Color.White, fontSize = 13.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable {
                                val all = PhotoStyle.entries
                                style = all[(style.ordinal + 1) % all.size]
                                if (MetaStore.preserveSettings(context)) {
                                    MetaStore.setLastStyle(context, style.label)
                                }
                                Haptics.tick(context)
                            }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                    Text(
                        "PRO",
                        color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { onOpenPro() }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                    Text(
                        "DOC",
                        color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { onOpenDoc() }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("EV", color = Color.White, fontSize = 12.sp)
                    val expState = camera?.cameraInfo?.exposureState
                    val minEv = expState?.exposureCompensationRange?.lower ?: -4
                    val maxEv = expState?.exposureCompensationRange?.upper ?: 4
                    Slider(
                        value = evOffset.toFloat(),
                        onValueChange = { evOffset = it.toInt() },
                        valueRange = minEv.toFloat()..maxEv.toFloat(),
                        steps = (maxEv - minEv - 1).coerceAtLeast(0),
                        modifier = Modifier.weight(1f).padding(horizontal = 8.dp)
                    )
                    Text(evOffset.toString(), color = Color.White, fontSize = 12.sp)
                }
                // Filter row (Photographic Styles)
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    PhotoStyle.entries.forEach { s ->
                        Text(
                            s.label,
                            color = if (style == s) Color.Yellow else Color.White,
                            fontSize = 12.sp,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable {
                                    style = s
                                    if (MetaStore.preserveSettings(context)) {
                                        MetaStore.setLastStyle(context, s.label)
                                    }
                                }
                                .padding(horizontal = 6.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }

        // ---------- bottom area ----------
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .padding(bottom = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Zoom pills — only ratios inside the hardware zoom range
            Row(horizontalArrangement = Arrangement.Center) {
                listOf(0.5f, 1f, 2f, 3f).forEach { ratio ->
                    if (ratio in minZoom..maxZoom) {
                        val selected = kotlin.math.abs(zoomRatio - ratio) < 0.05f
                        Box(
                            Modifier
                                .padding(horizontal = 4.dp)
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.55f))
                                .clickable {
                                    zoomRatio = ratio
                                    camera?.cameraControl?.setZoomRatio(ratio)
                                    Haptics.tick(context)
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                if (ratio == ratio.toInt().toFloat()) "${ratio.toInt()}x" else "$ratio",
                                color = if (selected) Color.Yellow else Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            // Mode strip (selected centred & yellow, iPhone-style)
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                CamMode.entries.forEach { m ->
                    Text(
                        m.label,
                        color = if (mode == m) Color.Yellow else Color.White.copy(alpha = 0.75f),
                        fontSize = if (mode == m) 14.sp else 13.sp,
                        fontWeight = if (mode == m) FontWeight.Bold else FontWeight.Normal,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { selectMode(m) }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }

            Spacer(Modifier.height(8.dp))

            // Thumbnail · Shutter · Flip
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 36.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                            val item = lastItem
                            if (item != null) onOpenViewer(item.id) else onOpenGallery()
                        }
                ) {
                    val item = lastItem
                    if (item != null) {
                        MediaThumbnail(item, Modifier.fillMaxSize())
                    } else {
                        Icon(
                            Icons.Filled.PhotoLibrary,
                            contentDescription = "Gallery",
                            tint = Color.White,
                            modifier = Modifier.align(Alignment.Center)
                        )
                    }
                }

                // Shutter: tap = photo / record toggle.
                // Long-press in PHOTO = QuickTake video (release stops).
                Box(
                    Modifier
                        .size(76.dp)
                        .clip(CircleShape)
                        .border(4.dp, Color.White, CircleShape)
                        .pointerInput(mode) {
                            detectTapGestures(
                                onTap = { shutterAction() },
                                onLongPress = {
                                    if (mode == CamMode.PHOTO || mode == CamMode.PORTRAIT) {
                                        quickTakeActive = true
                                        startRecording(quickTake = true)
                                    }
                                },
                                onPress = {
                                    // QuickTake ends when the finger lifts.
                                    // (isRecording is deliberately NOT a
                                    // pointerInput key, so starting the
                                    // recording cannot restart this detector
                                    // mid-press and lose the release.)
                                    tryAwaitRelease()
                                    if (quickTakeActive) {
                                        quickTakeActive = false
                                        stopRecording()
                                    }
                                }
                            )
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        Modifier
                            .size(if (isRecording) 34.dp else 62.dp)
                            .clip(if (isRecording) RoundedCornerShape(8.dp) else CircleShape)
                            .background(
                                if (mode == CamMode.VIDEO || mode == CamMode.SLOMO || isRecording)
                                    Color.Red
                                else Color.White
                            )
                    )
                }

                IconButton(
                    onClick = {
                        if (isRecording) stopRecording()
                        lensFront = !lensFront
                        Haptics.tick(context)
                    },
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.45f))
                ) {
                    Icon(
                        Icons.Filled.Cameraswitch,
                        contentDescription = "Switch camera",
                        tint = Color.White
                    )
                }
            }
        }
    }
}

@Composable
private fun StripToggle(label: String, on: Boolean, onClick: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(
            label,
            color = if (on) Color.Yellow else Color.White,
            fontSize = 13.sp,
            fontWeight = if (on) FontWeight.Bold else FontWeight.Normal
        )
    }
}
