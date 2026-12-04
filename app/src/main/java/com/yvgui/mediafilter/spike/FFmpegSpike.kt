package com.yvgui.mediafilter.spike

import android.content.Context
import android.os.SystemClock
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.ReturnCode
import java.io.File

/**
 * Spike 0-4: MOV -> MP4 through the maintained FFmpegKitNext AAR.
 *
 * 1. Stream-copy remux (works without any H.264 encoder).
 * 2. Probe the build for an H.264 encoder and, when present, re-encode 720p.
 *    The Free tier has no libx264; the expected fallback is the device's
 *    MediaCodec encoder.
 */
object FFmpegSpike {

    fun run(context: Context): String {
        val input = File(context.cacheDir, "spike_sample.mov")
        if (!input.exists() || input.length() == 0L) {
            context.assets.open("spike_sample.mov").use { source ->
                input.outputStream().use { target -> source.copyTo(target) }
            }
        }

        val remuxOutput = File(context.cacheDir, "spike_remux_${System.currentTimeMillis()}.mp4")
        val remux = execute(
            "-y -i ${input.absolutePath} -c copy -movflags +faststart ${remuxOutput.absolutePath}"
        )
        val remuxLine = if (remux.success) {
            "转封装：${kb(input)} KB → ${kb(remuxOutput)} KB（-c copy）"
        } else {
            "转封装失败：${remux.detail}"
        }

        val encoders = runCatching {
            FFmpegKit.execute("-hide_banner -encoders").output ?: ""
        }.getOrElse { return "$remuxLine\n编码器探测失败：${it.message}" }

        val encoder = listOf("h264_mediacodec", "libopenh264", "libx264")
            .firstOrNull { encoders.contains(it) }
            ?: return "$remuxLine\n编码器：未找到 H.264 编码器"

        val transcodeOutput = File(context.cacheDir, "spike_h264_${System.currentTimeMillis()}.mp4")
        val started = SystemClock.elapsedRealtime()
        val transcode = execute(
            "-y -i ${input.absolutePath} -vf scale=-2:720 -c:v $encoder -b:v 2M " +
                "-pix_fmt yuv420p -c:a aac -b:a 128k -movflags +faststart " +
                transcodeOutput.absolutePath
        )
        val elapsed = SystemClock.elapsedRealtime() - started
        val transcodeLine = if (transcode.success) {
            "重编码（$encoder）：${kb(input)} KB → ${kb(transcodeOutput)} KB，${elapsed} ms"
        } else {
            "重编码（$encoder）失败：${transcode.detail}"
        }

        return "$remuxLine\n编码器：$encoder\n$transcodeLine"
    }

    private data class Result(val success: Boolean, val detail: String)

    private fun execute(command: String): Result {
        return try {
            val session = FFmpegKit.execute(command)
            val code = session.returnCode
            if (ReturnCode.isSuccess(code)) {
                Result(true, "")
            } else {
                val detail = session.failStackTrace
                    ?: session.output?.trim()?.takeLast(500)
                    ?: "无输出"
                Result(false, detail)
            }
        } catch (error: Throwable) {
            Result(false, "${error.message}（AAR 仅 arm64-v8a）")
        }
    }

    private fun kb(file: File): Long = file.length() / 1024
}
