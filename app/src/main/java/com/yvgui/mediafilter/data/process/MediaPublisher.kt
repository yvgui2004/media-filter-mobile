package com.yvgui.mediafilter.data.process

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/**
 * Publishes validated products into the shared gallery. Exports are written to the app
 * cache first; only a product that passed validation is copied into MediaStore. On
 * Android 10+ the entry stays IS_PENDING until the copy finishes, so half-written files
 * never appear to other apps.
 */
class MediaPublisher(private val context: Context) {

    suspend fun publishVideo(file: File, displayName: String, mimeType: String): Uri? =
        publish(
            file = file,
            displayName = displayName,
            mimeType = mimeType,
            collection = MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            relativeDir = "${Environment.DIRECTORY_MOVIES}/MediaFilter",
            isVideo = true,
        )

    suspend fun publishImage(file: File, displayName: String, mimeType: String): Uri? =
        publish(
            file = file,
            displayName = displayName,
            mimeType = mimeType,
            collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            relativeDir = "${Environment.DIRECTORY_PICTURES}/MediaFilter",
            isVideo = false,
        )

    private suspend fun publish(
        file: File,
        displayName: String,
        mimeType: String,
        collection: Uri,
        relativeDir: String,
        isVideo: Boolean,
    ): Uri? = withContext(NonCancellable + Dispatchers.IO) {
        // Runs to completion even if the task is paused mid-copy: abandoning the copy
        // would leave a half-written MediaStore entry (or an orphaned product) behind.
        // Callers account for the result in a NonCancellable transaction and then
        // re-check cancellation.
        if (!file.exists() || file.length() <= 0) return@withContext null
        val resolver = context.contentResolver
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
                put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                put(MediaStore.MediaColumns.RELATIVE_PATH, relativeDir)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = runCatching { resolver.insert(collection, values) }.getOrNull()
                ?: return@withContext null
            try {
                resolver.openOutputStream(uri, "w")?.use { output ->
                    file.inputStream().use { input -> input.copyTo(output) }
                } ?: error("openOutputStream returned null")
                val done = ContentValues().apply {
                    put(MediaStore.MediaColumns.IS_PENDING, 0)
                }
                resolver.update(uri, done, null, null)
                uri
            } catch (e: Exception) {
                runCatching { resolver.delete(uri, null, null) }
                null
            }
        } else {
            // Legacy path: MediaStore needs a real file path before the scan.
            @Suppress("DEPRECATION")
            val directory = File(
                Environment.getExternalStoragePublicDirectory(
                    if (isVideo) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_PICTURES,
                ),
                "MediaFilter",
            ).apply { mkdirs() }
            val destination = uniqueFile(directory, displayName)
            runCatching {
                file.copyTo(destination, overwrite = false)
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
                    put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                    put(MediaStore.MediaColumns.DATA, destination.absolutePath)
                }
                resolver.insert(collection, values)
            }.getOrNull()
        }
    }

    private fun uniqueFile(directory: File, name: String): File {
        var candidate = File(directory, name)
        if (!candidate.exists()) return candidate
        val base = name.substringBeforeLast('.', name)
        val extension = name.substringAfterLast('.', "")
        var index = 1
        while (candidate.exists()) {
            val suffix = " ($index)"
            val next = if (extension.isEmpty()) "$base$suffix" else "$base$suffix.$extension"
            candidate = File(directory, next)
            index++
        }
        return candidate
    }
}
