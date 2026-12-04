package com.yvgui.mediafilter.data.tag

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.objectdetector.ObjectDetector
import com.yvgui.mediafilter.data.db.MediaAssetEntity
import com.yvgui.mediafilter.domain.model.MediaType
import com.yvgui.mediafilter.domain.tag.TagVocabulary
import java.io.Closeable
import kotlin.math.ceil
import kotlin.math.roundToInt

data class TagHit(val tagId: String, val confidence: Float)

data class TagResult(
    val hits: List<TagHit>,
    val frames: Int,
    val width: Int,
    val height: Int,
)

/**
 * One detector instance per worker. Each worker owns its tagger; MediaPipe's
 * ObjectDetector is not safe to share between threads.
 */
class LocalTagger(context: Context) : Closeable {

    private val appContext = context.applicationContext

    private val detector: ObjectDetector = ObjectDetector.createFromOptions(
        appContext,
        ObjectDetector.ObjectDetectorOptions.builder()
            .setBaseOptions(
                BaseOptions.builder()
                    .setModelAssetPath(MODEL_ASSET)
                    .build(),
            )
            .setRunningMode(RunningMode.IMAGE)
            .setScoreThreshold(SCORE_THRESHOLD)
            .setMaxResults(MAX_RESULTS)
            .build(),
    )

    fun tag(asset: MediaAssetEntity): TagResult =
        if (asset.mediaType == MediaType.VIDEO.value) {
            tagVideo(asset)
        } else {
            tagImage(asset)
        }

    private fun tagImage(asset: MediaAssetEntity): TagResult {
        val bitmap = decode(Uri.parse(asset.uri), MAX_SIDE)
            ?: error("图片解码失败")
        return try {
            val hits = detect(bitmap)
            TagResult(hits = hits, frames = 1, width = bitmap.width, height = bitmap.height)
        } finally {
            bitmap.recycle()
        }
    }

    private fun tagVideo(asset: MediaAssetEntity): TagResult {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(appContext, Uri.parse(asset.uri))
            val duration = retriever
                .extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()
                ?.takeIf { it > 0 }
                ?: asset.durationMs?.takeIf { it > 0 }
                ?: 0L
            if (duration <= 0) error("视频时长未知")

            val frameCount = if (duration > LONG_VIDEO_MS) 2 else 3
            val timestamps = (1..frameCount).map { duration * it / (frameCount + 1) }
            val votes = mutableMapOf<String, Int>()
            val bestConfidence = mutableMapOf<String, Float>()
            var frames = 0
            var width = 0
            var height = 0

            for (timestampUs in timestamps) {
                val raw = retriever.getFrameAtTime(
                    timestampUs * 1_000,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                ) ?: retriever.getFrameAtTime(
                    timestampUs * 1_000,
                    MediaMetadataRetriever.OPTION_CLOSEST,
                ) ?: continue
                val frame = scaleDown(raw, MAX_SIDE)
                if (frame !== raw) raw.recycle()
                try {
                    if (width == 0) {
                        width = frame.width
                        height = frame.height
                    }
                    frames++
                    detect(frame).forEach { hit ->
                        votes[hit.tagId] = (votes[hit.tagId] ?: 0) + 1
                        bestConfidence[hit.tagId] =
                            maxOf(bestConfidence[hit.tagId] ?: 0f, hit.confidence)
                    }
                } finally {
                    frame.recycle()
                }
            }

            if (frames == 0) error("视频抽帧失败")
            val threshold = maxOf(1, ceil(frames / 2.0).toInt())
            val kept = votes.filterValues { it >= threshold }.keys
            val chosen = if (kept.isNotEmpty()) {
                kept
            } else {
                listOfNotNull(votes.maxByOrNull { it.value }?.key)
            }
            return TagResult(
                hits = chosen.map { TagHit(it, bestConfidence[it] ?: 0f) },
                frames = frames,
                width = width,
                height = height,
            )
        } finally {
            retriever.release()
        }
    }

    private fun detect(bitmap: Bitmap): List<TagHit> {
        val sourceConfig = bitmap.config
        val safe = if (sourceConfig == Bitmap.Config.ARGB_8888) {
            bitmap
        } else {
            bitmap.copy(Bitmap.Config.ARGB_8888, false) ?: return emptyList()
        }
        try {
            val image = BitmapImageBuilder(safe).build()
            val result = detector.detect(image)
            val hits = mutableMapOf<String, Float>()
            for (detection in result.detections()) {
                for (category in detection.categories()) {
                    val name = category.categoryName() ?: continue
                    val tagId = TagVocabulary.COCO_TO_TAG_ID[name] ?: continue
                    hits[tagId] = maxOf(hits[tagId] ?: 0f, category.score())
                }
            }
            return hits.map { TagHit(it.key, it.value) }
        } finally {
            if (safe !== bitmap) safe.recycle()
        }
    }

    private fun decode(uri: Uri, maxSide: Int): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        appContext.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, bounds)
        }
        val longest = maxOf(bounds.outWidth, bounds.outHeight)
        if (longest <= 0) return@runCatching null

        var sample = 1
        while (longest / sample > maxSide) sample *= 2
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = appContext.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, options)
        } ?: return@runCatching null

        val longSide = maxOf(decoded.width, decoded.height)
        if (longSide <= maxSide) {
            decoded
        } else {
            scaleDown(decoded, maxSide).also { scaled ->
                if (scaled !== decoded) decoded.recycle()
            }
        }
    }.getOrNull()

    private fun scaleDown(bitmap: Bitmap, maxSide: Int): Bitmap {
        val longest = maxOf(bitmap.width, bitmap.height)
        if (longest <= maxSide) return bitmap
        val scale = maxSide.toFloat() / longest
        val width = (bitmap.width * scale).roundToInt().coerceAtLeast(1)
        val height = (bitmap.height * scale).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, width, height, true)
    }

    override fun close() {
        detector.close()
    }

    private companion object {
        const val MODEL_ASSET = "efficientdet_lite0.tflite"
        const val MAX_SIDE = 640
        const val SCORE_THRESHOLD = 0.25f
        const val MAX_RESULTS = 20
        const val LONG_VIDEO_MS = 30_000L
    }
}
