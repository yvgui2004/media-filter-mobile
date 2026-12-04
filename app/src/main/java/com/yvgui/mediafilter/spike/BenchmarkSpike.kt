package com.yvgui.mediafilter.spike

import android.content.Context
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale

/**
 * Sprint 0 benchmark harness: runs EfficientDet-Lite0 over a labelled image
 * folder and writes per-image predictions for desktop-side scoring.
 *
 * Input : <external files dir>/bench/images (jpg, jpeg, png, webp)
 * Output: <external files dir>/bench/predictions.json
 *
 * The app must create the folder once (run this screen once) before adb pushes
 * into it; a shell-created dir under Android/data is not readable by the app.
 * Ground truth stays on the desktop; this only records what the phone saw.
 */
object BenchmarkSpike {

    private const val TAG = "BenchmarkSpike"
    private val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp")

    fun run(context: Context): String {
        val root = File(context.getExternalFilesDir(null), "bench")
        val imagesDir = File(root, "images")
        if (!imagesDir.isDirectory) {
            imagesDir.mkdirs()
            return "已创建目录，请推入图片后重试：\n${imagesDir.absolutePath}"
        }

        val files = imagesDir.listFiles()
            ?.filter { it.isFile && it.extension.lowercase(Locale.US) in IMAGE_EXTENSIONS }
            ?.sortedBy { it.name }
            .orEmpty()
        Log.i(TAG, "bench dir ${imagesDir.absolutePath}, ${files.size} images")
        if (files.isEmpty()) {
            return "图片目录为空，请先推入基准图片：\n${imagesDir.absolutePath}"
        }

        val array = JSONArray()
        val tagCounts = sortedMapOf<String, Int>()
        var totalMs = 0L
        var failed = 0

        DetectorSpike(context).use { detector ->
            for (file in files) {
                val bitmap = detector.decodeFile(file, maxSide = 1280)
                if (bitmap == null) {
                    failed++
                    continue
                }
                val result = detector.detectDetailed(bitmap)
                bitmap.recycle()
                totalMs += result.elapsedMs

                val tagsArray = JSONArray()
                result.tags.sorted().forEach { tag ->
                    tagsArray.put(tag)
                    tagCounts[tag] = (tagCounts[tag] ?: 0) + 1
                }
                val detectionsArray = JSONArray()
                result.detections.forEach { detection ->
                    detectionsArray.put(
                        JSONObject()
                            .put("coco", detection.cocoName)
                            .put("score", detection.score.toDouble())
                    )
                }
                array.put(
                    JSONObject()
                        .put("file", file.name)
                        .put("ms", result.elapsedMs)
                        .put("tags", tagsArray)
                        .put("detections", detectionsArray)
                )
            }
        }

        val scored = files.size - failed
        if (scored == 0) return "全部 ${files.size} 张解码失败"

        val countsObject = JSONObject()
        tagCounts.forEach { (tag, count) -> countsObject.put(tag, count) }

        val output = JSONObject()
            .put("model", "efficientdet_lite0_int8")
            .put("scoreThreshold", 0.25)
            .put("decodedMaxSide", 1280)
            .put("imageCount", scored)
            .put("decodeFailures", failed)
            .put("avgDetectMs", if (scored > 0) totalMs.toDouble() / scored else 0.0)
            .put("tagCounts", countsObject)
            .put("images", array)

        val target = File(root, "predictions.json")
        target.writeText(output.toString(2))

        val histogram = tagCounts.entries.joinToString { (tag, count) -> "$tag $count" }
            .ifEmpty { "无" }
        val avg = if (scored > 0) totalMs / scored else 0L
        return buildString {
            appendLine("完成 $scored 张（失败 $failed），平均 $avg ms/张")
            appendLine("标签分布：$histogram")
            append("结果：${target.absolutePath}")
        }
    }
}
