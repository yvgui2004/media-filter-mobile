package com.yvgui.mediafilter.spike

import android.content.Context
import android.media.MediaMetadataRetriever
import android.os.SystemClock

/** Checks whether platform frame extraction covers the library's videos. */
object VideoSpike {

    data class Result(
        val videos: Int,
        val framesOk: Int,
        val framesTried: Int,
        val elapsedMs: Long,
    )

    fun sample(context: Context, limit: Int = 10): Result {
        val videos = MediaStoreSpike.firstVideos(context, limit)
        var ok = 0
        var tried = 0
        val started = SystemClock.elapsedRealtime()

        for (uri in videos) {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, uri)
                val durationMs = retriever
                    .extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull() ?: 0L
                if (durationMs <= 0L) continue
                for (fraction in listOf(0.15, 0.35, 0.55, 0.75, 0.9)) {
                    tried++
                    val frame = retriever.getFrameAtTime(
                        (durationMs * fraction * 1000).toLong(),
                        MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                    )
                    if (frame != null) {
                        ok++
                        frame.recycle()
                    }
                }
            } catch (_: Exception) {
                // Count this video as failed; the summary shows coverage.
            } finally {
                retriever.release()
            }
        }

        return Result(
            videos = videos.size,
            framesOk = ok,
            framesTried = tried,
            elapsedMs = SystemClock.elapsedRealtime() - started,
        )
    }
}
