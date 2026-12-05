package com.yvgui.mediafilter.data.ocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import androidx.annotation.RequiresApi
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.yvgui.mediafilter.data.db.MediaAssetEntity
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.math.max

data class OcrResult(
    val text: String,
    val lineCount: Int,
)

/**
 * Offline Chinese text recognition (ML Kit, bundled model — no Play services needed).
 * The decoded bitmap is scaled to OCR_LONG_EDGE before recognition: screenshots keep
 * small text legible while photos decode quickly and use little memory.
 */
class OcrEngine(context: Context) {

    private val appContext = context.applicationContext
    private val recognizer = TextRecognition.getClient(
        ChineseTextRecognizerOptions.Builder().build(),
    )

    /** @throws IOException when the source cannot be decoded or recognition times out. */
    fun recognize(asset: MediaAssetEntity): OcrResult {
        val bitmap = decodeImage(Uri.parse(asset.uri))
            ?: throw IOException("图片无法解码")
        try {
            val image = InputImage.fromBitmap(bitmap, 0)
            val result = try {
                Tasks.await(recognizer.process(image), RECOGNIZE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            } catch (e: IOException) {
                throw e
            } catch (e: Exception) {
                throw IOException("文字识别失败", e)
            }
            val text = result.text.trim().take(MAX_TEXT_CHARS)
            val lines = result.textBlocks.sumOf { block -> block.lines.size }
            return OcrResult(text = text, lineCount = lines)
        } finally {
            bitmap.recycle()
        }
    }

    fun close() {
        runCatching { recognizer.close() }
    }

    private fun decodeImage(uri: Uri): Bitmap? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            return decodeWithImageDecoder(uri)
        }
        return decodeWithBitmapFactory(uri)
    }

    @RequiresApi(Build.VERSION_CODES.P)
    private fun decodeWithImageDecoder(uri: Uri): Bitmap? = runCatching {
        val source = ImageDecoder.createSource(appContext.contentResolver, uri)
        ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val width = info.size.width
            val height = info.size.height
            val largest = max(width, height)
            if (largest > OCR_LONG_EDGE) {
                val scale = OCR_LONG_EDGE.toFloat() / largest
                decoder.setTargetSize(
                    (width * scale).toInt().coerceAtLeast(1),
                    (height * scale).toInt().coerceAtLeast(1),
                )
            }
        }
    }.getOrNull()

    private fun decodeWithBitmapFactory(uri: Uri): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        appContext.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, bounds)
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        val largest = max(bounds.outWidth, bounds.outHeight)
        while (largest / (sample * 2) >= OCR_LONG_EDGE) sample *= 2
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = appContext.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, options)
        } ?: return null
        val longest = max(decoded.width, decoded.height)
        if (longest <= OCR_LONG_EDGE) return decoded
        val scale = OCR_LONG_EDGE.toFloat() / longest
        val scaled = Bitmap.createScaledBitmap(
            decoded,
            (decoded.width * scale).toInt().coerceAtLeast(1),
            (decoded.height * scale).toInt().coerceAtLeast(1),
            true,
        )
        if (scaled !== decoded) decoded.recycle()
        return scaled
    }

    private companion object {
        const val OCR_LONG_EDGE = 1600
        const val RECOGNIZE_TIMEOUT_MS = 20_000L
        const val MAX_TEXT_CHARS = 4_000
    }
}
