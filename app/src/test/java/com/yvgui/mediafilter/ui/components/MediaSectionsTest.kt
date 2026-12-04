package com.yvgui.mediafilter.ui.components

import com.yvgui.mediafilter.domain.model.MediaAsset
import com.yvgui.mediafilter.domain.model.MediaType
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MediaSectionsTest {

    private val today = LocalDate.of(2026, 12, 4)

    @Test
    fun addedSortGroupsByAddedDayAndFallsBackToTaken() {
        val assets = listOf(
            asset(1, taken = at(2026, 12, 1, 9), added = at(2026, 12, 4, 8)),
            asset(2, taken = at(2026, 12, 4, 10), added = 0),
            asset(3, taken = at(2026, 12, 3, 12), added = at(2026, 12, 3, 15)),
        )

        val sections = buildMediaSections(assets, MediaSort.ADDED, today)

        assertEquals(
            listOf(LocalDate.of(2026, 12, 4), LocalDate.of(2026, 12, 3)),
            sections.map { it.date },
        )
        assertEquals(listOf(2, 1), sections.map { it.count })
        assertEquals(listOf("今天添加 · 周五", "昨天添加 · 周四"), sections.map { it.label })
        assertEquals(listOf(2L, 1L), sections[0].assets.map { it.id })
    }

    @Test
    fun modifiedSortUsesModifiedTimeAndLabelsIt() {
        val assets = listOf(
            asset(1, taken = at(2026, 12, 1, 9), modified = at(2026, 12, 4, 20)),
            asset(2, taken = at(2026, 12, 4, 10), modified = at(2026, 12, 2, 10)),
        )

        val sections = buildMediaSections(assets, MediaSort.MODIFIED, today)

        assertEquals(listOf("今天修改 · 周五", "12 月 2 日修改 · 周三"), sections.map { it.label })
        assertEquals(listOf(1L, 2L), sections.flatMap { it.assets }.map { it.id })
    }

    @Test
    fun sizeSortIsOneFlatSectionLargestFirst() {
        val assets = listOf(
            asset(1, taken = at(2026, 12, 4, 9), size = 100),
            asset(2, taken = at(2026, 12, 3, 9), size = 900),
            asset(3, taken = at(2026, 12, 2, 9), size = 500),
        )

        val sections = buildMediaSections(assets, MediaSort.SIZE, today)

        assertEquals(1, sections.size)
        assertNull(sections.single().date)
        assertEquals(listOf(2L, 3L, 1L), sections.single().assets.map { it.id })
    }

    @Test
    fun takenSortKeepsNewestFirstAndInputOrderWithinADay() {
        val assets = listOf(
            asset(1, taken = at(2026, 12, 4, 10)),
            asset(2, taken = at(2026, 12, 4, 9)),
            asset(3, taken = at(2026, 12, 1, 9)),
        )

        val sections = buildMediaSections(assets, MediaSort.TAKEN, today)

        assertEquals(listOf("今天 · 周五", "12 月 1 日 · 周二"), sections.map { it.label })
        assertEquals(listOf(1L, 2L), sections[0].assets.map { it.id })
    }

    private fun at(year: Int, month: Int, day: Int, hour: Int): Long =
        LocalDateTime.of(year, month, day, hour, 0)
            .atZone(ZoneId.systemDefault())
            .toInstant()
            .toEpochMilli()

    private fun asset(
        id: Long,
        taken: Long,
        added: Long = 0,
        modified: Long = 0,
        size: Long = 1_000,
    ): MediaAsset = MediaAsset(
        id = id,
        uri = "content://media/external/images/media/$id",
        type = MediaType.IMAGE,
        displayName = "IMG_$id.jpg",
        mimeType = "image/jpeg",
        sizeBytes = size,
        durationMs = null,
        width = 1080,
        height = 1440,
        dateTakenMs = taken,
        dateAddedMs = added,
        dateModifiedMs = modified,
        bucketId = 1,
        bucketName = "Camera",
        relativePath = "DCIM/Camera/",
        isScreenshot = false,
        isScreenRecording = false,
        orientation = 0,
    )
}
