package com.yvgui.mediafilter.data.process

import android.content.Context
import android.graphics.BitmapFactory
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import com.yvgui.mediafilter.domain.model.MediaType
import com.yvgui.mediafilter.domain.process.PreparedItem
import com.yvgui.mediafilter.domain.process.ProcessError
import java.io.File

/**
 * What MediaExtractor can tell us about an input before any output is created. The
 * flags are deliberately conservative: a missing decoder means we reject instead of
 * letting Media3 silently drop the track.
 */
data class InputProbe(
    val exists: Boolean,
    val isVideo: Boolean,
    val hasVideo: Boolean,
    val videoMime: String?,
    val hasAudio: Boolean,
    val audioMime: String?,
    val width: Int,
    val height: Int,
    val durationMs: Long,
    val videoDecodable: Boolean,
    val audioDecodable: Boolean,
    val imageDecodable: Boolean,
    val canEncodeH264: Boolean = true,
    val errorCode: String? = null,
    val errorMessage: String? = null,
) {
    companion object {
        fun missing(code: String, message: String) = InputProbe(
            exists = false,
            isVideo = false,
            hasVideo = false,
            videoMime = null,
            hasAudio = false,
            audioMime = null,
            width = 0,
            height = 0,
            durationMs = 0,
            videoDecodable = false,
            audioDecodable = false,
            imageDecodable = false,
            errorCode = code,
            errorMessage = message,
        )
    }
}

/** Track summary used by the output validator. */
data class TrackSummary(
    val readable: Boolean,
    val hasVideo: Boolean,
    val hasAudio: Boolean,
    val videoMime: String?,
    val audioMime: String?,
    val width: Int,
    val height: Int,
    val durationMs: Long,
    val sizeBytes: Long,
)

/**
 * MediaExtractor based probe for inputs and outputs. Codec availability is checked
 * against the platform's regular decoders, which is what turns FFV1 and similar
 * files into an early "unsupported" instead of a silent track drop inside Media3.
 */
class MediaProbe(private val context: Context) {

    fun probe(item: PreparedItem): InputProbe {
        if (item.mediaType == MediaType.IMAGE.value) return probeImage(item)
        return probeVideo(Uri.parse(item.uri), item.mimeType)
    }

    fun probeFile(file: File, isVideo: Boolean): TrackSummary {
        if (!file.exists() || file.length() <= 0) {
            return TrackSummary(false, false, false, null, null, 0, 0, 0, 0)
        }
        if (!isVideo) {
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            runCatching { BitmapFactory.decodeFile(file.absolutePath, options) }
            val readable = options.outWidth > 0 && options.outHeight > 0
            return TrackSummary(
                readable = readable,
                hasVideo = false,
                hasAudio = false,
                videoMime = null,
                audioMime = null,
                width = options.outWidth.coerceAtLeast(0),
                height = options.outHeight.coerceAtLeast(0),
                durationMs = 0,
                sizeBytes = file.length(),
            )
        }
        return readTracks(file.absolutePath, file.length())
    }

