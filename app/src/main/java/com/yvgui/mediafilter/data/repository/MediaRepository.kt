package com.yvgui.mediafilter.data.repository

import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.yvgui.mediafilter.data.db.AppDatabase
import com.yvgui.mediafilter.data.db.MediaAssetEntity
import com.yvgui.mediafilter.data.media.MediaStoreScanner
import com.yvgui.mediafilter.data.media.ScanOutcome
import com.yvgui.mediafilter.domain.model.MediaAsset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class SyncSummary(
    val scanned: Int,
    val updated: Int,
    val deleted: Int,
    val elapsedMs: Long,
)

class MediaRepository(context: Context) {

    private val appContext = context.applicationContext
    private val dao = AppDatabase.get(appContext).mediaAssetDao()
    private val scanner = MediaStoreScanner(appContext)
    private val syncMutex = Mutex()

    val assets: Flow<List<MediaAsset>> = dao.observeActive()
        .map { rows -> rows.map(MediaAssetEntity::toDomain) }
        .flowOn(Dispatchers.Default)

    /**
     * Reconciles MediaStore with Room in chunks. Existing tag columns are preserved so a
     * metadata refresh never resets local detection progress.
     */
    suspend fun sync(onProgress: (processed: Int, total: Int) -> Unit): SyncSummary = syncMutex.withLock {
        val startedAt = SystemClock.elapsedRealtime()
        val outcome = scanner.scan()
        if (outcome.allFailed) {
            throw outcome.imageError ?: outcome.videoError
                ?: IllegalStateException("MediaStore 不可用")
        }

        val existing = withContext(Dispatchers.IO) { dao.getAll().associateBy { it.id } }
        val plan = withContext(Dispatchers.Default) {
            buildPlan(outcome, existing)
        }

        onProgress(0, plan.pendingWrites.size)
        var processed = 0
        withContext(Dispatchers.IO) {
            plan.pendingWrites.chunked(CHUNK_SIZE).forEach { chunk ->
                dao.upsertAll(chunk)
                processed += chunk.size
                onProgress(processed, plan.pendingWrites.size)
            }
            if (plan.missingIds.isNotEmpty()) {
                val now = System.currentTimeMillis()
                plan.missingIds.chunked(CHUNK_SIZE).forEach { dao.markDeleted(it, now) }
            }
        }

        SyncSummary(
            scanned = plan.scannedCount,
            updated = plan.pendingWrites.size,
            deleted = plan.missingIds.size,
            elapsedMs = SystemClock.elapsedRealtime() - startedAt,
        ).also {
            Log.i(
                TAG,
                "Sync done: scanned=${it.scanned} updated=${it.updated} deleted=${it.deleted} " +
                    "elapsed=${it.elapsedMs}ms imageError=${outcome.imageError?.message} " +
                    "videoError=${outcome.videoError?.message}",
            )
        }
    }

    private data class SyncPlan(
        val scannedCount: Int,
        val pendingWrites: List<MediaAssetEntity>,
        val missingIds: List<Long>,
    )

    private fun buildPlan(
        outcome: ScanOutcome,
        existing: Map<Long, MediaAssetEntity>,
    ): SyncPlan {
        val imageItems = outcome.imageItems.orEmpty()
        val videoItems = outcome.videoItems.orEmpty()
        val scannedItems = imageItems + videoItems
        val merged = scannedItems.map { fresh ->
            val old = existing[fresh.id]
            if (old == null) {
                fresh
            } else {
                fresh.copy(
                    tagStatus = old.tagStatus,
                    taggedAtMs = old.taggedAtMs,
                )
            }
        }
        val pendingWrites = merged.filter { fresh -> needsMetadataWrite(fresh, existing[fresh.id]) }

        // Reconcile one media type at a time. A collection that failed (for example,
        // because only photos were granted) must never make its cached rows look deleted.
        val activeExisting = existing.values.filter { it.deletedAtMs == null }
        val missingIds = buildList {
            if (outcome.imageError == null && imageItems.isNotEmpty()) {
                val scannedImageIds = imageItems.mapTo(HashSet(imageItems.size)) { it.id }
                activeExisting.filterTo(this) { it.mediaType == 1 && it.id !in scannedImageIds }
            }
            if (outcome.videoError == null && videoItems.isNotEmpty()) {
                val scannedVideoIds = videoItems.mapTo(HashSet(videoItems.size)) { it.id }
                activeExisting.filterTo(this) { it.mediaType == 2 && it.id !in scannedVideoIds }
            }
        }.map { it.id }

        return SyncPlan(
            scannedCount = scannedItems.size,
            pendingWrites = pendingWrites,
            missingIds = missingIds,
        )
    }

    private companion object {
        const val TAG = "MediaRepository"
        const val CHUNK_SIZE = 500
    }
}

/**
 * Metadata-only comparison. Tag columns are deliberately excluded: sync must never
 * rewrite a row just because local detection progressed.
 */
internal fun needsMetadataWrite(fresh: MediaAssetEntity, old: MediaAssetEntity?): Boolean {
    if (old == null || old.deletedAtMs != null) return true
    return old.uri != fresh.uri ||
        old.mediaType != fresh.mediaType ||
        old.displayName != fresh.displayName ||
        old.mime != fresh.mime ||
        old.sizeBytes != fresh.sizeBytes ||
        old.durationMs != fresh.durationMs ||
        old.width != fresh.width ||
        old.height != fresh.height ||
        old.dateTakenMs != fresh.dateTakenMs ||
        old.dateAddedMs != fresh.dateAddedMs ||
        old.dateModifiedMs != fresh.dateModifiedMs ||
        old.bucketId != fresh.bucketId ||
        old.bucketName != fresh.bucketName ||
        old.relativePath != fresh.relativePath ||
        old.isScreenshot != fresh.isScreenshot ||
        old.isScreenRecording != fresh.isScreenRecording ||
        old.orientation != fresh.orientation
}
