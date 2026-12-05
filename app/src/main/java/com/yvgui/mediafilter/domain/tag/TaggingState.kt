package com.yvgui.mediafilter.domain.tag

object TagStatus {
    const val PENDING = 0
    const val RUNNING = 1
    const val DONE = 2
    const val FAILED = 3
    const val SKIPPED = 4
}

object TagJobState {
    const val QUEUED = 0
    const val RUNNING = 1
    const val DONE = 2
    const val FAILED = 3
}

object TagSource {
    const val LOCAL = 1
    const val CLOUD = 2
    const val USER = 3

    /** App-written status tag such as 「处理失败」; not a recognition result. */
    const val SYSTEM = 4

    /** Derived from on-device OCR keyword rules; cleared and re-written on re-recognition. */
    const val OCR = 5
}

data class TaggingState(
    val running: Boolean = false,
    val paused: Boolean = false,
    val pending: Int = 0,
    val active: Int = 0,
    val done: Int = 0,
    val failed: Int = 0,
    val total: Int = 0,
    val lastError: String? = null,
) {
    val remaining: Int get() = pending + active

    val progress: Float
        get() = if (total <= 0) 0f else ((done + failed).toFloat() / total).coerceIn(0f, 1f)

    val hasWork: Boolean
        get() = total > 0 && (running || pending + active + failed > 0)
}
