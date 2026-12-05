package com.yvgui.mediafilter.data.process

import com.yvgui.mediafilter.domain.process.ProcessError
import com.yvgui.mediafilter.domain.process.ProcessKind
import com.yvgui.mediafilter.domain.process.ProcessPreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProcessRoutingTest {

    private fun video(
        mime: String? = "video/avc",
        height: Int = 1920,
        audioMime: String? = "audio/mp4a-latm",
        videoDecodable: Boolean = true,
        audioDecodable: Boolean = true,
        canEncode: Boolean = true,
    ) = InputProbe(
        exists = true,
        isVideo = true,
        hasVideo = mime != null,
        videoMime = mime,
        hasAudio = audioMime != null,
        audioMime = audioMime,
        width = 1080,
        height = height,
        durationMs = 30_000,
        videoDecodable = videoDecodable,
        audioDecodable = audioDecodable,
        imageDecodable = false,
        canEncodeH264 = canEncode,
    )

    private fun image() = InputProbe(
        exists = true,
        isVideo = false,
        hasVideo = false,
        videoMime = null,
        hasAudio = false,
        audioMime = null,
        width = 4000,
        height = 3000,
        durationMs = 0,
        videoDecodable = false,
        audioDecodable = false,
        imageDecodable = true,
    )

    @Test
    fun `compress downscales only when source is larger`() {
        val big = ProcessRouting.decide(video(height = 1920), ProcessKind.COMPRESS, ProcessPreset.P720)
        assertEquals(RouteDecision.Compress(720), big)

        val small = ProcessRouting.decide(video(height = 480), ProcessKind.COMPRESS, ProcessPreset.P720)
        assertEquals(RouteDecision.Compress(null), small)
    }

    @Test
    fun `ffv1 is rejected before creating output`() {
        val probe = video(mime = "video/x-ffv1", videoDecodable = false)
        val route = ProcessRouting.decide(probe, ProcessKind.COMPRESS, ProcessPreset.P720)
        assertTrue(route is RouteDecision.Reject)
        assertEquals(ProcessError.UNSUPPORTED_VIDEO_CODEC, (route as RouteDecision.Reject).code)
    }

    @Test
    fun `missing decoder for audio rejects compress`() {
        val probe = video(audioMime = "audio/unknown", audioDecodable = false)
        val route = ProcessRouting.decide(probe, ProcessKind.COMPRESS, ProcessPreset.P720)
        assertTrue(route is RouteDecision.Reject)
        assertEquals(ProcessError.UNSUPPORTED_AUDIO_CODEC, (route as RouteDecision.Reject).code)
    }

    @Test
    fun `missing H264 encoder rejects compress`() {
        val probe = video(canEncode = false)
        val route = ProcessRouting.decide(probe, ProcessKind.COMPRESS, ProcessPreset.P720)
        assertTrue(route is RouteDecision.Reject)
        assertEquals(ProcessError.UNSUPPORTED_ENCODER, (route as RouteDecision.Reject).code)
    }

    @Test
    fun `remux allows h264 or hevc with aac or opus`() {
        assertEquals(
            RouteDecision.Remux,
            ProcessRouting.decide(video(mime = "video/avc"), ProcessKind.REMUX, ProcessPreset.P720),
        )
        assertEquals(
            RouteDecision.Remux,
            ProcessRouting.decide(
                video(mime = "video/hevc", audioMime = "audio/opus"),
                ProcessKind.REMUX,
                ProcessPreset.P720,
            ),
        )
    }

    @Test
    fun `remux rejects vp9 and pcm`() {
        val vp9 = ProcessRouting.decide(
            video(mime = "video/x-vnd.on2.vp9", audioMime = "audio/opus"),
            ProcessKind.REMUX,
            ProcessPreset.P720,
        )
        assertTrue(vp9 is RouteDecision.Reject)
        assertEquals(ProcessError.NOT_REMUXABLE, (vp9 as RouteDecision.Reject).code)

        val pcm = ProcessRouting.decide(
            video(mime = "video/avc", audioMime = "audio/raw"),
            ProcessKind.REMUX,
            ProcessPreset.P720,
        )
        assertTrue(pcm is RouteDecision.Reject)
        assertEquals(ProcessError.NOT_REMUXABLE, (pcm as RouteDecision.Reject).code)
    }

    @Test
    fun `remux rejects images but compress accepts them`() {
        val remux = ProcessRouting.decide(image(), ProcessKind.REMUX, ProcessPreset.P720)
        assertTrue(remux is RouteDecision.Reject)
        assertEquals(ProcessError.NOT_VIDEO, (remux as RouteDecision.Reject).code)

        assertEquals(
            RouteDecision.Compress(null),
            ProcessRouting.decide(image(), ProcessKind.COMPRESS, ProcessPreset.P720),
        )
    }

    @Test
    fun `video without video track is rejected`() {
        val probe = video(mime = null)
        val route = ProcessRouting.decide(probe, ProcessKind.COMPRESS, ProcessPreset.P720)
        assertTrue(route is RouteDecision.Reject)
        assertEquals(ProcessError.UNSUPPORTED_VIDEO_CODEC, (route as RouteDecision.Reject).code)
    }

    @Test
    fun `estimate uses ranges and never guarantees an exact size`() {
        val hundredMb = 100L * 1024 * 1024
        val range = ProcessEstimate.itemRange(
            inputBytes = hundredMb,
            preset = ProcessPreset.P720,
            kind = ProcessKind.COMPRESS,
            isImage = false,
            sourceHeight = 1920,
        )
        assertEquals(hundredMb * 45 / 100, range.first)
        assertEquals(hundredMb * 70 / 100, range.last)

        val remux = ProcessEstimate.itemRange(
            inputBytes = hundredMb,
            preset = ProcessPreset.P720,
            kind = ProcessKind.REMUX,
            isImage = false,
            sourceHeight = 1920,
        )
        assertTrue(remux.first < hundredMb && remux.last > hundredMb)
    }
}

