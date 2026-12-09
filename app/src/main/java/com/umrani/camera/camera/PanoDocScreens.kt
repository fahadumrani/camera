package com.umrani.camera.camera

import android.graphics.pdf.PdfDocument
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Shared minimal preview + still capture used by Panorama and Document. */
@Composable
private fun SimpleCameraPreview(
    overlay: @Composable () -> Unit,
    captureRef: (ImageCapture?) -> Unit,
    executor: java.util.concurrent.ExecutorService
) {
    val context = LocalContext.current
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val previewView = remember {
        PreviewView(context).apply { scaleType = PreviewView.ScaleType.FILL_CENTER }
    }
    DisposableEffect(Unit) {
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            val provider = future.get()
            val preview = Preview.Builder().build().also {
                it.setSurfaceProvider(previewView.surfaceProvider)
            }
            val capture = ImageCapture.Builder()
                .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                .build()
            try {
                provider.unbindAll()
                provider.bindToLifecycle(
                    lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, capture
                )
                captureRef(capture)
            } catch (e: Exception) {
                captureRef(null)
            }
        }, ContextCompat.getMainExecutor(context))
        onDispose { }
    }
    Box(Modifier.fillMaxSize()) {
        AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
        overlay()
    }
}

/**
 * Panorama Guide screen: an on-screen guide (centre line, sweep arrow and
 * frame brackets) with a normal capture. v1 does guided capture only —
 * automatic stitching is not claimed.
 */
@Composable
fun PanoramaScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val executor = remember { Executors.newSingleThreadExecutor() }
    DisposableEffect(Unit) { onDispose { executor.shutdown() } }
    var capture by remember { mutableStateOf<ImageCapture?>(null) }
    var status by remember { mutableStateOf("Move slowly from left to right") }

    Column(Modifier.fillMaxSize().background(Color.Black)) {
        SubTopBar("Panorama Guide", onBack)
        Box(Modifier.weight(1f)) {
            SimpleCameraPreview(
                overlay = {
                    Canvas(Modifier.fillMaxSize()) {
                        val midY = size.height / 2
                        drawLine(
                            Color.Yellow, Offset(0f, midY), Offset(size.width, midY), 2.5f
                        )
                        // Sweep arrow
                        val arrowY = midY - 90f
                        drawLine(
                            Color.Yellow, Offset(size.width * 0.2f, arrowY),
                            Offset(size.width * 0.8f, arrowY), 5f
                        )
                        drawLine(
                            Color.Yellow, Offset(size.width * 0.8f, arrowY),
                            Offset(size.width * 0.74f, arrowY - 18f), 5f
                        )
                        drawLine(
                            Color.Yellow, Offset(size.width * 0.8f, arrowY),
                            Offset(size.width * 0.74f, arrowY + 18f), 5f
                        )
                        // Frame bracket
                        drawRect(
                            Color.White.copy(alpha = 0.7f),
                            Offset(size.width * 0.08f, size.height * 0.18f),
                            Size(size.width * 0.84f, size.height * 0.64f),
                            style = Stroke(width = 2.5f)
                        )
                    }
                },
                captureRef = { capture = it },
                executor = executor
            )
            Text(
                status,
                color = Color.White, fontSize = 13.sp,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 14.dp)
                    .background(Color.Black.copy(alpha = 0.6f))
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            )
        }
        Box(
            Modifier.fillMaxWidth().padding(18.dp),
            contentAlignment = Alignment.Center
        ) {
            Button(
                onClick = {
                    val cap = capture ?: return@Button
                    Haptics.shutter(context)
                    val temp = File(context.cacheDir, "pano_${System.currentTimeMillis()}.jpg")
                    cap.takePicture(
                        ImageCapture.OutputFileOptions.Builder(temp).build(),
                        executor,
                        object : ImageCapture.OnImageSavedCallback {
                            override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                                scope.launch {
                                    val ok = withContext(Dispatchers.IO) {
                                        val entry = MediaRepo.createPhotoEntry(
                                            context,
                                            "PANO_" + SimpleDateFormat(
                                                "yyyyMMdd_HHmmss", Locale.US
                                            ).format(Date()) + ".jpg"
                                        )
                                        if (entry == null) false else {
                                            val (uri, stream) = entry
                                            val saved = try {
                                                temp.inputStream().use { i ->
                                                    stream.use { o -> i.copyTo(o) }
                                                }
                                                true
                                            } catch (e: Exception) {
                                                false
                                            }
                                            MediaRepo.finishPhotoEntry(context, uri)
                                            saved
                                        }
                                    }
                                    temp.delete()
                                    status = if (ok) {
                                        "Saved (guided capture — stitching is not in v1)"
                                    } else {
                                        "Save failed"
                                    }
                                }
                            }

                            override fun onError(exception: ImageCaptureException) {
                                temp.delete()
                                status = "Capture failed"
                            }
                        }
                    )
                },
                modifier = Modifier.size(70.dp).clip(CircleShape)
            ) { Text("●", fontSize = 22.sp) }
        }
    }
}

/**
 * Document Scan screen: edge-guide overlay, capture, then
 *  - on-device OCR (ML Kit Text Recognition, bundled model, offline), and
 *  - a real PDF export of the scan via Android's PdfDocument, saved to
 *    Documents/Camera in MediaStore.
 */
