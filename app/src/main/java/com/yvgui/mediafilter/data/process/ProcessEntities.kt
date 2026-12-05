package com.yvgui.mediafilter.data.process

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "process_task",
    indices = [
        Index("state"),
        Index("created_at_ms"),
    ],
)
data class ProcessTaskEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,
    /** [com.yvgui.mediafilter.domain.process.ProcessKind] value. */
    @ColumnInfo(name = "kind")
    val kind: Int,
    /** [com.yvgui.mediafilter.domain.process.ProcessPreset] value. */
    @ColumnInfo(name = "preset")
    val preset: Int,
    @ColumnInfo(name = "engine")
    val engine: String,
    /** [com.yvgui.mediafilter.domain.process.ProcessState] value. */
    @ColumnInfo(name = "state")
    val state: Int,
    /** [com.yvgui.mediafilter.domain.process.PauseReason] value. */
    @ColumnInfo(name = "pause_reason")
    val pauseReason: Int = 0,
    @ColumnInfo(name = "total_items")
    val totalItems: Int,
    @ColumnInfo(name = "done_items")
    val doneItems: Int = 0,
    @ColumnInfo(name = "failed_items")
    val failedItems: Int = 0,
    @ColumnInfo(name = "input_bytes")
    val inputBytes: Long = 0,
    @ColumnInfo(name = "output_bytes")
    val outputBytes: Long = 0,
    @ColumnInfo(name = "saved_bytes")
    val savedBytes: Long = 0,
    @ColumnInfo(name = "current_name")
    val currentName: String? = null,
    @ColumnInfo(name = "last_error")
    val lastError: String? = null,
    @ColumnInfo(name = "created_at_ms")
    val createdAtMs: Long,
    @ColumnInfo(name = "updated_at_ms")
    val updatedAtMs: Long,
    @ColumnInfo(name = "finished_at_ms")
    val finishedAtMs: Long? = null,
)

@Entity(
    tableName = "process_item",
    foreignKeys = [
        ForeignKey(
            entity = ProcessTaskEntity::class,
            parentColumns = ["id"],
            childColumns = ["task_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index("task_id"),
        Index(value = ["task_id", "state"]),
    ],
)
data class ProcessItemEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,
    @ColumnInfo(name = "task_id")
    val taskId: Long,
    @ColumnInfo(name = "asset_id")
    val assetId: Long,
    @ColumnInfo(name = "uri")
    val uri: String,
    @ColumnInfo(name = "display_name")
    val displayName: String,
    /** [com.yvgui.mediafilter.domain.model.MediaType] value. */
    @ColumnInfo(name = "media_type")
    val mediaType: Int,
    @ColumnInfo(name = "mime")
    val mime: String,
    @ColumnInfo(name = "input_bytes")
    val inputBytes: Long,
    @ColumnInfo(name = "duration_ms")
    val durationMs: Long,
    @ColumnInfo(name = "width")
    val width: Int,
    @ColumnInfo(name = "height")
    val height: Int,
    /** [com.yvgui.mediafilter.domain.process.ProcessItemState] value. */
    @ColumnInfo(name = "state")
    val state: Int,
    @ColumnInfo(name = "output_uri")
    val outputUri: String? = null,
    @ColumnInfo(name = "output_bytes")
    val outputBytes: Long = 0,
    @ColumnInfo(name = "error_code")
    val errorCode: String? = null,
    @ColumnInfo(name = "error_message")
    val errorMessage: String? = null,
    @ColumnInfo(name = "started_at_ms")
    val startedAtMs: Long? = null,
    @ColumnInfo(name = "finished_at_ms")
    val finishedAtMs: Long? = null,
)
