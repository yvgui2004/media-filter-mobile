package com.yvgui.mediafilter.domain.cloud

/** 云端识别模式。LOCAL 完全不出网。 */
enum class CloudMode(val value: Int, val label: String) {
    LOCAL(0, "纯本地"),
    MIXED(1, "混合"),
    CLOUD(2, "全云端");

    companion object {
        fun fromValue(value: Int): CloudMode = entries.firstOrNull { it.value == value } ?: LOCAL
    }
}

object CloudBatchStatus {
    const val DRAFT = 0
    const val CONFIRMED = 1
    const val RUNNING = 2
    const val PAUSED = 3
    const val DONE = 4
    const val FAILED = 5
    const val CANCELED = 6

    val ACTIVE = setOf(CONFIRMED, RUNNING, PAUSED)
    val FINISHED = setOf(DONE, FAILED, CANCELED)
}

object CloudItemStatus {
    const val QUEUED = 0
    const val RUNNING = 1
    const val DONE = 2
    const val FAILED = 3
    const val CANCELED = 4
}

/** One label returned by the cloud model, already whitelisted by [CloudPrompt.parseTags]. */
data class CloudTag(val name: String, val confidence: Float)

/** 混合模式只把本地拿不准的图片交给云端；阈值是内部常量，不单独做设置项。 */
const val CLOUD_MIXED_CONFIDENCE_THRESHOLD = 0.35f

/** 每批最多确认 20 项，硬上限 50。 */
const val CLOUD_BATCH_MAX = 20
const val CLOUD_BATCH_HARD_CAP = 50

/** 缩略帧长边与 JPEG 质量；单帧目标 ≤ 150 KB。 */
const val CLOUD_THUMB_LONG_EDGE = 768
const val CLOUD_THUMB_QUALITY = 80
const val CLOUD_THUMB_MAX_BYTES = 150 * 1024

object CloudRetry {
    const val MAX_ATTEMPTS = 3
    private val BACKOFF_MS = longArrayOf(2_000L, 8_000L, 30_000L)

    /** Delay before the next attempt. [failedAttempt] is 1-based. */
    fun delayFor(failedAttempt: Int): Long =
        BACKOFF_MS[(failedAttempt - 1).coerceIn(0, BACKOFF_MS.lastIndex)]
}
