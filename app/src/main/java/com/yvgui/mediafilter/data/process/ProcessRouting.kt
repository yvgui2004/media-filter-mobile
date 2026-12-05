package com.yvgui.mediafilter.data.process

import com.yvgui.mediafilter.domain.process.ProcessError
import com.yvgui.mediafilter.domain.process.ProcessKind
import com.yvgui.mediafilter.domain.process.ProcessPreset
import java.util.Locale

sealed interface RouteDecision {
    /** Re-encode to H.264/AAC; [targetHeight] is null when the input is already small. */
    data class Compress(val targetHeight: Int?) : RouteDecision

    /** FFmpeg stream copy, no re-encode. */
    data object Remux : RouteDecision

    data class Reject(val code: String, val reason: String) : RouteDecision
}

/**
 * The routing table from the design doc. Pure so the unit tests can cover every row
 * without an Android device.
 */
object ProcessRouting {

    fun decide(probe: InputProbe, kind: ProcessKind, preset: ProcessPreset): RouteDecision {
        if (!probe.exists) {
            return RouteDecision.Reject(
                probe.errorCode ?: ProcessError.INPUT_UNREADABLE,
                probe.errorMessage ?: "无法读取文件",
            )
        }
        return when {
            !probe.isVideo -> decideImage(probe, kind)
            kind == ProcessKind.REMUX -> decideRemux(probe)
            else -> decideCompress(probe, preset)
        }
    }

    private fun decideImage(probe: InputProbe, kind: ProcessKind): RouteDecision {
        if (kind == ProcessKind.REMUX) {
            return RouteDecision.Reject(ProcessError.NOT_VIDEO, "图片不需要转封装")
        }
        if (!probe.imageDecodable) {
            return RouteDecision.Reject(ProcessError.IMAGE_DECODE_FAILED, "图片无法解码")
        }
        return RouteDecision.Compress(targetHeight = null)
    }

    private fun decideCompress(probe: InputProbe, preset: ProcessPreset): RouteDecision {
        if (!probe.hasVideo) {
            return RouteDecision.Reject(
                ProcessError.UNSUPPORTED_VIDEO_CODEC,
                "找不到视频轨，已保留原文件",
            )
        }
        if (!probe.videoDecodable) {
            return RouteDecision.Reject(
                ProcessError.UNSUPPORTED_VIDEO_CODEC,
                "暂不支持的视频编码（${friendly(probe.videoMime)}）",
            )
        }
        if (probe.hasAudio && !probe.audioDecodable) {
            return RouteDecision.Reject(
                ProcessError.UNSUPPORTED_AUDIO_CODEC,
                "暂不支持的音频编码（${friendly(probe.audioMime)}）",
            )
        }
        if (!probe.canEncodeH264) {
            return RouteDecision.Reject(
                ProcessError.UNSUPPORTED_ENCODER,
                "设备缺少 H.264 编码器",
            )
        }
        val target = preset.height.takeIf { probe.height > it }
        return RouteDecision.Compress(target)
    }

    private fun decideRemux(probe: InputProbe): RouteDecision {
        if (!probe.hasVideo) {
            return RouteDecision.Reject(
                ProcessError.UNSUPPORTED_VIDEO_CODEC,
                "找不到视频轨，已保留原文件",
            )
        }
        val videoMime = probe.videoMime
        if (videoMime !in MediaProbe.REMUX_VIDEO_MIMES) {
            return RouteDecision.Reject(
                ProcessError.NOT_REMUXABLE,
                "视频编码 ${friendly(videoMime)} 不支持无损转封装",
            )
        }
        val audioMime = probe.audioMime
        if (probe.hasAudio && audioMime !in MediaProbe.REMUX_AUDIO_MIMES) {
            return RouteDecision.Reject(
                ProcessError.NOT_REMUXABLE,
                "音频编码 ${friendly(audioMime)} 不支持无损转封装",
            )
        }
        return RouteDecision.Remux
    }

