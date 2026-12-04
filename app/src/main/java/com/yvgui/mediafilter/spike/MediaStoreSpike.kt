package com.yvgui.mediafilter.spike

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.provider.MediaStore
import android.content.ContentUris

/** Minimal MediaStore probes used by the Sprint 0 harness. */
object MediaStoreSpike {

    data class Stats(val images: Int, val videos: Int, val queryMs: Long)
    data class ImageItem(val uri: Uri, val name: String)

    fun stats(context: Context): Stats {
        val started = SystemClock.elapsedRealtime()
        val images = count(context, MediaStore.Images.Media.EXTERNAL_CONTENT_URI)
        val videos = count(context, MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
        return Stats(images, videos, SystemClock.elapsedRealtime() - started)
    }

    fun firstImages(context: Context, limit: Int): List<ImageItem> {
        val out = ArrayList<ImageItem>(limit)
        val projection = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
        )
        context.contentResolver.query(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            projection,
            null,
            null,
            "${MediaStore.MediaColumns.DATE_ADDED} DESC",
        )?.use { cursor ->
            val idColumn = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
            val nameColumn = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
            while (cursor.moveToNext() && out.size < limit) {
                out += ImageItem(
                    ContentUris.withAppendedId(
                        MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                        cursor.getLong(idColumn),
                    ),
                    cursor.getString(nameColumn) ?: "?",
                )
            }
        }
        return out
    }

    fun firstVideos(context: Context, limit: Int): List<Uri> {
        val out = ArrayList<Uri>(limit)
        context.contentResolver.query(
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            arrayOf(MediaStore.MediaColumns._ID),
            null,
            null,
            "${MediaStore.MediaColumns.DATE_ADDED} DESC",
        )?.use { cursor ->
            val idColumn = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
            while (cursor.moveToNext() && out.size < limit) {
                out += ContentUris.withAppendedId(
                    MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                    cursor.getLong(idColumn),
                )
            }
        }
        return out
    }

    private fun count(context: Context, uri: Uri): Int =
        context.contentResolver.query(
            uri,
            arrayOf(MediaStore.MediaColumns._ID),
            null,
            null,
            null,
        )?.use { it.count } ?: 0
}
