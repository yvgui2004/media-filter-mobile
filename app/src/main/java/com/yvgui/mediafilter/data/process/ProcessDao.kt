package com.yvgui.mediafilter.data.process

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ProcessDao {

    @Insert
    suspend fun insertTask(task: ProcessTaskEntity): Long

    @Insert
    suspend fun insertItems(items: List<ProcessItemEntity>)

    @Update
    suspend fun updateTask(task: ProcessTaskEntity)

    @Query("SELECT * FROM process_task ORDER BY created_at_ms DESC")
    fun observeTasks(): Flow<List<ProcessTaskEntity>>

    @Query("SELECT * FROM process_task WHERE id = :taskId")
    suspend fun getTask(taskId: Long): ProcessTaskEntity?

    @Query("SELECT * FROM process_task WHERE state = 0 ORDER BY created_at_ms ASC LIMIT 1")
    suspend fun nextQueuedTask(): ProcessTaskEntity?

    @Query("SELECT * FROM process_item WHERE task_id = :taskId ORDER BY id ASC")
    fun observeItems(taskId: Long): Flow<List<ProcessItemEntity>>

    @Query("SELECT * FROM process_item WHERE task_id = :taskId ORDER BY id ASC")
    suspend fun getItems(taskId: Long): List<ProcessItemEntity>

    @Query(
        "SELECT * FROM process_item WHERE task_id = :taskId AND state = 0 " +
            "ORDER BY id ASC LIMIT 1",
    )
    suspend fun nextQueuedItem(taskId: Long): ProcessItemEntity?

    @Query(
        "UPDATE process_item SET state = 1, started_at_ms = :now, output_uri = NULL, " +
            "output_bytes = 0, error_code = NULL, error_message = NULL WHERE id = :itemId",
    )
    suspend fun markItemRunning(itemId: Long, now: Long)

    @Query(
        "UPDATE process_item SET state = 2, output_uri = :outputUri, output_bytes = :outputBytes, " +
            "finished_at_ms = :now WHERE id = :itemId",
    )
    suspend fun markItemDone(itemId: Long, outputUri: String, outputBytes: Long, now: Long)

    @Query(
        "UPDATE process_item SET state = 3, error_code = :code, error_message = :message, " +
            "output_uri = :outputUri, output_bytes = :outputBytes, finished_at_ms = :now " +
            "WHERE id = :itemId",
    )
    suspend fun markItemFailed(
        itemId: Long,
        code: String,
        message: String,
        outputUri: String?,
        outputBytes: Long,
        now: Long,
    )

    @Query("UPDATE process_item SET state = 0, started_at_ms = NULL WHERE id = :itemId AND state = 1")
    suspend fun requeueItem(itemId: Long)

    @Query(
        "UPDATE process_item SET state = 4, finished_at_ms = :now " +
            "WHERE task_id = :taskId AND state IN (0, 1)",
    )
    suspend fun cancelPendingItems(taskId: Long, now: Long)

    @Query(
        "UPDATE process_item SET state = 0, error_code = NULL, error_message = NULL, " +
            "started_at_ms = NULL, finished_at_ms = NULL WHERE task_id = :taskId AND state = 3",
    )
    suspend fun resetFailedItems(taskId: Long)

    @Query(
        "UPDATE process_task SET done_items = done_items + 1, " +
            "output_bytes = output_bytes + :outputBytes, " +
            "saved_bytes = saved_bytes + :savedBytes, updated_at_ms = :now WHERE id = :taskId",
    )
    suspend fun addTaskDone(taskId: Long, outputBytes: Long, savedBytes: Long, now: Long)

    @Query(
        "UPDATE process_task SET failed_items = failed_items + 1, last_error = :message, " +
            "updated_at_ms = :now WHERE id = :taskId",
    )
    suspend fun addTaskFailed(taskId: Long, message: String, now: Long)

    @Query("UPDATE process_task SET current_name = :name, updated_at_ms = :now WHERE id = :taskId")
    suspend fun setCurrentName(taskId: Long, name: String?, now: Long)

    @Query(
        "UPDATE process_task SET state = :state, pause_reason = :reason, current_name = NULL, " +
            "last_error = :message, finished_at_ms = :finishedAt, updated_at_ms = :now " +
            "WHERE id = :taskId",
    )
    suspend fun setTaskState(
        taskId: Long,
        state: Int,
        reason: Int,
        message: String?,
        finishedAt: Long?,
        now: Long,
    )

    @Query("UPDATE process_task SET state = 2, pause_reason = 1, current_name = NULL, " +
        "updated_at_ms = :now WHERE id = :taskId AND state = 0")
    suspend fun pauseQueuedTask(taskId: Long, now: Long)

    @Query("UPDATE process_item SET state = 0, started_at_ms = NULL WHERE state = 1")
    suspend fun resetRunningItems()

    @Query(
        "UPDATE process_task SET state = 2, pause_reason = 1, current_name = NULL, " +
            "updated_at_ms = :now WHERE state = 1",
    )
    suspend fun resetRunningTasks(now: Long)

    @Query(
        "UPDATE process_task SET state = 0, pause_reason = 0, updated_at_ms = :now " +
            "WHERE state = 2 AND pause_reason = 2",
    )
    suspend fun resumeThermalTasks(now: Long)

    @Query("DELETE FROM process_task WHERE id = :taskId")
    suspend fun deleteTask(taskId: Long)
}