@Composable
fun DocumentScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val executor = remember { Executors.newSingleThreadExecutor() }
    DisposableEffect(Unit) { onDispose { executor.shutdown() } }
    var capture by remember { mutableStateOf<ImageCapture?>(null) }
    var status by remember { mutableStateOf("Fit the document inside the frame") }
    var ocrText by remember { mutableStateOf("") }
    var lastTemp by remember { mutableStateOf<File?>(null) }

    Column(Modifier.fillMaxSize().background(Color.Black)) {
        SubTopBar("Document Scan", onBack)
        Box(Modifier.height(380.dp)) {
            SimpleCameraPreview(
                overlay = {
                    Canvas(Modifier.fillMaxSize()) {
                        drawRect(
                            Color.Yellow,
                            Offset(size.width * 0.08f, size.height * 0.1f),
                            Size(size.width * 0.84f, size.height * 0.8f),
                            style = Stroke(width = 3.5f)
                        )
                    }
                },
                captureRef = { capture = it },
                executor = executor
            )
        }
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
        ) {
            Text(status, color = Color.White, fontSize = 13.sp)
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = {
                    val cap = capture ?: return@Button
                    Haptics.shutter(context)
                    val temp = File(context.cacheDir, "doc_${System.currentTimeMillis()}.jpg")
                    cap.takePicture(
                        ImageCapture.OutputFileOptions.Builder(temp).build(),
                        executor,
                        object : ImageCapture.OnImageSavedCallback {
                            override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                                lastTemp = temp
                                status = "Scanned. Running on-device text recognition…"
                                val bitmap = BitmapUtils.loadBitmapFromFile(temp, 1600)
                                if (bitmap == null) {
                                    status = "Scan saved could not be read"
                                    return
                                }
                                // Save the scan itself as a photo too
                                scope.launch {
                                    withContext(Dispatchers.IO) {
                                        val entry = MediaRepo.createPhotoEntry(
                                            context,
                                            "DOC_" + SimpleDateFormat(
                                                "yyyyMMdd_HHmmss", Locale.US
                                            ).format(Date()) + ".jpg"
                                        )
                                        if (entry != null) {
                                            val (uri, stream) = entry
                                            try {
                                                temp.inputStream().use { i ->
                                                    stream.use { o -> i.copyTo(o) }
                                                }
                                            } catch (e: Exception) { }
                                            MediaRepo.finishPhotoEntry(context, uri)
                                        }
                                    }
                                }
                                try {
                                    val recognizer = TextRecognition.getClient(
                                        TextRecognizerOptions.DEFAULT_OPTIONS
                                    )
                                    val image = InputImage.fromBitmap(bitmap, 0)
                                    recognizer.process(image)
                                        .addOnSuccessListener { result ->
                                            ocrText = result.text
                                            status = if (result.text.isBlank()) {
                                                "Scan saved. No text was found in it."
                                            } else {
                                                "Scan saved. Text found (on-device OCR):"
                                            }
                                        }
                                        .addOnFailureListener {
                                            status =
                                                "Scan saved. OCR is not available on this device."
                                        }
                                } catch (e: Exception) {
                                    status = "Scan saved. OCR is not available on this device."
                                }
                            }

                            override fun onError(exception: ImageCaptureException) {
                                status = "Capture failed"
                            }
                        }
                    )
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Scan document") }

            Spacer(Modifier.height(8.dp))
            Button(
                onClick = {
                    val temp = lastTemp
                    if (temp == null) {
                        status = "Scan a document first"
                        return@Button
                    }
                    scope.launch {
                        val ok = withContext(Dispatchers.IO) {
                            val bitmap = BitmapUtils.loadBitmapFromFile(temp, 1600)
                            if (bitmap == null) {
                                false
                            } else {
                                val entry = MediaRepo.createPdfEntry(
                                    context,
                                    "DOC_" + SimpleDateFormat(
                                        "yyyyMMdd_HHmmss", Locale.US
                                    ).format(Date()) + ".pdf"
                                )
                                if (entry == null) {
                                    false
                                } else {
                                    val (uri, stream) = entry
                                    val doc = PdfDocument()
                                    val pageInfo = PdfDocument.PageInfo
                                        .Builder(bitmap.width, bitmap.height, 1)
                                        .create()
                                    val page = doc.startPage(pageInfo)
                                    page.canvas.drawBitmap(bitmap, 0f, 0f, null)
                                    doc.finishPage(page)
                                    val written = try {
                                        stream.use { doc.writeTo(it) }
                                        true
                                    } catch (e: Exception) {
                                        false
                                    }
                                    doc.close()
                                    MediaRepo.finishEntry(context, uri)
                                    written
                                }
                            }
                        }
                        status = if (ok) {
                            "PDF saved to Documents/Camera"
                        } else {
                            "PDF could not be saved"
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Save scan as PDF") }

            if (ocrText.isNotBlank()) {
                Spacer(Modifier.height(12.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .border(1.dp, Color.DarkGray)
                        .padding(10.dp)
                ) {
                    Text(ocrText, color = Color.White, fontSize = 13.sp)
                }
            }
        }
    }
}
