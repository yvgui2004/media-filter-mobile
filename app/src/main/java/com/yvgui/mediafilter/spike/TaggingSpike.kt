package com.yvgui.mediafilter.spike

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Debug
import android.os.SystemClock
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Sprint 0 stress test: tags 2,000 photos + 100 videos sampled evenly across
 * the real gallery and records per-item timing, per-200-item batches, battery
 * temperature and heap. Two workers run independently, each with its own
 * MediaPipe detector, matching the design's parallelism of 2.
 *
 * Photos are decoded at 640 px max side: the detector input is 320, so a
 * larger bitmap only costs decode time.
 *
 * Output: <external files dir>/tagging/report.json
 */
object TaggingSpike {

    private const val TAG = "TaggingSpike"
    private const val PHOTO_LIMIT = 2_000
    private const val VIDEO_LIMIT = 100
    private const val BATCH_SIZE = 200
    private const val MAX_SIDE = 640
    private const val LONG_VIDEO_MS = 30_000L
    private const val WORKERS = 2

    private data class Sample(
        val id: Long,
        val name: String,
        val uri: Uri,
        val kind: String,
    )

    private data class ItemResult(
        val totalMs: Long,
        val decodeMs: Long,
        val detectMs: Long,
        val frames: Int,
        val width: Int,
        val height: Int,
        val tags: Set<String>,
        val frameTags: List<Set<String>>,
        val failed: Boolean,
    )

    private data class Battery(val level: Int, val tempC: Float)

