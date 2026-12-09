package com.umrani.camera.data

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import java.io.OutputStream

/** One photo or video captured by this app (stored under Pictures/Camera). */
data class MediaItem(
    val id: Long,
    val uri: Uri,
    val name: String,
    val dateTakenMillis: Long,
    val sizeBytes: Long,
    val isVideo: Boolean,
    val durationMillis: Long,
    val width: Int,
    val height: Int,
    val mimeType: String
)

/**
 * MediaStore access for this app's own captures. Captures are written with
 * RELATIVE_PATH = Pictures/Camera, so on API 29+ no storage permission is
 * needed to write or read our own media.
 */
object MediaRepo {

    const val RELATIVE_PATH = "Pictures/Camera"

    fun queryAll(context: Context): List<MediaItem> {
        val items = mutableListOf<MediaItem>()
        val collection = MediaStore.Files.getContentUri("external")
        val projection = arrayOf(
            MediaStore.Files.FileColumns._ID,
            MediaStore.Files.FileColumns.DISPLAY_NAME,
            MediaStore.Files.FileColumns.DATE_TAKEN,
            MediaStore.Files.FileColumns.DATE_ADDED,
            MediaStore.Files.FileColumns.SIZE,
            MediaStore.Files.FileColumns.MEDIA_TYPE,
            MediaStore.Files.FileColumns.MIME_TYPE,
            MediaStore.Files.FileColumns.WIDTH,
            MediaStore.Files.FileColumns.HEIGHT,
            MediaStore.Files.FileColumns.DURATION,
            MediaStore.Files.FileColumns.RELATIVE_PATH
        )
        val selection = "${MediaStore.Files.FileColumns.RELATIVE_PATH} LIKE ? AND " +
            "(${MediaStore.Files.FileColumns.MEDIA_TYPE} = ? OR " +
            "${MediaStore.Files.FileColumns.MEDIA_TYPE} = ?)"
        val args = arrayOf(
            "$RELATIVE_PATH%",
            MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE.toString(),
            MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO.toString()
        )
        val sort = "${MediaStore.Files.FileColumns.DATE_ADDED} DESC"
        context.contentResolver.query(collection, projection, selection, args, sort)?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID)
            val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DISPLAY_NAME)
            val takenCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.DATE_TAKEN)
            val addedCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.DATE_ADDED)
            val sizeCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.SIZE)
            val typeCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.MEDIA_TYPE)
            val mimeCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.MIME_TYPE)
            val wCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.WIDTH)
            val hCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.HEIGHT)
            val durCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.DURATION)
            while (cursor.moveToNext()) {
                val id = cursor.getLong(idCol)
                val isVideo =
                    cursor.getInt(typeCol) == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO
                val taken = if (takenCol >= 0) cursor.getLong(takenCol) else 0L
                val added = if (addedCol >= 0) cursor.getLong(addedCol) * 1000L else 0L
                items.add(
                    MediaItem(
                        id = id,
                        uri = ContentUris.withAppendedId(collection, id),
                        name = cursor.getString(nameCol) ?: "media_$id",
                        dateTakenMillis = if (taken > 0) taken else added,
                        sizeBytes = if (sizeCol >= 0) cursor.getLong(sizeCol) else 0L,
                        isVideo = isVideo,
                        durationMillis = if (durCol >= 0) cursor.getLong(durCol) else 0L,
                        width = if (wCol >= 0) cursor.getInt(wCol) else 0,
                        height = if (hCol >= 0) cursor.getInt(hCol) else 0,
                        mimeType = if (mimeCol >= 0) cursor.getString(mimeCol) ?: "" else ""
                    )
                )
            }
        }
        return items
    }

    fun findById(context: Context, id: Long): MediaItem? =
        queryAll(context).firstOrNull { it.id == id }

    /** Permanently delete a media item. Works for media this app created. */
    fun deletePermanently(context: Context, item: MediaItem): Boolean {
        return try {
            context.contentResolver.delete(item.uri, null, null) > 0
        } catch (e: Exception) {
            false
        }
    }

    /** Create a pending MediaStore entry for a photo and open its stream. */
    fun createPhotoEntry(context: Context, displayName: String): Pair<Uri, OutputStream>? {
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, RELATIVE_PATH)
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val uri = context.contentResolver.insert(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values
        ) ?: return null
        val stream = context.contentResolver.openOutputStream(uri) ?: return null
        return uri to stream
    }

    fun finishPhotoEntry(context: Context, uri: Uri) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.IS_PENDING, 0)
            }
            try {
                context.contentResolver.update(uri, values, null, null)
            } catch (e: Exception) {
                // Entry already finalised by the system; nothing to do.
            }
        }
    }

    /** Create a MediaStore entry for a PDF (used by Document Scan). */
    fun createPdfEntry(context: Context, displayName: String): Pair<Uri, OutputStream>? {
        val values = ContentValues().apply {
            put(MediaStore.Files.FileColumns.DISPLAY_NAME, displayName)
            put(MediaStore.Files.FileColumns.MIME_TYPE, "application/pdf")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Files.FileColumns.RELATIVE_PATH, "Documents/Camera")
                put(MediaStore.Files.FileColumns.IS_PENDING, 1)
            }
        }
        val collection = MediaStore.Files.getContentUri("external")
        val uri = context.contentResolver.insert(collection, values) ?: return null
        val stream = context.contentResolver.openOutputStream(uri) ?: return null
        return uri to stream
    }

    fun finishEntry(context: Context, uri: Uri) = finishPhotoEntry(context, uri)
}