class OutputValidatorTest {

    private fun output(
        hasVideo: Boolean = true,
        hasAudio: Boolean = true,
        durationMs: Long = 30_000,
        sizeBytes: Long = 1_000,
        readable: Boolean = true,
    ) = TrackSummary(
        readable = readable,
        hasVideo = hasVideo,
        hasAudio = hasAudio,
        videoMime = if (hasVideo) "video/avc" else null,
        audioMime = if (hasAudio) "audio/mp4a-latm" else null,
        width = 1280,
        height = 720,
        durationMs = durationMs,
        sizeBytes = sizeBytes,
    )

    @Test
    fun `missing video track deletes the product`() {
        val result = OutputValidator.validateVideo(true, true, 30_000, output(hasVideo = false))
        assertFalse(result.ok)
        assertEquals(ProcessError.OUTPUT_MISSING_VIDEO, result.code)
        assertTrue(result.deleteOutput)
    }

    @Test
    fun `missing audio track deletes the product`() {
        val result = OutputValidator.validateVideo(true, true, 30_000, output(hasAudio = false))
        assertFalse(result.ok)
        assertEquals(ProcessError.OUTPUT_MISSING_AUDIO, result.code)
        assertTrue(result.deleteOutput)
    }

    @Test
    fun `input without audio does not require audio in output`() {
        val result = OutputValidator.validateVideo(
            inputHasVideo = true,
            inputHasAudio = false,
            inputDurationMs = 30_000,
            output = output(hasAudio = false),
        )
        assertTrue(result.ok)
    }

    @Test
    fun `unreadable output is deleted`() {
        val result = OutputValidator.validateVideo(
            true,
            false,
            30_000,
            output(readable = false, sizeBytes = 0),
        )
        assertFalse(result.ok)
        assertEquals(ProcessError.OUTPUT_UNREADABLE, result.code)
        assertTrue(result.deleteOutput)
    }

    @Test
    fun `duration mismatch fails but keeps the product`() {
        val result = OutputValidator.validateVideo(true, true, 30_000, output(durationMs = 20_000))
        assertFalse(result.ok)
        assertEquals(ProcessError.OUTPUT_DURATION_MISMATCH, result.code)
        assertFalse(result.deleteOutput)
    }

    @Test
    fun `small duration delta within two seconds is accepted`() {
        val result = OutputValidator.validateVideo(true, true, 10_000, output(durationMs = 11_500))
        assertTrue(result.ok)
    }
}
