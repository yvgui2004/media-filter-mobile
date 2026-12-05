package com.yvgui.mediafilter.domain.process

/** Batch processing modes offered by the selection bar. */
enum class ProcessKind(val value: Int, val title: String) {
    COMPRESS(0, "压缩"),
    REMUX(1, "转封装");

    companion object {
        fun fromValue(value: Int): ProcessKind =
            entries.firstOrNull { it.value == value } ?: COMPRESS
    }
}

/** Output height for video, also used as the long-edge hint for images. */
enum class ProcessPreset(val value: Int, val height: Int, val label: String) {
    P1080(0, 1080, "1080p"),
    P720(1, 720, "720p"),
    P480(2, 480, "480p");

    companion object {
        val DEFAULT = P720

        fun fromValue(value: Int): ProcessPreset =
            entries.firstOrNull { it.value == value } ?: DEFAULT
    }
}

enum class ProcessState(val value: Int) {
    QUEUED(0),
    RUNNING(1),
    PAUSED(2),
    COMPLETED(3),
    FAILED(4),
    CANCELED(5);

    val isActive: Boolean get() = this == QUEUED || this == RUNNING || this == PAUSED

    val isFinished: Boolean get() = this == COMPLETED || this == FAILED || this == CANCELED

    companion object {
        fun fromValue(value: Int): ProcessState =
            entries.firstOrNull { it.value == value } ?: QUEUED
    }
}

enum class ProcessItemState(val value: Int) {
    QUEUED(0),
    RUNNING(1),
    DONE(2),
    FAILED(3),
    CANCELED(4);

    companion object {
        fun fromValue(value: Int): ProcessItemState =
            entries.firstOrNull { it.value == value } ?: QUEUED
    }
}

enum class PauseReason(val value: Int) {
    NONE(0),
    USER(1),
    THERMAL(2);

    companion object {
        fun fromValue(value: Int): PauseReason =
            entries.firstOrNull { it.value == value } ?: NONE
    }
}

object ProcessEngine {
    const val MEDIA3 = "media3"
    const val FFMPEG_COPY = "ffmpeg-copy"
}

/**
 * Stable error codes. The UI maps these to the copy in the design doc, and keeps the
 * raw code plus detail available under "查看原因".
 */
object ProcessError {
    const val UNSUPPORTED_VIDEO_CODEC = "UNSUPPORTED_VIDEO_CODEC"
    const val UNSUPPORTED_AUDIO_CODEC = "UNSUPPORTED_AUDIO_CODEC"
    const val UNSUPPORTED_ENCODER = "UNSUPPORTED_ENCODER"
    const val NOT_VIDEO = "NOT_VIDEO"
    const val NOT_REMUXABLE = "NOT_REMUXABLE"
    const val IMAGE_DECODE_FAILED = "IMAGE_DECODE_FAILED"
    const val INPUT_UNREADABLE = "INPUT_UNREADABLE"
    const val INSUFFICIENT_STORAGE = "INSUFFICIENT_STORAGE"
    const val OUTPUT_MISSING_VIDEO = "OUTPUT_MISSING_VIDEO"
    const val OUTPUT_MISSING_AUDIO = "OUTPUT_MISSING_AUDIO"
    const val OUTPUT_UNREADABLE = "OUTPUT_UNREADABLE"
    const val OUTPUT_DURATION_MISMATCH = "OUTPUT_DURATION_MISMATCH"
    const val OUTPUT_PUBLISH_FAILED = "OUTPUT_PUBLISH_FAILED"
    const val EXPORT_FAILED = "EXPORT_FAILED"
    const val FFMPEG_UNAVAILABLE = "FFMPEG_UNAVAILABLE"
    const val CANCELED = "CANCELED"
}

/** One accepted asset, with the metadata the queue needs to run after a restart. */
data class PreparedItem(
    val assetId: Long,
    val uri: String,
    val displayName: String,
    val mediaType: Int,
    val mimeType: String,
    val inputBytes: Long,
    val durationMs: Long,
    val width: Int,
    val height: Int,
)

data class RejectedItem(
    val displayName: String,
    val code: String,
    val reason: String,
)

/**
 * Result of the mandatory preflight. Only [accepted] goes into the task; skipped files
 * keep their originals and are reported by name before the task starts.
 */
data class PreflightReport(
    val kind: ProcessKind,
    val preset: ProcessPreset,
    val accepted: List<PreparedItem>,
    val rejected: List<RejectedItem>,
    val warnings: List<String>,
    val estimatedLowBytes: Long,
    val estimatedHighBytes: Long,
    val freeBytes: Long,
) {
    val requiredBytes: Long get() = (estimatedHighBytes * 1.2).toLong()
    val storageShort: Boolean get() = accepted.isNotEmpty() && freeBytes < requiredBytes
    val canStart: Boolean get() = accepted.isNotEmpty() && !storageShort
}

/** Live state of the single processing slot, kept out of Room so it can tick cheaply. */
data class ProcessActivity(
    val taskId: Long? = null,
    val currentName: String? = null,
    val itemProgress: Float = 0f,
    val isWorking: Boolean = false,
    val thermalPaused: Boolean = false,
    val thermalLevel: Int = 0,
)
