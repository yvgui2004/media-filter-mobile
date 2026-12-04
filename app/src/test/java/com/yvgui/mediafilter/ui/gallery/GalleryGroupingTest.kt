package com.yvgui.mediafilter.ui.gallery

import com.yvgui.mediafilter.domain.model.MediaAsset
import com.yvgui.mediafilter.domain.model.MediaType
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

class GalleryGroupingTest {

    private val today = LocalDate.of(2026, 12, 4)

    @Test
    fun groupsByLocalDayNewestFirstAndKeepsInputOrder() {
        val assets = listOf(
            asset(id = 1, at = LocalDateTime.of(2026, 12, 4, 10, 0)),
            asset(id = 2, at = LocalDateTime.of(2026, 12, 4, 9, 0)),
            asset(id = 3, at = LocalDateTime.of(2026, 12, 3, 23, 0)),
            asset(id = 4, at = LocalDateTime.of(2026, 12, 1, 8, 0)),
        )

        val sections = groupByDay(assets, today)

        assertEquals(
            listOf(LocalDate.of(2026, 12, 4), LocalDate.of(2026, 12, 3), LocalDate.of(2026, 12, 1)),
            sections.map { it.date },
        )
        assertEquals(listOf(2, 1, 1), sections.map { it.count })
        assertEquals(listOf(1L, 2L), sections[0].assets.map { it.id })
    }

    @Test
    fun labelsTodayYesterdayAndOlderDates() {
        val assets = listOf(
            asset(1, LocalDateTime.of(2026, 12, 4, 10, 0)),
            asset(2, LocalDateTime.of(2026, 12, 3, 10, 0)),
            asset(3, LocalDateTime.of(2026, 12, 1, 10, 0)),
            asset(4, LocalDateTime.of(2025, 12, 31, 10, 0)),
        )

        val labels = groupByDay(assets, today).map { it.label }

        assertEquals(
            listOf(
                "今天 · 周五",
                "昨天 · 周四",
                "12 月 1 日 · 周二",
                "2025 年 12 月 31 日 · 周三",
            ),
            labels,
        )
    }

    @Test
    fun emptyInputHasNoSections() {
        assertEquals(emptyList<GallerySection>(), groupByDay(emptyList(), today))
    }

    private fun asset(id: Long, at: LocalDateTime): MediaAsset = MediaAsset(
        id = id,
        uri = "content://media/external/images/media/$id",
        type = MediaType.IMAGE,
        displayName = "IMG_$id.jpg",
        mimeType = "image/jpeg",
        sizeBytes = 1_000,
        durationMs = null,
        width = 1080,
        height = 1440,
        dateTakenMs = at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(),
        dateModifiedMs = 0,
        bucketId = 1,
        bucketName = "Camera",
        relativePath = "DCIM/Camera/",
        isScreenshot = false,
        isScreenRecording = false,
        orientation = 0,
    )
}
