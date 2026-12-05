package com.yvgui.mediafilter.domain.cloud

import org.json.JSONObject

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

/** Token usage reported by the provider. Absent fields are zero. */
data class CloudUsage(
    val promptTokens: Int = 0,
    val completionTokens: Int = 0,
    val totalTokens: Int = 0,
) {
    val known: Boolean
        get() = totalTokens > 0

    operator fun plus(other: CloudUsage): CloudUsage = CloudUsage(
        promptTokens = promptTokens + other.promptTokens,
        completionTokens = completionTokens + other.completionTokens,
        totalTokens = totalTokens + other.totalTokens,
    )

    companion object {
        /**
         * Reads OpenAI-compatible `usage`. Also accepts `input_tokens` / `output_tokens`,
         * which some compatible servers emit instead. Returns null when nothing is reported.
         */
        fun fromJson(obj: JSONObject?): CloudUsage? {
            if (obj == null) return null
            val prompt = obj.optInt("prompt_tokens", obj.optInt("input_tokens", -1))
                .takeIf { it >= 0 } ?: 0
            val completion = obj.optInt("completion_tokens", obj.optInt("output_tokens", -1))
                .takeIf { it >= 0 } ?: 0
            val total = obj.optInt("total_tokens", -1)
                .takeIf { it >= 0 } ?: (prompt + completion)
            if (prompt == 0 && completion == 0 && total == 0) return null
            return CloudUsage(prompt, completion, total)
        }
    }
}

/** Parsed result of one tagging request. */
data class CloudTagResult(
    val tags: List<CloudTag>,
    val usage: CloudUsage? = null,
)

/**
 * Optional price snapshot, in yuan per million tokens. Both zero means the user has not
 * configured pricing, so the UI shows token counts only.
 */
data class CloudPricing(
    val inputPerMillion: Double = 0.0,
    val outputPerMillion: Double = 0.0,
) {
    /** Returns null when pricing is unset or the provider did not report a usable split. */
    fun estimate(usage: CloudUsage): Double? {
        if (inputPerMillion <= 0 && outputPerMillion <= 0) return null
        if (usage.promptTokens + usage.completionTokens <= 0) return null
        return usage.promptTokens / 1_000_000.0 * inputPerMillion +
            usage.completionTokens / 1_000_000.0 * outputPerMillion
    }
}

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
