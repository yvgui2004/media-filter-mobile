package com.yvgui.mediafilter.domain.model

enum class MediaType(val value: Int) {
    IMAGE(1),
    VIDEO(2);

    companion object {
        fun fromValue(value: Int): MediaType = if (value == VIDEO.value) VIDEO else IMAGE
    }
}

data class MediaAsset(
    val id: Long,
    val uri: String,
    val type: MediaType,
    val displayName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val durationMs: Long?,
    val width: Int?,
    val height: Int?,
    val dateTakenMs: Long,
    val dateAddedMs: Long = 0,
    val dateModifiedMs: Long,
    val bucketId: Long?,
    val bucketName: String?,
    val relativePath: String?,
    val isScreenshot: Boolean,
    val isScreenRecording: Boolean,
    val orientation: Int,
    val tagStatus: Int = 0,
)
