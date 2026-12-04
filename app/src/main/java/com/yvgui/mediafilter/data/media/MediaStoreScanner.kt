package com.yvgui.mediafilter.data.media

import android.content.ContentUris
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import com.yvgui.mediafilter.data.db.MediaAssetEntity
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class ScanOutcome(
    val imageItems: List<MediaAssetEntity>?,
    val videoItems: List<MediaAssetEntity>?,
    val imageError: Throwable?,
    val videoError: Throwable?,
) {
    val items: List<MediaAssetEntity> get() = imageItems.orEmpty() + videoItems.orEmpty()
    val allFailed: Boolean get() = imageError != null && videoError != null
}

/**
 * Reads the user's photo/video library from MediaStore. Nothing leaves the device.
 * A failing collection does not discard the other one, so partial photo access still
 * produces a usable gallery.
 */
class MediaStoreScanner(private val context: Context) {

    suspend fun scan(): ScanOutcome = withContext(Dispatchers.IO) {
        val started = System.currentTimeMillis()
        val images = readCollection(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, isVideo = false)
        val videos = readCollection(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, isVideo = true)
        val items = images.items.orEmpty() + videos.items.orEmpty()
        Log.i(
            TAG,
            "MediaStore scan: images=${images.items?.size ?: -1} videos=${videos.items?.size ?: -1} " +
                "total=${items.size} elapsed=${System.currentTimeMillis() - started}ms",
        )
        ScanOutcome(images.items, videos.items, images.error, videos.error)
    }

    private fun readCollection(collection: Uri, isVideo: Boolean): CollectionResult {
        return try {
            CollectionResult(query(collection, isVideo), null)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to read ${if (isVideo) "video" else "image"} collection", e)
            CollectionResult(null, e)
        }
    }