    suspend fun run(
        context: Context,
        photoLimit: Int = PHOTO_LIMIT,
        videoLimit: Int = VIDEO_LIMIT,
    ): String = coroutineScope {
        val startedAt = System.currentTimeMillis()
        val started = SystemClock.elapsedRealtime()
        val root = File(context.getExternalFilesDir(null), "tagging")
        root.mkdirs()
        val reportFile = File(root, "report.json")
        val progressFile = File(root, "progress.json")

        val photos = sample(context, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, photoLimit, "photo")
        val videos = sample(context, MediaStore.Video.Media.EXTERNAL_CONTENT_URI, videoLimit, "video")
        val items = photos + videos
        if (items.isEmpty()) return@coroutineScope "相册为空或未授权"

        val batteryStart = battery(context)
        val batchMetrics = JSONArray()
        val itemMetrics = JSONArray()
        val tagCounts = sortedMapOf<String, Int>()
        val batchDurations = mutableListOf<Long>()
        var failed = 0
        var tempMax = batteryStart.tempC
        var heapMaxMb = 0L

        val detectors = (0 until WORKERS).map { DetectorSpike(context) }
        try {
            var batchItems = mutableListOf<Long>()
            var batchStarted = SystemClock.elapsedRealtime()

            fun flushBatch(force: Boolean) {
                if (batchItems.isEmpty()) return
                if (!force && batchItems.size < BATCH_SIZE) return
                val now = SystemClock.elapsedRealtime()
                val batteryNow = battery(context)
                tempMax = maxOf(tempMax, batteryNow.tempC)
                val heap = heapMb()
                heapMaxMb = maxOf(heapMaxMb, heap)
                batchMetrics.put(
                    JSONObject()
                        .put("index", batchMetrics.length() + 1)
                        .put("items", batchItems.size)
                        .put("elapsedMs", now - batchStarted)
                        .put("p50ItemMs", percentile(batchItems, 0.50))
                        .put("p95ItemMs", percentile(batchItems, 0.95))
                        .put("batteryLevel", batteryNow.level)
                        .put("tempC", batteryNow.tempC.toDouble())
                        .put("heapMb", heap)
                )
                writeProgress(
                    progressFile,
                    processed = itemMetrics.length(),
                    total = items.size,
                    elapsedMs = now - started,
                    lastBatchMs = now - batchStarted,
                    tempC = batteryNow.tempC,
                    heapMb = heap,
                    done = false,
                )
                batchItems = mutableListOf()
                batchStarted = now
            }

            var index = 0
            while (index < items.size) {
                val pair = items.subList(index, minOf(index + WORKERS, items.size))
                val results = pair.mapIndexed { offset, item ->
                    async(Dispatchers.Default) {
                        processItem(context, detectors[offset], item, index + offset)
                    }
                }.awaitAll()

                for ((offset, result) in results.withIndex()) {
                    val item = pair[offset]
                    if (result.failed) failed++
                    result.tags.forEach { tagCounts[it] = (tagCounts[it] ?: 0) + 1 }

                    val frameTagSets = JSONArray()
                    result.frameTags.forEach { frameTags -> frameTagSets.put(JSONArray(frameTags.sorted())) }

                    itemMetrics.put(
                        JSONObject()
                            .put("id", item.id)
                            .put("name", item.name)
                            .put("kind", item.kind)
                            .put("totalMs", result.totalMs)
                            .put("decodeMs", result.decodeMs)
                            .put("detectMs", result.detectMs)
                            .put("frames", result.frames)
                            .put("width", result.width)
                            .put("height", result.height)
                            .put("tags", JSONArray(result.tags.sorted()))
                            .put("frameTags", frameTagSets)
                    )
                    batchItems.add(result.totalMs)
                    batchDurations.add(result.totalMs)
                }

                index += pair.size
                if (batchItems.size >= BATCH_SIZE) flushBatch(force = true)
                if (index % 100 < WORKERS) {
                    android.util.Log.i(TAG, "progress $index/${items.size}, temp=${tempMax}C")
                }
            }
            flushBatch(force = true)
        } finally {
            detectors.forEach { it.close() }
        }

        val batteryEnd = battery(context)
        tempMax = maxOf(tempMax, batteryEnd.tempC)
        val totalMs = SystemClock.elapsedRealtime() - started
        val tagObject = JSONObject()
        tagCounts.forEach { (tag, count) -> tagObject.put(tag, count) }

        val report = JSONObject()
            .put("device", Build.MODEL)
            .put("sdk", Build.VERSION.SDK_INT)
            .put("startedAt", startedAt)
            .put("mode", "$WORKERS workers, screen on, app foreground")
            .put("decodedMaxSide", MAX_SIDE)
            .put("photoLibrary", photoCount(context))
            .put("videoLibrary", videoCount(context))
            .put("photoSamples", photos.size)
            .put("videoSamples", videos.size)
            .put("totalMs", totalMs)
            .put("avgItemMs", if (items.isNotEmpty()) totalMs.toDouble() / items.size else 0.0)
            .put("p50ItemMs", percentile(batchDurations, 0.50))
            .put("p95ItemMs", percentile(batchDurations, 0.95))
            .put("failed", failed)
            .put("batteryStart", JSONObject().put("level", batteryStart.level).put("tempC", batteryStart.tempC.toDouble()))
            .put("batteryEnd", JSONObject().put("level", batteryEnd.level).put("tempC", batteryEnd.tempC.toDouble()))
            .put("tempMaxC", tempMax.toDouble())
            .put("heapMaxMb", heapMaxMb)
            .put("tagCounts", tagObject)
            .put("batches", batchMetrics)
            .put("items", itemMetrics)

        reportFile.writeText(report.toString(2))
        writeProgress(
            progressFile,
            processed = items.size,
            total = items.size,
            elapsedMs = totalMs,
            lastBatchMs = 0,
            tempC = batteryEnd.tempC,
            heapMb = heapMb(),
            done = true,
        )

        val minutes = totalMs / 60_000.0
        val topTags = tagCounts.entries.sortedByDescending { it.value }.take(5)
            .joinToString { "${it.key} ${it.value}" }
        buildString {
            appendLine("完成 ${items.size} 条（照片 ${photos.size} + 视频 ${videos.size}），失败 $failed")
            appendLine("总耗时 ${"%.1f".format(minutes)} 分钟；p50 ${percentile(batchDurations, 0.50)} ms / p95 ${percentile(batchDurations, 0.95)} ms")
            appendLine("温度最高 ${tempMax}°C；电量 ${batteryStart.level}% → ${batteryEnd.level}%")
            appendLine("标签分布 Top5：$topTags")
            append("报告：${reportFile.absolutePath}")
        }
    }

