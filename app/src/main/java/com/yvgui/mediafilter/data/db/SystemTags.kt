package com.yvgui.mediafilter.data.db

/**
 * Status tags written by the app itself, never by a recognizer and never offered in
 * prompts. They use a separate kind so search tag counters (kind = 1) stay clean.
 */
object SystemTags {
    const val KIND_SYSTEM = 2

    /** Written after the third failed attempt; the asset leaves every processing queue. */
    const val PROCESS_FAILED = "process_failed"

    val ALL: List<TagEntity> = listOf(
        TagEntity(
            id = PROCESS_FAILED,
            groupKey = "status",
            kind = KIND_SYSTEM,
            labelZh = "处理失败",
            labelEn = "Process failed",
        ),
    )
}
