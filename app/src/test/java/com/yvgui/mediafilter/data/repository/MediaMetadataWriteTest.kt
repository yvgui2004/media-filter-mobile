package com.yvgui.mediafilter.data.repository

import com.yvgui.mediafilter.data.db.MediaAssetEntity
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaMetadataWriteTest {

    private val fresh = entity()

    @Test
    fun unchangedMetadataDoesNotNeedWrite() {
        assertFalse(needsMetadataWrite(fresh, entity()))
    }

    @Test
    fun tagOnlyChangesDoNotNeedWrite() {
        val tagged = entity(tagStatus = 2, taggedAtMs = 123_456)
        assertFalse(needsMetadataWrite(fresh, tagged))
    }

    @Test
    fun metadataChangesNeedWrite() {
        assertTrue(needsMetadataWrite(fresh.copy(sizeBytes = 1_001), fresh))
        assertTrue(needsMetadataWrite(fresh.copy(dateModifiedMs = 2_001), fresh))
        assertTrue(needsMetadataWrite(fresh.copy(dateTakenMs = 1_001), fresh))
        assertTrue(needsMetadataWrite(fresh.copy(relativePath = "Pictures/"), fresh))
        assertTrue(needsMetadataWrite(fresh.copy(width = null), fresh))
        assertTrue(needsMetadataWrite(fresh.copy(isScreenshot = true), fresh))
        assertTrue(needsMetadataWrite(fresh.copy(orientation = 90), fresh))
    }

    @Test
    fun newOrSoftDeletedRowsNeedWrite() {
        assertTrue(needsMetadataWrite(fresh, null))
        assertTrue(needsMetadataWrite(fresh, entity(deletedAtMs = 5)))
    }

    private fun entity(
        id: Long = 1,
        uri: String = "content://media/external/images/media/1",
        mediaType: Int = 1,
        displayName: String = "IMG_1.jpg",
        mime: String = "image/jpeg",
        sizeBytes: Long = 1_000,
        durationMs: Long? = null,
        width: Int? = 1080,
        height: Int? = 1440,
        dateTakenMs: Long = 1_000,
        dateModifiedMs: Long = 2_000,
        bucketId: Long? = 10,
        bucketName: String? = "Camera",
        relativePath: String? = "DCIM/Camera/",
        isScreenshot: Boolean = false,
        isScreenRecording: Boolean = false,
        orientation: Int = 0,
        tagStatus: Int = 0,
        taggedAtMs: Long? = null,
        deletedAtMs: Long? = null,
    ): MediaAssetEntity = MediaAssetEntity(
        id = id,
        uri = uri,
        mediaType = mediaType,
        displayName = displayName,
        mime = mime,
        sizeBytes = sizeBytes,
        durationMs = durationMs,
        width = width,
        height = height,
        dateTakenMs = dateTakenMs,
        dateModifiedMs = dateModifiedMs,
        bucketId = bucketId,
        bucketName = bucketName,
        relativePath = relativePath,
        isScreenshot = isScreenshot,
        isScreenRecording = isScreenRecording,
        orientation = orientation,
        tagStatus = tagStatus,
        taggedAtMs = taggedAtMs,
        deletedAtMs = deletedAtMs,
    )
}
