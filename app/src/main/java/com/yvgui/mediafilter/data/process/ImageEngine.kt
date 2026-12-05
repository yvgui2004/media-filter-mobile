package com.yvgui.mediafilter.data.process

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import com.yvgui.mediafilter.domain.process.ProcessError
import com.yvgui.mediafilter.domain.process.ProcessPreset
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class ImageResult(
    val mimeType: String,
    val extension: String,
    val width: Int,
    val height: Int,
)

/**
 * Image compression and HEIC → JPEG. ImageDecoder (API 28+) applies EXIF orientation and
 * lets us set a target size before allocating, so a 48 MP photo does not have to become
 * a full-size bitmap first. API 26–27 falls back to sampled BitmapFactory decoding.
 */
class ImageEngine(private val context: Context) {

    suspend fun compress(
        input: Uri,
        output: File,
        preset: ProcessPreset,
        inputMime: String,
        sourceWidth: Int,
        sourceHeight: Int,
    ): ImageResult = withContext(Dispatchers.IO) {
        output.parentFile?.mkdirs()
        if (output.exists()) output.delete()
        val longEdge = preset.imageLongEdge
        val keepPng = inputMime.equals("image/png", ignoreCase = true)
        val bitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            decodeWithImageDecoder(input, longEdge)
        } else {
            decodeWithBitmapFactory(input, longEdge, sourceWidth, sourceHeight)
        } ?: throw ProcessException(ProcessError.IMAGE_DECODE_FAILED, "图片无法解码")
        try {
            val mime = if (keepPng) "image/png" else "image/jpeg"
            val format = if (keepPng) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
            val quality = if (keepPng) 100 else 85
            output.outputStream().use { bitmap.compress(format, quality, it) }
            if (output.length() <= 0) {
                throw ProcessException(ProcessError.EXPORT_FAILED, "图片编码失败")
            }
            ImageResult(
                mimeType = mime,
                extension = if (keepPng) "png" else "jpg",
                width = bitmap.width,
                height = bitmap.height,
            )
        } finally {
            bitmap.recycle()
        }
    }

    private fun decodeWithImageDecoder(input: Uri, longEdge: Int): Bitmap? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return null
        val source = ImageDecoder.createSource(context.contentResolver, input)
        return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val width = info.size.width
            val height = info.size.height
            val largest = max(width, height)
            if (largest > longEdge && largest > 0) {
                val scale = longEdge.toFloat() / largest
                decoder.setTargetSize(
                    (width * scale).roundToInt().coerceAtLeast(1),
                    (height * scale).roundToInt().coerceAtLeast(1),
                )
            }
        }
    }

    private fun decodeWithBitmapFactory(
        input: Uri,
        longEdge: Int,
        sourceWidth: Int,
        sourceHeight: Int,
    ): Bitmap? {
        var sample = 1
        val largest = max(sourceWidth, sourceHeight)
        while (largest / (sample * 2) >= longEdge) {
            sample *= 2
        }
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = context.contentResolver.openInputStream(input)?.use {
            BitmapFactory.decodeStream(it, null, options)
        } ?: return null
        val width = decoded.width
        val height = decoded.height
        val largestDecoded = max(width, height)
        if (largestDecoded <= longEdge) return decoded
        val scale = longEdge.toFloat() / largestDecoded
        val scaled = Bitmap.createScaledBitmap(
            decoded,
            (width * scale).roundToInt().coerceAtLeast(1),
            (height * scale).roundToInt().coerceAtLeast(1),
            true,
        )
        if (scaled !== decoded) decoded.recycle()
        return scaled
    }
}

/** Long edge used when compressing still images at each preset. */
val ProcessPreset.imageLongEdge: Int
    get() = when (this) {
        ProcessPreset.P1080 -> 1920
        ProcessPreset.P720 -> 1280
        ProcessPreset.P480 -> 854
    }
