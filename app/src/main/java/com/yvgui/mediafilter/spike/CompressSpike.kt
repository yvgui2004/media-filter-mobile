package com.yvgui.mediafilter.spike

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.provider.OpenableColumns
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import java.io.File
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

/** Spike 0-3: does a plain Media3 MP4 -> MP4 transcode run on this device? */
@androidx.annotation.OptIn(UnstableApi::class)
object CompressSpike {

    /** Detailed result so routing tests can probe and chain the output file. */
    data class Outcome(
        val success: Boolean,
        val output: File?,
        val message: String,
    )

    suspend fun compress(context: Context, inputUri: Uri): String =
        transcode(context, inputUri).message

    suspend fun compressFile(context: Context, input: File): String =
        transcode(context, Uri.fromFile(input)).message

    suspend fun compressFileDetailed(context: Context, input: File): Outcome =
        transcode(context, Uri.fromFile(input))

    private suspend fun transcode(context: Context, inputUri: Uri): Outcome =
        suspendCancellableCoroutine { continuation ->
            val started = SystemClock.elapsedRealtime()
            val inputBytes = sizeOf(context, inputUri)
            val output = File(context.cacheDir, "spike_${System.currentTimeMillis()}.mp4")
            val mediaItem = MediaItem.Builder().setUri(inputUri).build()
            val editedMediaItem = EditedMediaItem.Builder(mediaItem)
                .setEffects(
                    Effects(
                        emptyList(),
                        listOf(Presentation.createForHeight(720)),
                    )
                )
                .build()

            lateinit var transformer: Transformer
            transformer = Transformer.Builder(context)
                .setVideoMimeType(MimeTypes.VIDEO_H264)
                .addListener(object : Transformer.Listener {
                    override fun onCompleted(
                        composition: Composition,
                        exportResult: ExportResult,
                    ) {
                        if (!continuation.isActive) return
                        val elapsed = SystemClock.elapsedRealtime() - started
                        val outputBytes = output.length()
                        val ratio = if (inputBytes > 0) outputBytes * 100 / inputBytes else 0
                        continuation.resume(
                            Outcome(
                                success = true,
                                output = output,
                                message = "完成：${sizeLabel(inputBytes)} → ${sizeLabel(outputBytes)}（${ratio}%），${elapsed} ms",
                            )
                        )
                    }

                    override fun onError(
                        composition: Composition,
                        exportResult: ExportResult,
                        exportException: ExportException,
                    ) {
                        if (continuation.isActive) {
                            continuation.resume(
                                Outcome(
                                    success = false,
                                    output = null,
                                    message = "失败：${exportException.message}",
                                )
                            )
                        }
                    }
                })
                .build()

            continuation.invokeOnCancellation { transformer.cancel() }

            try {
                transformer.start(editedMediaItem, output.absolutePath)
            } catch (error: Exception) {
                if (continuation.isActive) {
                    continuation.resume(
                        Outcome(
                            success = false,
                            output = null,
                            message = "启动失败：${error.message}",
                        )
                    )
                }
            }
        }

    private fun sizeOf(context: Context, uri: Uri): Long {
        if (uri.scheme == "file") {
            return uri.path?.let { File(it).length() } ?: 0L
        }
        return context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.SIZE),
            null,
            null,
            null,
        )?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getLong(0) else 0L
        } ?: 0L
    }

    private fun sizeLabel(bytes: Long): String =
        if (bytes < 1024 * 1024) "${bytes / 1024} KB"
        else "${bytes / 1024 / 1024} MB"
}