    private fun processItem(
        context: Context,
        detector: DetectorSpike,
        item: Sample,
        index: Int,
    ): ItemResult {
        val started = SystemClock.elapsedRealtime()
        if (index % 100 == 0) android.util.Log.i(TAG, "item $index/${item.kind} ${item.name}")
        var decodeMs = 0L
        var detectMs = 0L
        var frames = 0
        var width = 0
        var height = 0
        val tags = sortedSetOf<String>()
        val frameTags = mutableListOf<Set<String>>()
        var failed = false

        if (item.kind == "photo") {
            val decodeStarted = SystemClock.elapsedRealtime()
            val bitmap = detector.decode(item.uri, MAX_SIDE)
            decodeMs = SystemClock.elapsedRealtime() - decodeStarted
            if (bitmap == null) {
                failed = true
            } else {
                width = bitmap.width
                height = bitmap.height
                val result = detector.detectDetailed(bitmap)
                bitmap.recycle()
                detectMs = result.elapsedMs
                tags += result.tags
            }
        } else {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, item.uri)
                val duration = retriever
                    .extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull() ?: 0L
                val frameCount = if (duration > LONG_VIDEO_MS) 2 else 3
                val timestamps = (1..frameCount).map { duration * it / (frameCount + 1) }
                val votes = mutableMapOf<String, Int>()
                for (timestamp in timestamps) {
                    val frameStarted = SystemClock.elapsedRealtime()
                    val bitmap = retriever.getFrameAtTime(
                        timestamp * 1_000,
                        MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                    )
                    decodeMs += SystemClock.elapsedRealtime() - frameStarted
                    if (bitmap == null) continue
                    if (width == 0) {
                        width = bitmap.width
                        height = bitmap.height
                    }
                    frames++
                    val result = detector.detectDetailed(bitmap)
                    bitmap.recycle()
                    detectMs += result.elapsedMs
                    frameTags.add(result.tags)
                    result.tags.forEach { tag -> votes[tag] = (votes[tag] ?: 0) + 1 }
                }
                if (frames > 0) {
                    val threshold = maxOf(1, ceil(frames / 2.0).toInt())
                    val kept = votes.filterValues { it >= threshold }.keys
                    tags += if (kept.isNotEmpty()) {
                        kept
                    } else {
                        listOfNotNull(votes.maxByOrNull { it.value }?.key)
                    }
                } else {
                    failed = true
                }
            } catch (error: Exception) {
                failed = true
            } finally {
                retriever.release()
            }
        }

        return ItemResult(
            totalMs = SystemClock.elapsedRealtime() - started,
            decodeMs = decodeMs,
            detectMs = detectMs,
            frames = frames,
            width = width,
            height = height,
            tags = tags,
            frameTags = frameTags,
            failed = failed,
        )
    }

    private fun sample(
        context: Context,
        collection: Uri,
        limit: Int,
        kind: String,
    ): List<Sample> {
        val rows = ArrayList<Pair<Long, String>>()
        context.contentResolver.query(
            collection,
            arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME),
            null,
            null,
            "${MediaStore.MediaColumns._ID} ASC",
        )?.use { cursor ->
            val idColumn = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
            val nameColumn = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
            while (cursor.moveToNext()) {
                val name = cursor.getString(nameColumn) ?: "item_${cursor.getLong(idColumn)}"
                rows.add(cursor.getLong(idColumn) to name)
            }
        }
        if (rows.isEmpty()) return emptyList()
        val picked = if (rows.size <= limit) {
            rows
        } else {
            val step = rows.size.toDouble() / limit
            (0 until limit).map { index ->
                rows[(index * step).toInt().coerceAtMost(rows.lastIndex)]
            }
        }
        return picked.map { (id, name) ->
            Sample(id, name, android.content.ContentUris.withAppendedId(collection, id), kind)
        }
    }

    private fun photoCount(context: Context): Int = count(context, MediaStore.Images.Media.EXTERNAL_CONTENT_URI)

    private fun videoCount(context: Context): Int = count(context, MediaStore.Video.Media.EXTERNAL_CONTENT_URI)

    private fun count(context: Context, uri: Uri): Int =
        context.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns._ID), null, null, null)
            ?.use { it.count } ?: 0

    private fun battery(context: Context): Battery {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val percent = if (level >= 0 && scale > 0) level * 100 / scale else -1
        val tempC = (intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10f
        return Battery(percent, tempC)
    }

    private fun heapMb(): Long {
        val runtime = Runtime.getRuntime()
        val javaMb = (runtime.totalMemory() - runtime.freeMemory()) / 1_048_576
        val nativeMb = Debug.getNativeHeapAllocatedSize() / 1_048_576
        return javaMb + nativeMb
    }

    private fun percentile(values: List<Long>, p: Double): Long {
        if (values.isEmpty()) return 0
        val sorted = values.sorted()
        val index = ((sorted.size - 1) * p).roundToInt().coerceIn(0, sorted.lastIndex)
        return sorted[index]
    }

    private fun writeProgress(
        file: File,
        processed: Int,
        total: Int,
        elapsedMs: Long,
        lastBatchMs: Long,
        tempC: Float,
        heapMb: Long,
        done: Boolean,
    ) {
        runCatching {
            file.writeText(
                JSONObject()
                    .put("processed", processed)
                    .put("total", total)
                    .put("elapsedMs", elapsedMs)
                    .put("lastBatchMs", lastBatchMs)
                    .put("tempC", tempC.toDouble())
                    .put("heapMb", heapMb)
                    .put("done", done)
                    .toString()
            )
        }
    }
}
