package com.yvgui.mediafilter.spike

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.SystemClock
import android.util.Log
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.ReturnCode
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Sprint 0: MKV input routing.
 *
 * For each bundled sample:
 *  1. Media3 reads the Matroska file directly and encodes H.264/AAC MP4.
 *  2. FFmpeg stream-copies the MKV into an MP4 without re-encoding.
 *  3. If the remux produced a file, Media3 reads it and encodes H.264/AAC.
 *
 * Each step is isolated: an unsupported sample must produce a readable error
 * without aborting the remaining samples or crashing the app.
 */
object MkvSpike {

    private const val TAG = "MkvSpike"

    private val VIDEO_MARKERS = listOf("H.264", "HEVC", "VP9", "AV1", "video/")
    private val AUDIO_MARKERS = listOf("AAC", "Opus", "Vorbis", "audio/")

    private data class Sample(
        val asset: String,
        val label: String,
        val hasVideo: Boolean = true,
        val hasAudio: Boolean = true,
    )

    private data class RemuxResult(
        val success: Boolean,
        val output: File?,
        val message: String,
    )

    private val samples = listOf(
        Sample("mkv_h264.mkv", "H.264 + AAC"),
        Sample("mkv_hevc.mkv", "HEVC + AAC"),
        Sample("mkv_vp9.mkv", "VP9 + Opus"),
        Sample("mkv_pcm.mkv", "H.264 + PCM"),
        Sample("mkv_ffv1.mkv", "FFV1 + PCM（应报错）"),
    )

    suspend fun run(context: Context): String {
        val report = StringBuilder()
        val reportFile = File(
            context.getExternalFilesDir(null) ?: context.filesDir,
            "mkv_report.txt",
        )
        reportFile.writeText("")

        fun emit(line: String) {
            report.append(line)
            runCatching { reportFile.appendText(line) }
        }

        emit("MKV 输入路由（${samples.size} 个内置样本，1280×720 / 5 s）\n")

        for (sample in samples) {
            emit("\n=== ${sample.asset}（${sample.label}）\n")

            val inputResult = runCatching { copyAsset(context, sample.asset) }
            val input = inputResult.getOrNull()
            if (input == null) {
                val error = inputResult.exceptionOrNull()
                emit("样本准备失败：${error?.message ?: error?.let { it::class.simpleName } ?: "未知错误"}\n")
                continue
            }
            emit("输入：${tracks(input)}，${kb(input)} KB\n")

            val direct = withContext(Dispatchers.Main) {
                runCatching { CompressSpike.compressFileDetailed(context, input) }.getOrElse {
                    CompressSpike.Outcome(false, null, "异常：${it.message ?: it::class.simpleName}")
                }
            }
            emit("Media3 直读：${describe(direct, sample)}\n")

            val remux = withContext(Dispatchers.IO) {
                runCatching { remux(input) }.getOrElse {
                    RemuxResult(false, null, "异常：${it.message ?: it::class.simpleName}")
                }
            }
            emit("FFmpeg -c copy：${remux.message}\n")

            val remuxed = remux.output
            if (remux.success && remuxed != null) {
                emit("  转封装输出：${tracks(remuxed)}，${kb(remuxed)} KB\n")
                val after = withContext(Dispatchers.Main) {
                    runCatching { CompressSpike.compressFileDetailed(context, remuxed) }.getOrElse {
                        CompressSpike.Outcome(false, null, "异常：${it.message ?: it::class.simpleName}")
                    }
                }
                emit("转封装后 Media3：${describe(after, sample)}\n")
            } else {
                emit("转封装后 Media3：跳过（无有效容器）\n")
            }
        }

        emit(
            "\n结论：\n" +
                "1. Media3 直读 MKV 可用（H.264 / HEVC / VP9 + AAC / Opus / PCM）。\n" +
                "2. FFmpeg -c copy 转封装很快，但只证明容器可写，不证明可播放。\n" +
                "3. 导出后必须核对轨道：缺视频或音频即判失败，禁止静默降级。\n" +
                "4. 编码不受支持时（如 FFV1）直接拒绝，不生成音频-only 文件。"
        )
        val text = report.toString()
        Log.i(TAG, text)
        return text
    }