    fun friendly(mime: String?): String = when (mime) {
        null, "" -> "未知"
        "video/avc" -> "H.264"
        "video/hevc" -> "HEVC"
        "video/x-vnd.on2.vp8" -> "VP8"
        "video/x-vnd.on2.vp9" -> "VP9"
        "video/av01" -> "AV1"
        "audio/mp4a-latm" -> "AAC"
        "audio/opus" -> "Opus"
        "audio/vorbis" -> "Vorbis"
        "audio/raw" -> "PCM"
        else -> mime.substringAfter('/').uppercase(Locale.US)
    }
}

/**
 * Estimated output size range, intentionally a range: the design forbids promising an
 * exact size. Basis points keep the model testable without floating point noise.
 */
object ProcessEstimate {

    fun itemRange(
        inputBytes: Long,
        preset: ProcessPreset,
        kind: ProcessKind,
        isImage: Boolean,
        sourceHeight: Int,
    ): LongRange {
        if (inputBytes <= 0) return 0L..0L
        if (kind == ProcessKind.REMUX) {
            return (inputBytes * 98 / 100)..(inputBytes * 102 / 100)
        }
        if (isImage) {
            return (inputBytes * 35 / 100)..(inputBytes * 65 / 100)
        }
        val noDownscale = sourceHeight in 1..preset.height
        val low: Int
        val high: Int
        if (noDownscale) {
            low = 85
            high = 105
        } else {
            when (preset) {
                ProcessPreset.P1080 -> {
                    low = 65
                    high = 90
                }
                ProcessPreset.P720 -> {
                    low = 45
                    high = 70
                }
                ProcessPreset.P480 -> {
                    low = 25
                    high = 45
                }
            }
        }
        return (inputBytes * low / 100)..(inputBytes * high / 100)
    }

    fun range(
        kind: ProcessKind,
        preset: ProcessPreset,
        items: List<Pair<Long, LongRange>>,
    ): LongRange {
        if (items.isEmpty()) return 0L..0L
        var low = 0L
        var high = 0L
        items.forEach { (_, range) ->
            low += range.first
            high += range.last
        }
        return low..high
    }
}

data class ValidationResult(
    val ok: Boolean,
    val code: String? = null,
    val message: String? = null,
    /** True when the bad product must be deleted; duration mismatches are kept. */
    val deleteOutput: Boolean = false,
)

/**
 * Output validation is a hard rule: Media3 reporting "completed" is not success.
 * Missing tracks fail the item and delete the product; a duration mismatch keeps the
 * product for inspection but still fails.
 */
object OutputValidator {

    fun validateImage(output: TrackSummary): ValidationResult {
        return if (output.readable && output.sizeBytes > 0) {
            ValidationResult(ok = true)
        } else {
            ValidationResult(
                ok = false,
                code = ProcessError.OUTPUT_UNREADABLE,
                message = "输出文件无法打开，已删除产物。",
                deleteOutput = true,
            )
        }
    }

    fun validateVideo(
        inputHasVideo: Boolean,
        inputHasAudio: Boolean,
        inputDurationMs: Long,
        output: TrackSummary,
    ): ValidationResult {
        if (!output.readable || output.sizeBytes <= 0) {
            return ValidationResult(
                ok = false,
                code = ProcessError.OUTPUT_UNREADABLE,
                message = "输出文件无法打开，已删除产物。",
                deleteOutput = true,
            )
        }
        if (inputHasVideo && !output.hasVideo) {
            return ValidationResult(
                ok = false,
                code = ProcessError.OUTPUT_MISSING_VIDEO,
                message = "输出缺少视频轨，已删除产物。",
                deleteOutput = true,
            )
        }
        if (inputHasAudio && !output.hasAudio) {
            return ValidationResult(
                ok = false,
                code = ProcessError.OUTPUT_MISSING_AUDIO,
                message = "输出缺少音轨，已删除产物。",
                deleteOutput = true,
            )
        }
        if (inputDurationMs > 0 && output.durationMs > 0) {
            val tolerance = maxOf(2_000L, inputDurationMs / 20)
            val delta = kotlin.math.abs(output.durationMs - inputDurationMs)
            if (delta > tolerance) {
                return ValidationResult(
                    ok = false,
                    code = ProcessError.OUTPUT_DURATION_MISMATCH,
                    message = "输出时长与原文件偏差过大，已保留产物供排查。",
                    deleteOutput = false,
                )
            }
        }
        return ValidationResult(ok = true)
    }
}
