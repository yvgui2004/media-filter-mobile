package com.yvgui.mediafilter.spike

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.SystemClock
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.objectdetector.ObjectDetector
import java.io.File
import java.util.Locale

/**
 * Runs MediaPipe EfficientDet-Lite0 (Apache-2.0) over the first few gallery
 * images. This is Spike 0-1: speed plus the COCO label names we will map onto
 * the eight built-in tags.
 */
class DetectorSpike(private val context: Context) : AutoCloseable {

    private val detector: ObjectDetector = ObjectDetector.createFromOptions(
        context,
        ObjectDetector.ObjectDetectorOptions.builder()
            .setBaseOptions(
                BaseOptions.builder()
                    .setModelAssetPath(MODEL_ASSET)
                    .build()
            )
            .setRunningMode(RunningMode.IMAGE)
            .setScoreThreshold(0.25f)
            .setMaxResults(20)
            .build(),
    )

    data class RawDetection(val cocoName: String, val score: Float)

    data class DetectionResult(
        val detections: List<RawDetection>,
        val tags: Set<String>,
        val elapsedMs: Long,
    )

    fun detect(bitmap: Bitmap): Pair<List<Pair<String, Float>>, Long> {
        val result = detectDetailed(bitmap)
        return result.detections.map { it.cocoName to it.score } to result.elapsedMs
    }

    fun detectDetailed(bitmap: Bitmap): DetectionResult {
        val started = SystemClock.elapsedRealtime()
        val sourceConfig = bitmap.config
        val safe = if (sourceConfig == Bitmap.Config.ARGB_8888) {
            bitmap
        } else {
            runCatching { bitmap.copy(Bitmap.Config.ARGB_8888, false) }.getOrNull()
        }
        if (safe == null) {
            android.util.Log.w(TAG, "unsupported bitmap config $sourceConfig")
            return DetectionResult(
                detections = emptyList(),
                tags = emptySet(),
                elapsedMs = SystemClock.elapsedRealtime() - started,
            )
        }
        if (safe !== bitmap) {
            android.util.Log.i(TAG, "normalized bitmap config $sourceConfig -> ARGB_8888")
        }
        val image = BitmapImageBuilder(safe).build()
        val result = detector.detect(image)
        if (safe !== bitmap) safe.recycle()
        val elapsed = SystemClock.elapsedRealtime() - started
        val detections = result.detections().mapNotNull { detection ->
            val best = detection.categories().maxByOrNull { it.score() }
            best?.let { RawDetection(it.categoryName() ?: "?", it.score()) }
        }
        return DetectionResult(
            detections = detections,
            tags = TagVocabulary.tagsFor(detections.map { it.cocoName }),
            elapsedMs = elapsed,
        )
    }

    fun runOnLibrary(limit: Int = 10): String {
        val items = MediaStoreSpike.firstImages(context, limit)
        if (items.isEmpty()) {
            return runOnBundledImage("相册为空或未授权")
        }

        val report = StringBuilder()
        var totalMs = 0L
        var counted = 0

        for (item in items) {
            val bitmap = decode(item.uri)
            if (bitmap == null) {
                report.append("- ${item.name}: 解码失败\n")
                continue
            }
            val result = detectDetailed(bitmap)
            bitmap.recycle()
            totalMs += result.elapsedMs
            counted++
            val tags = if (result.tags.isEmpty()) "无标签" else result.tags.joinToString()
            report.append("- ${item.name}: [8 类] $tags · ${format(result)}\n")
        }

        if (counted == 0) return report.append("全部图片解码失败").toString()
        report.append("平均 ${totalMs / counted} ms/张（$counted 张）")
        return report.toString()
    }

    private fun runOnBundledImage(reason: String): String {
        val bitmap = context.assets.open(SAMPLE_ASSET).use {
            BitmapFactory.decodeStream(it)
        } ?: return "$reason；内置样本也解码失败"
        val result = detectDetailed(bitmap)
        bitmap.recycle()
        val tags = if (result.tags.isEmpty()) "无标签" else result.tags.joinToString()
        return "$reason；使用内置样本：[8 类] $tags · ${format(result)}（${result.elapsedMs} ms）"
    }

    private fun format(result: DetectionResult): String {
        if (result.detections.isEmpty()) return "无命中"
        return result.detections.joinToString { detection ->
            "${detection.cocoName} ${String.format(Locale.US, "%.2f", detection.score)}"
        }
    }

    fun decode(uri: Uri, maxSide: Int = 1024): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, bounds)
        }
        val longest = maxOf(bounds.outWidth, bounds.outHeight)
        val sample = if (longest > maxSide) longest / maxSide else 1
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample.coerceAtLeast(1)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, options)
        }
    }.getOrNull()

    fun decodeFile(file: File, maxSide: Int = 1280): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        val longest = maxOf(bounds.outWidth, bounds.outHeight)
        val sample = if (longest > maxSide) longest / maxSide else 1
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample.coerceAtLeast(1)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        BitmapFactory.decodeFile(file.absolutePath, options)
    }.getOrNull()

    override fun close() {
        detector.close()
    }

    companion object {
        private const val TAG = "DetectorSpike"
        private const val MODEL_ASSET = "efficientdet_lite0.tflite"
        private const val SAMPLE_ASSET = "spike_sample.png"
    }
}
