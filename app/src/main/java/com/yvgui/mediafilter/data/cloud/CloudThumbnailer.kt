package com.yvgui.mediafilter.data.cloud

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.FFmpegKitConfig
import com.arthenica.ffmpegkit.ReturnCode
import com.yvgui.mediafilter.data.db.MediaAssetEntity
import com.yvgui.mediafilter.domain.cloud.CLOUD_THUMB_LONG_EDGE
import com.yvgui.mediafilter.domain.cloud.CLOUD_THUMB_MAX_BYTES
import com.yvgui.mediafilter.domain.cloud.CLOUD_THUMB_QUALITY
import com.yvgui.mediafilter.domain.model.MediaType
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Re-encodes one image or two video frames as bare JPEG bytes. Only pixels leave the
 * device: ImageDecoder/MediaMetadataRetriever strip EXIF, GPS, filenames and paths.
 * Frames stay in memory; nothing is written to cache.
 */
class CloudThumbnailer(context: Context) {

    private val appContext = context.applicationContext

    /** @throws IOException when the source cannot be decoded. */
    fun frames(asset: MediaAssetEntity): List<ByteArray> {
        val uri = Uri.parse(asset.uri)
        return if (asset.mediaType == MediaType.VIDEO.value) {
            videoFrames(uri, asset.durationMs)
        } else {
            listOf(compress(decodeImage(uri) ?: throw IOException("图片无法解码")))
        }
    }

    private fun decodeImage(uri: Uri): Bitmap? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val source = ImageDecoder.createSource(appContext.contentResolver, uri)
            return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val width = info.size.width
                val height = info.size.height
                scaleTarget(width, height)?.let { (targetWidth, targetHeight) ->
                    decoder.setTargetSize(targetWidth, targetHeight)
                }
            }
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        appContext.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, bounds)
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        val largest = max(bounds.outWidth, bounds.outHeight)
        while (largest / (sample * 2) >= CLOUD_THUMB_LONG_EDGE) sample *= 2
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = appContext.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, options)
        } ?: return null
        return scaleDown(decoded)
    }

    private fun videoFrames(uri: Uri, durationHint: Long?): List<ByteArray> {
        val platform = runCatching { platformVideoFrames(uri, durationHint) }.getOrNull()
        if (!platform.isNullOrEmpty()) return platform
        // FFV1 and similar codecs are not in the platform decoder. FFmpegKit covers them
        // on arm64; the temp JPEG is deleted before this method returns.
        return ffmpegVideoFrames(uri, durationHint)
            ?: throw IOException("视频无法抽帧")
    }

    private fun platformVideoFrames(uri: Uri, durationHint: Long?): List<ByteArray> {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(appContext, uri)
            val duration = retriever
                .extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()
                ?.takeIf { it > 0 }
                ?: durationHint?.takeIf { it > 0 }
                ?: throw IOException("视频时长未知")
            val result = ArrayList<ByteArray>(2)
            for (fraction in VIDEO_FRACTIONS) {
                val timestampUs = (duration * fraction).toLong() * 1_000
                val raw = retriever.getFrameAtTime(
                    timestampUs,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                ) ?: retriever.getFrameAtTime(
                    timestampUs,
                    MediaMetadataRetriever.OPTION_CLOSEST,
                ) ?: continue
                val frame = scaleDown(raw)
                if (frame !== raw) raw.recycle()
                result += compress(frame)
                frame.recycle()
            }
            if (result.isEmpty()) throw IOException("视频无法抽帧")
            return result
        } catch (e: IOException) {
            throw e
        } catch (e: RuntimeException) {
            throw IOException("视频无法读取", e)
        } finally {
            runCatching { retriever.release() }
        }
    }

    /** Extracts the same two fractions through FFmpeg, then deletes the temp JPEGs. */
    private fun ffmpegVideoFrames(uri: Uri, durationHint: Long?): List<ByteArray>? {
        val duration = durationHint?.takeIf { it > 0 } ?: 1_000L
        val cache = File(appContext.cacheDir, "cloud").apply { mkdirs() }
        val result = ArrayList<ByteArray>(2)
        try {
            for (fraction in VIDEO_FRACTIONS) {
                // A SAF read parameter is bound to one session; reusing it makes the
                // second session fail immediately, so open a fresh handle per frame.
                val input = runCatching {
                    FFmpegKitConfig.getSafParameterForRead(appContext, uri)
                }.getOrNull() ?: return null
                val out = File.createTempFile("frame_", ".jpg", cache)
                val seconds = String.format(Locale.US, "%.3f", duration * fraction / 1000.0)
                val session = FFmpegKit.executeWithArguments(
                    arrayOf(
                        "-y",
                        "-ss", seconds,
                        "-i", input,
                        "-frames:v", "1",
                        "-vf",
                        "scale=w='min(iw,768)':h='min(ih,768)':force_original_aspect_ratio=decrease",
                        "-q:v", "3",
                        out.absolutePath,
                    ),
                )
                if (!ReturnCode.isSuccess(session.returnCode)) {
                    out.delete()
                    continue
                }
                val bitmap = BitmapFactory.decodeFile(out.absolutePath)
                out.delete()
                if (bitmap == null) continue
                val frame = scaleDown(bitmap)
                if (frame !== bitmap) bitmap.recycle()
                result += compress(frame)
                frame.recycle()
            }
        } catch (_: Throwable) {
            // Missing FFmpeg ABI, codec or storage: report the generic frame error.
            return null
        } finally {
            runCatching { cache.listFiles()?.forEach { it.delete() } }
        }
        return result.ifEmpty { null }
    }

    private fun scaleDown(bitmap: Bitmap): Bitmap {
        val (targetWidth, targetHeight) = scaleTarget(bitmap.width, bitmap.height)
            ?: return bitmap
        return Bitmap.createScaledBitmap(bitmap, targetWidth, targetHeight, true)
    }

    private fun scaleTarget(width: Int, height: Int): Pair<Int, Int>? {
        val largest = max(width, height)
        if (largest <= 0 || largest <= CLOUD_THUMB_LONG_EDGE) return null
        val scale = CLOUD_THUMB_LONG_EDGE.toFloat() / largest
        return Pair(
            (width * scale).roundToInt().coerceAtLeast(1),
            (height * scale).roundToInt().coerceAtLeast(1),
        )
    }

    private fun compress(bitmap: Bitmap): ByteArray {
        var quality = CLOUD_THUMB_QUALITY
        while (true) {
            val bytes = ByteArrayOutputStream().use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
                out.toByteArray()
            }
            if (bytes.size <= CLOUD_THUMB_MAX_BYTES || quality <= 50) return bytes
            quality -= 10
        }
    }

    private companion object {
        val VIDEO_FRACTIONS = listOf(0.3f, 0.7f)
    }
}