    private fun probeImage(item: PreparedItem): InputProbe {
        val uri = Uri.parse(item.uri)
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        runCatching {
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, options)
            }
        }
        // With inJustDecodeBounds the decode call returns null even on success; only the
        // out dimensions tell us whether the stream could be read.
        val readable = options.outWidth > 0 && options.outHeight > 0
        return InputProbe(
            exists = readable,
            isVideo = false,
            hasVideo = false,
            videoMime = null,
            hasAudio = false,
            audioMime = null,
            width = options.outWidth.coerceAtLeast(0),
            height = options.outHeight.coerceAtLeast(0),
            durationMs = 0,
            videoDecodable = false,
            audioDecodable = false,
            imageDecodable = readable,
            errorCode = if (readable) null else ProcessError.IMAGE_DECODE_FAILED,
            errorMessage = if (readable) null else "图片无法解码",
        )
    }

    private fun probeVideo(uri: Uri, mimeHint: String): InputProbe {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(context, uri, null)
            val summary = readExtractor(extractor, sizeBytes = 0)
            val videoDecodable = summary.videoMime?.let(::hasDecoder) ?: false
            val audioDecodable = summary.audioMime?.let(::hasDecoder) ?: false
            InputProbe(
                exists = true,
                isVideo = true,
                hasVideo = summary.hasVideo,
                videoMime = summary.videoMime ?: mimeHint,
                hasAudio = summary.hasAudio,
                audioMime = summary.audioMime,
                width = summary.width,
                height = summary.height,
                durationMs = summary.durationMs,
                videoDecodable = videoDecodable,
                audioDecodable = audioDecodable,
                imageDecodable = false,
                canEncodeH264 = canEncodeH264(),
            )
        } catch (e: Exception) {
            InputProbe.missing(
                ProcessError.INPUT_UNREADABLE,
                "无法读取文件：${e.message ?: e::class.simpleName}",
            )
        } finally {
            runCatching { extractor.release() }
        }
    }

    private fun readTracks(path: String, sizeBytes: Long): TrackSummary {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(path)
            readExtractor(extractor, sizeBytes)
        } catch (e: Exception) {
            TrackSummary(false, false, false, null, null, 0, 0, 0, sizeBytes)
        } finally {
            runCatching { extractor.release() }
        }
    }

    private fun readExtractor(extractor: MediaExtractor, sizeBytes: Long): TrackSummary {
        var hasVideo = false
        var hasAudio = false
        var videoMime: String? = null
        var audioMime: String? = null
        var width = 0
        var height = 0
        var durationUs = 0L
        for (index in 0 until extractor.trackCount) {
            val format = extractor.getTrackFormat(index)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
            val trackDuration = runCatching {
                format.getLong(MediaFormat.KEY_DURATION)
            }.getOrDefault(0L)
            if (trackDuration > durationUs) durationUs = trackDuration
            when {
                mime.startsWith("video/") -> {
                    if (!hasVideo) {
                        hasVideo = true
                        videoMime = mime
                        width = runCatching { format.getInteger(MediaFormat.KEY_WIDTH) }.getOrDefault(0)
                        height = runCatching { format.getInteger(MediaFormat.KEY_HEIGHT) }.getOrDefault(0)
                    }
                }
                mime.startsWith("audio/") -> {
                    if (!hasAudio) {
                        hasAudio = true
                        audioMime = mime
                    }
                }
            }
        }
        return TrackSummary(
            readable = true,
            hasVideo = hasVideo,
            hasAudio = hasAudio,
            videoMime = videoMime,
            audioMime = audioMime,
            width = width,
            height = height,
            durationMs = if (durationUs > 0) durationUs / 1_000 else 0,
            sizeBytes = sizeBytes,
        )
    }

    private fun hasDecoder(mime: String): Boolean {
        val known = decoders
        // A device that cannot enumerate codecs should not be pre-rejected; Media3 will
        // surface a concrete error when it actually starts.
        return known.isEmpty() || mime in known
    }

    private fun hasEncoder(mime: String): Boolean {
        val known = encoders
        return known.isEmpty() || mime in known
    }

    fun canEncodeH264(): Boolean = hasEncoder(VIDEO_AVC)

    private val decoders: Set<String> by lazy { codecTypes(encoder = false) }

    private val encoders: Set<String> by lazy { codecTypes(encoder = true) }

    private fun codecTypes(encoder: Boolean): Set<String> = runCatching {
        MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
            .asSequence()
            .filter { it.isEncoder == encoder }
            .flatMap { it.supportedTypes.asSequence() }
            .toSet()
    }.getOrDefault(emptySet())

    companion object {
        const val VIDEO_AVC = "video/avc"
        const val VIDEO_HEVC = "video/hevc"
        const val AUDIO_AAC = "audio/mp4a-latm"
        const val AUDIO_OPUS = "audio/opus"

        val REMUX_VIDEO_MIMES = setOf(VIDEO_AVC, VIDEO_HEVC)
        val REMUX_AUDIO_MIMES = setOf(AUDIO_AAC, AUDIO_OPUS)
    }
}