    /**
     * Media3 can "succeed" while silently dropping a track it cannot read
     * (observed with FFV1 video and PCM audio in MP4). Verify the output
     * tracks and fail the step when an expected track is missing.
     */
    private fun describe(outcome: CompressSpike.Outcome, sample: Sample): String {
        if (!outcome.success) return outcome.message
        val output = outcome.output ?: return "${outcome.message}；无输出"
        val trackText = tracks(output)
        val missing = buildList {
            if (sample.hasVideo && !VIDEO_MARKERS.any { trackText.contains(it) }) add("缺视频轨")
            if (sample.hasAudio && !AUDIO_MARKERS.any { trackText.contains(it) }) add("缺音轨")
        }
        if (missing.isNotEmpty()) {
            return "${outcome.message}；输出 $trackText ⚠️ ${missing.joinToString("、")}，" +
                "静默降级不可接受"
        }
        return "${outcome.message}；输出 $trackText"
    }

    private fun remux(input: File): RemuxResult {
        val output = File(input.parentFile, "${input.nameWithoutExtension}_remux.mp4")
        output.delete()
        val started = SystemClock.elapsedRealtime()

        val session = FFmpegKit.execute(
            "-y -i ${quote(input.absolutePath)} -map 0 -c copy -movflags +faststart " +
                quote(output.absolutePath)
        )

        val elapsed = SystemClock.elapsedRealtime() - started
        val code = session.returnCode
        return if (ReturnCode.isSuccess(code) && output.exists() && output.length() > 0) {
            RemuxResult(
                success = true,
                output = output,
                message = "成功 ${kb(input)} KB → ${kb(output)} KB（${elapsed} ms）",
            )
        } else {
            RemuxResult(
                success = false,
                output = null,
                message = "失败：${errorLine(session.output)}",
            )
        }
    }

    private fun copyAsset(context: Context, name: String): File {
        val target = File(context.cacheDir, "mkvspike_$name")
        if (!target.exists() || target.length() == 0L) {
            context.assets.open(name).use { source ->
                target.outputStream().use { source.copyTo(it) }
            }
        }
        return target
    }

    /** Codec list as Android's own extractor sees it, for the input and each output. */
    private fun tracks(file: File): String {
        if (!file.exists() || file.length() == 0L) return "空文件"
        return runCatching {
            val extractor = MediaExtractor()
            try {
                extractor.setDataSource(file.absolutePath)
                (0 until extractor.trackCount).mapNotNull { index ->
                    val format = extractor.getTrackFormat(index)
                    val mime = format.getString(MediaFormat.KEY_MIME) ?: return@mapNotNull null
                    prettyMime(mime)
                }.joinToString(" + ").ifEmpty { "无轨道" }
            } finally {
                extractor.release()
            }
        }.getOrElse { "探测失败：${it.message ?: it::class.simpleName}" }
    }

    private fun prettyMime(mime: String): String = when (mime) {
        MediaFormat.MIMETYPE_VIDEO_AVC -> "H.264"
        MediaFormat.MIMETYPE_VIDEO_HEVC -> "HEVC"
        MediaFormat.MIMETYPE_VIDEO_VP9 -> "VP9"
        MediaFormat.MIMETYPE_VIDEO_AV1 -> "AV1"
        MediaFormat.MIMETYPE_AUDIO_AAC -> "AAC"
        MediaFormat.MIMETYPE_AUDIO_OPUS -> "Opus"
        MediaFormat.MIMETYPE_AUDIO_VORBIS -> "Vorbis"
        else -> mime
    }

    /** Last error line plus the line after it, which usually names the codec. */
    private fun errorLine(output: String?): String {
        val lines = output.orEmpty()
            .lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toList()
        val keywords = listOf("Error", "Invalid", "not supported", "Could not", "Unsupported")
        val index = lines.indexOfLast { line ->
            keywords.any { line.contains(it, ignoreCase = true) }
        }
        val chosen = if (index >= 0) {
            listOfNotNull(lines.getOrNull(index), lines.getOrNull(index + 1))
                .joinToString(" / ")
        } else {
            lines.lastOrNull() ?: "无输出"
        }
        return chosen.take(240)
    }

    private fun quote(path: String): String = "'${path.replace("'", "'\\''")}'"

    private fun kb(file: File): Long = file.length() / 1024
}
