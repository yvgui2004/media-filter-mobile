package com.yvgui.mediafilter.data.process

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.FFmpegKitConfig
import com.arthenica.ffmpegkit.FFmpegSessionCompleteCallback
import com.arthenica.ffmpegkit.ReturnCode
import com.arthenica.ffmpegkit.Statistics
import com.arthenica.ffmpegkit.StatisticsCallback
import com.yvgui.mediafilter.domain.process.ProcessError
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/**
 * Media3 Transformer engine: decodes the input, re-encodes video to H.264 and audio to
 * AAC. Downscaling uses Presentation only when the source is actually larger, so a
 * 480p clip is never upscaled to 1080p.
 */
@UnstableApi
class Media3VideoEngine(private val context: Context) {

    suspend fun compress(
        input: Uri,
        output: File,
        targetHeight: Int?,
        onProgress: (Float) -> Unit,
    ) = withContext(Dispatchers.Main) {
        output.parentFile?.mkdirs()
        if (output.exists()) output.delete()
        suspendCancellableCoroutine { continuation ->
            val handler = Handler(Looper.getMainLooper())
            val progressHolder = ProgressHolder()
            val videoEffects: List<Effect> = if (targetHeight != null) {
                listOf(Presentation.createForHeight(targetHeight))
            } else {
                emptyList()
            }
            val edited = EditedMediaItem.Builder(MediaItem.fromUri(input))
                .setEffects(Effects(emptyList(), videoEffects))
                .build()
            val transformer = Transformer.Builder(context)
                .setVideoMimeType(MimeTypes.VIDEO_H264)
                .setAudioMimeType(MimeTypes.AUDIO_AAC)
                .addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                        handler.removeCallbacksAndMessages(null)
                        if (continuation.isActive) continuation.resume(Unit)
                    }

                    override fun onError(
                        composition: Composition,
                        exportResult: ExportResult,
                        exportException: ExportException,
                    ) {
                        handler.removeCallbacksAndMessages(null)
                        if (continuation.isActive) {
                            continuation.resumeWithException(exportException.toProcessException())
                        }
                    }
                })
                .build()

            val poll = object : Runnable {
                override fun run() {
                    if (!continuation.isActive) return
                    val state = transformer.getProgress(progressHolder)
                    if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
                        onProgress((progressHolder.progress / 100f).coerceIn(0f, 1f))
                    }
                    handler.postDelayed(this, 300L)
                }
            }
            handler.post(poll)

            continuation.invokeOnCancellation {
                handler.removeCallbacksAndMessages(null)
                // Transformer.cancel() must run on the application thread.
                handler.post { runCatching { transformer.cancel() } }
            }
            try {
                transformer.start(edited, output.absolutePath)
            } catch (e: Exception) {
                handler.removeCallbacksAndMessages(null)
                if (continuation.isActive) {
                    continuation.resumeWithException(
                        ProcessException(
                            ProcessError.EXPORT_FAILED,
                            "无法启动转码：${e.message ?: e::class.simpleName}",
                        ),
                    )
                }
            }
        }
    }

    private fun ExportException.toProcessException(): ProcessException {
        val code = when (errorCode) {
            ExportException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
            ExportException.ERROR_CODE_DECODER_INIT_FAILED,
            ExportException.ERROR_CODE_DECODING_FAILED,
            -> ProcessError.UNSUPPORTED_VIDEO_CODEC

            ExportException.ERROR_CODE_ENCODING_FORMAT_UNSUPPORTED,
            ExportException.ERROR_CODE_ENCODER_INIT_FAILED,
            ExportException.ERROR_CODE_ENCODING_FAILED,
            -> ProcessError.UNSUPPORTED_ENCODER

            ExportException.ERROR_CODE_IO_FILE_NOT_FOUND,
            ExportException.ERROR_CODE_IO_NO_PERMISSION,
            ExportException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE,
            -> ProcessError.INPUT_UNREADABLE

            else -> ProcessError.EXPORT_FAILED
        }
        val detail = cause?.message ?: getErrorCodeName()
        return ProcessException(code, "导出失败：$detail")
    }
}

/**
 * FFmpeg `-c copy` remux. FFmpegKit's free tier has no H.264 encoder and its native
 * library is arm64-only, so this engine is used only for stream copy and reports a
 * clear error on unsupported ABIs instead of falling back silently.
 */
class FFmpegRemuxEngine(private val context: Context) {

    suspend fun remux(
        input: Uri,
        output: File,
        hasAudio: Boolean,
        durationMs: Long,
        onProgress: (Float) -> Unit,
    ) {
        output.parentFile?.mkdirs()
        if (output.exists()) output.delete()
        withContext(Dispatchers.IO) {
            suspendCancellableCoroutine { continuation ->
                try {
                    val inputPath = FFmpegKitConfig.getSafParameterForRead(context, input)
                    val arguments = buildList {
                        add("-y")
                        add("-i")
                        add(inputPath)
                        add("-map")
                        add("0:v:0")
                        if (hasAudio) {
                            add("-map")
                            add("0:a:0")
                        }
                        add("-c")
                        add("copy")
                        add("-movflags")
                        add("+faststart")
                        add(output.absolutePath)
                    }
                    onProgress(0.05f)
                    val complete = FFmpegSessionCompleteCallback { session ->
                        if (!continuation.isActive) return@FFmpegSessionCompleteCallback
                        val returnCode = session.returnCode
                        if (ReturnCode.isSuccess(returnCode)) {
                            onProgress(1f)
                            continuation.resume(Unit)
                        } else {
                            val detail = session.failStackTrace
                                ?.lineSequence()
                                ?.lastOrNull { it.isNotBlank() }
                                ?: "FFmpeg 返回错误"
                            continuation.resumeWithException(
                                ProcessException(
                                    ProcessError.EXPORT_FAILED,
                                    "转封装失败：${detail.take(160)}",
                                ),
                            )
                        }
                    }
                    val statistics = StatisticsCallback { stats: Statistics ->
                        if (continuation.isActive && durationMs > 0) {
                            val fraction = (stats.time / durationMs.toDouble()).toFloat()
                            onProgress(fraction.coerceIn(0.05f, 0.98f))
                        }
                    }
                    val session = FFmpegKit.executeWithArgumentsAsync(
                        arguments.toTypedArray(),
                        complete,
                        null,
                        statistics,
                    )
                    continuation.invokeOnCancellation {
                        runCatching { FFmpegKit.cancel(session.sessionId) }
                    }
                } catch (e: Throwable) {
                    if (continuation.isActive) {
                        continuation.resumeWithException(
                            ProcessException(
                                ProcessError.FFMPEG_UNAVAILABLE,
                                "当前设备不支持 FFmpeg 转封装（${e.message ?: e::class.simpleName}）",
                            ),
                        )
                    }
                }
            }
        }
    }
}
