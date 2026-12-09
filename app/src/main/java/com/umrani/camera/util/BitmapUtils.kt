package com.umrani.camera.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.min

/** Photographic Styles supported by the camera + editor. */
enum class PhotoStyle(val label: String) {
    Standard("Standard"),
    Vibrant("Vibrant"),
    Warm("Warm"),
    Cool("Cool"),
    Mono("Mono");

    companion object {
        fun fromLabel(label: String): PhotoStyle =
            entries.firstOrNull { it.label == label } ?: Standard
    }
}

/** Adjustment values shared by capture processing and the photo editor. */
data class Adjustments(
    val exposure: Float = 0f,     // -1..1
    val contrast: Float = 0f,     // -1..1
    val saturation: Float = 0f,   // -1..1
    val warmth: Float = 0f,       // -1..1
    val sharpness: Float = 0f     // 0..1 (approximation: extra contrast + saturation)
)

object BitmapUtils {

    fun loadBitmap(context: Context, uri: Uri, maxDim: Int = 2048): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, bounds)
            }
            var sample = 1
            val largest = max(bounds.outWidth, bounds.outHeight)
            while (largest / sample > maxDim) sample *= 2
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, opts)
            }
        } catch (e: Exception) {
            null
        }
    }

    fun loadBitmapFromFile(file: File, maxDim: Int = 3000): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            var sample = 1
            val largest = max(bounds.outWidth, bounds.outHeight)
            while (largest / sample > maxDim) sample *= 2
            BitmapFactory.decodeFile(
                file.absolutePath,
                BitmapFactory.Options().apply { inSampleSize = sample }
            )
        } catch (e: Exception) {
            null
        }
    }

    /** Build one ColorMatrix from style + manual adjustments. */
    fun buildMatrix(style: PhotoStyle, adj: Adjustments, styleIntensity: Float = 1f): ColorMatrix {
        val m = ColorMatrix()

        // Saturation (style base + manual)
        val styleSat = when (style) {
            PhotoStyle.Vibrant -> 0.35f
            PhotoStyle.Mono -> -1f
            else -> 0f
        }
        val sat = 1f + (styleSat + adj.saturation + adj.sharpness * 0.15f) * styleIntensity
        val satMatrix = ColorMatrix().apply { setSaturation(sat.coerceAtLeast(0f)) }
        m.postConcat(satMatrix)

        // Warmth: shift red/blue balance
        val styleWarm = when (style) {
            PhotoStyle.Warm -> 0.12f
            PhotoStyle.Cool -> -0.12f
            else -> 0f
        }
        val warm = (styleWarm + adj.warmth) * styleIntensity
        val warmMatrix = ColorMatrix(
            floatArrayOf(
                1f + warm, 0f, 0f, 0f, 0f,
                0f, 1f, 0f, 0f, 0f,
                0f, 0f, 1f - warm, 0f, 0f,
                0f, 0f, 0f, 1f, 0f
            )
        )
        m.postConcat(warmMatrix)

        // Exposure (scale) + contrast (scale around 128)
        val styleExp = when (style) {
            PhotoStyle.Vibrant -> 0.03f
            else -> 0f
        }
        val expScale = 1f + (adj.exposure + styleExp * styleIntensity)
        val contrastScale = 1f + adj.contrast + adj.sharpness * 0.2f
        val scale = expScale * contrastScale
        val offset = 128f * (1f - contrastScale) * expScale
        val ecMatrix = ColorMatrix(
            floatArrayOf(
                scale, 0f, 0f, 0f, offset,
                0f, scale, 0f, 0f, offset,
                0f, 0f, scale, 0f, offset,
                0f, 0f, 0f, 1f, 0f
            )
        )
        m.postConcat(ecMatrix)
        return m
    }

    fun applyMatrix(source: Bitmap, matrix: ColorMatrix): Bitmap {
        val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint().apply { colorFilter = ColorMatrixColorFilter(matrix) }
        canvas.drawBitmap(source, 0f, 0f, paint)
        return out
    }

    fun rotate(source: Bitmap, degrees: Float): Bitmap {
        if (degrees % 360f == 0f) return source
        val matrix = Matrix().apply { postRotate(degrees) }
        return Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
    }

    /** Center-crop to an aspect ratio (w/h). ratio <= 0 means "free" (no crop). */
    fun centerCropToRatio(source: Bitmap, ratio: Float): Bitmap {
        if (ratio <= 0f) return source
        val srcRatio = source.width.toFloat() / source.height.toFloat()
        if (kotlin.math.abs(srcRatio - ratio) < 0.01f) return source
        return if (srcRatio > ratio) {
            val w = (source.height * ratio).toInt()
            val x = (source.width - w) / 2
            Bitmap.createBitmap(source, x, 0, w, source.height)
        } else {
            val h = (source.width / ratio).toInt()
            val y = (source.height - h) / 2
            Bitmap.createBitmap(source, 0, y, source.width, h)
        }
    }

    /**
     * Best-effort blur used for the Portrait blur-depth slider in the editor:
     * repeated downscale/upscale passes approximate a gaussian blur honestly
     * on any device (no RenderScript, which is deprecated).
     */
    fun blur(source: Bitmap, strength: Float): Bitmap {
        if (strength <= 0.01f) return source
        val factor = min(32, max(2, (strength * 24).toInt()))
        val small = Bitmap.createScaledBitmap(
            source, max(1, source.width / factor), max(1, source.height / factor), true
        )
        var result = Bitmap.createScaledBitmap(small, source.width, source.height, true)
        // A second pass softens the upscale steps.
        val small2 = Bitmap.createScaledBitmap(
            result, max(1, source.width / 8), max(1, source.height / 8), true
        )
        result = Bitmap.createScaledBitmap(small2, source.width, source.height, true)
        return result
    }

    fun saveJpegToFile(bitmap: Bitmap, file: File, quality: Int = 92): Boolean {
        return try {
            FileOutputStream(file).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
            }
            true
        } catch (e: Exception) {
            false
        }
    }
}