    private fun query(collection: Uri, isVideo: Boolean): List<MediaAssetEntity> {
        val projection = buildList {
            add(MediaStore.MediaColumns._ID)
            add(MediaStore.MediaColumns.DISPLAY_NAME)
            add(MediaStore.MediaColumns.MIME_TYPE)
            add(MediaStore.MediaColumns.SIZE)
            add(MediaStore.MediaColumns.DATE_ADDED)
            add(MediaStore.MediaColumns.DATE_MODIFIED)
            add(MediaStore.MediaColumns.WIDTH)
            add(MediaStore.MediaColumns.HEIGHT)
            add(MediaStore.MediaColumns.BUCKET_ID)
            add(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
            add(if (isVideo) MediaStore.Video.Media.DATE_TAKEN else MediaStore.Images.Media.DATE_TAKEN)
            if (isVideo) add(MediaStore.Video.Media.DURATION)
            if (!isVideo) add(MediaStore.Images.Media.ORIENTATION)
            if (Build.VERSION.SDK_INT >= 29) {
                add(MediaStore.MediaColumns.RELATIVE_PATH)
                add(MediaStore.MediaColumns.IS_PENDING)
            }
            if (Build.VERSION.SDK_INT >= 30) {
                add(MediaStore.MediaColumns.IS_TRASHED)
            }
        }.toTypedArray()

        val selection = buildList {
            if (Build.VERSION.SDK_INT >= 29) {
                add("(${MediaStore.MediaColumns.IS_PENDING} IS NULL OR ${MediaStore.MediaColumns.IS_PENDING} = 0)")
            }
            if (Build.VERSION.SDK_INT >= 30) {
                add("(${MediaStore.MediaColumns.IS_TRASHED} IS NULL OR ${MediaStore.MediaColumns.IS_TRASHED} = 0)")
            }
        }.takeIf { it.isNotEmpty() }?.joinToString(" AND ")

        val items = ArrayList<MediaAssetEntity>()
        context.contentResolver.query(
            collection,
            projection,
            selection,
            null,
            "${MediaStore.MediaColumns.DATE_ADDED} DESC",
        )?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
            val nameCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
            val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)
            val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
            val dateAddedCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
            val dateModifiedCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_MODIFIED)
            val widthCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.WIDTH)
            val heightCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.HEIGHT)
            val bucketIdCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.BUCKET_ID)
            val bucketNameCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
            val dateTakenCol = cursor.getColumnIndexOrThrow(
                if (isVideo) MediaStore.Video.Media.DATE_TAKEN else MediaStore.Images.Media.DATE_TAKEN,
            )
            val durationCol = if (isVideo) cursor.getColumnIndex(MediaStore.Video.Media.DURATION) else -1
            val orientationCol = if (!isVideo) cursor.getColumnIndex(MediaStore.Images.Media.ORIENTATION) else -1
            val relativePathCol = if (Build.VERSION.SDK_INT >= 29) {
                cursor.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)
            } else {
                -1
            }

            while (cursor.moveToNext()) {
                val id = cursor.getLong(idCol)
                val displayName = cursor.getString(nameCol) ?: "未命名"
                val mime = cursor.getString(mimeCol).orEmpty()
                val size = cursor.getLong(sizeCol)
                val dateTaken = cursor.getLong(dateTakenCol)
                val dateAddedSec = cursor.getLong(dateAddedCol)
                val dateModifiedSec = cursor.getLong(dateModifiedCol)
                val width = cursor.getInt(widthCol).takeIf { it > 0 }
                val height = cursor.getInt(heightCol).takeIf { it > 0 }
                val relativePath = if (relativePathCol >= 0) cursor.getStringOrNull(relativePathCol) else null
                val dateTakenMs = when {
                    dateTaken > 0 -> dateTaken
                    dateAddedSec > 0 -> dateAddedSec * 1000L
                    dateModifiedSec > 0 -> dateModifiedSec * 1000L
                    else -> 0L
                }
                items += MediaAssetEntity(
                    id = id,
                    uri = ContentUris.withAppendedId(collection, id).toString(),
                    mediaType = if (isVideo) 2 else 1,
                    displayName = displayName,
                    mime = mime,
                    sizeBytes = size,
                    durationMs = if (durationCol >= 0) cursor.getLong(durationCol).takeIf { it > 0 } else null,
                    width = width,
                    height = height,
                    dateTakenMs = dateTakenMs,
                    dateAddedMs = dateAddedSec * 1000L,
                    dateModifiedMs = dateModifiedSec * 1000L,
                    bucketId = cursor.getLongOrNull(bucketIdCol),
                    bucketName = cursor.getStringOrNull(bucketNameCol),
                    relativePath = relativePath,
                    isScreenshot = MediaClassifier.isScreenshot(displayName, relativePath),
                    isScreenRecording = MediaClassifier.isScreenRecording(displayName, relativePath),
                    orientation = if (orientationCol >= 0) cursor.getInt(orientationCol) else 0,
                )
            }
        }
        return items
    }

    private data class CollectionResult(
        val items: List<MediaAssetEntity>?,
        val error: Throwable?,
    )

    private companion object {
        const val TAG = "MediaStoreScanner"
    }
}

private fun Cursor.getStringOrNull(columnIndex: Int): String? =
    if (columnIndex >= 0 && !isNull(columnIndex)) getString(columnIndex) else null

private fun Cursor.getLongOrNull(columnIndex: Int): Long? =
    if (columnIndex >= 0 && !isNull(columnIndex)) getLong(columnIndex) else null

private object MediaClassifier {

    private val screenshotTokens = listOf(
        "screenshot", "screen_shot", "screen-shot", "screenshots", "截屏", "截图",
    )
    private val screenRecordingTokens = listOf(
        "screen recording", "screen_record", "screen-record", "screenrecord", "录屏",
    )

    fun isScreenshot(name: String, relativePath: String?): Boolean {
        val haystack = "${relativePath.orEmpty()}/$name".lowercase(Locale.ROOT)
        return screenshotTokens.any { haystack.contains(it) }
    }

    fun isScreenRecording(name: String, relativePath: String?): Boolean {
        val haystack = "${relativePath.orEmpty()}/$name".lowercase(Locale.ROOT)
        return screenRecordingTokens.any { haystack.contains(it) }
    }
}
