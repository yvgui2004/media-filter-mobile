package com.yvgui.mediafilter.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.yvgui.mediafilter.domain.model.MediaAsset
import com.yvgui.mediafilter.domain.model.MediaType

@Entity(
    tableName = "media_asset",
    indices = [
        Index("date_taken_ms"),
        Index("media_type"),
        Index("tag_status"),
        Index(value = ["date_added_ms", "date_taken_ms", "id"]),
    ],
)
data class MediaAssetEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: Long,
    @ColumnInfo(name = "uri")
    val uri: String,
    @ColumnInfo(name = "media_type")
    val mediaType: Int,
    @ColumnInfo(name = "display_name")
    val displayName: String,
    @ColumnInfo(name = "mime")
    val mime: String,
    @ColumnInfo(name = "size_bytes")
    val sizeBytes: Long,
    @ColumnInfo(name = "duration_ms")
    val durationMs: Long?,
    @ColumnInfo(name = "width")
    val width: Int?,
    @ColumnInfo(name = "height")
    val height: Int?,
    @ColumnInfo(name = "date_taken_ms")
    val dateTakenMs: Long,
    @ColumnInfo(name = "date_added_ms")
    val dateAddedMs: Long = 0,
    @ColumnInfo(name = "date_modified_ms")
    val dateModifiedMs: Long,
    @ColumnInfo(name = "bucket_id")
    val bucketId: Long?,
    @ColumnInfo(name = "bucket_name")
    val bucketName: String?,
    @ColumnInfo(name = "relative_path")
    val relativePath: String?,
    @ColumnInfo(name = "is_screenshot")
    val isScreenshot: Boolean,
    @ColumnInfo(name = "is_screen_recording")
    val isScreenRecording: Boolean,
    @ColumnInfo(name = "orientation")
    val orientation: Int,
    @ColumnInfo(name = "tag_status")
    val tagStatus: Int = 0,
    @ColumnInfo(name = "tagged_at_ms")
    val taggedAtMs: Long? = null,
    @ColumnInfo(name = "deleted_at_ms")
    val deletedAtMs: Long? = null,
) {
    fun toDomain(): MediaAsset = MediaAsset(
        id = id,
        uri = uri,
        type = MediaType.fromValue(mediaType),
        displayName = displayName,
        mimeType = mime,
        sizeBytes = sizeBytes,
        durationMs = durationMs,
        width = width,
        height = height,
        dateTakenMs = dateTakenMs,
        dateAddedMs = dateAddedMs,
        dateModifiedMs = dateModifiedMs,
        bucketId = bucketId,
        bucketName = bucketName,
        relativePath = relativePath,
        isScreenshot = isScreenshot,
        isScreenRecording = isScreenRecording,
        orientation = orientation,
        tagStatus = tagStatus,
    )
}
