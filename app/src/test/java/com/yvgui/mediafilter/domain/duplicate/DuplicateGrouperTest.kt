package com.yvgui.mediafilter.domain.duplicate

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DuplicateGrouperTest {

    private fun entry(id: Long, hash: Long, aspect: Int = 1000, pixels: Long = 1_000_000) =
        HashEntry(assetId = id, hash = hash, aspectMilli = aspect, pixelCount = pixels)

    @Test
    fun groupsOnlyWhenAtLeastThreeImagesAreClose() {
        val two = listOf(entry(1, 0L), entry(2, 0L))
        assertTrue(DuplicateGrouper.group(two).isEmpty())

        val three = listOf(entry(1, 0L), entry(2, 0L), entry(3, 0L))
        val groups = DuplicateGrouper.group(three)
        assertEquals(1, groups.size)
        assertEquals(3, groups.first().assetIds.size)
        assertTrue(groups.first().exact)
    }

    @Test
    fun ignoresImagesBeyondHammingThreshold() {
        // Nine low bits set: one more than the threshold.
        val far = (1L shl 9) - 1
        val groups = DuplicateGrouper.group(
            listOf(entry(1, 0L), entry(2, far), entry(3, 0L), entry(4, 0L)),
        )
        assertEquals(1, groups.size)
        assertEquals(listOf(1L, 3L, 4L).sorted(), groups.first().assetIds.sorted())
    }

    @Test
    fun rejectsDifferentAspectRatios() {
        val groups = DuplicateGrouper.group(
            listOf(
                entry(1, 0L, aspect = 1000), // 1:1
                entry(2, 0L, aspect = 1778), // 16:9
                entry(3, 0L, aspect = 1000),
            ),
        )
        assertTrue(groups.isEmpty())
    }

    @Test
    fun doesNotChainThroughIntermediateImages() {
        // rep=0, mid has 8 bits, far has 16 bits; far is within 8 of mid but
        // not within 8 of the representative, so it must stay out.
        val rep = 0L
        val mid = (1L shl 8) - 1
        val far = (1L shl 16) - 1
        val groups = DuplicateGrouper.group(
            listOf(entry(1, rep), entry(2, mid), entry(3, far), entry(4, rep)),
        )
        assertEquals(1, groups.size)
        assertEquals(setOf(1L, 2L, 4L), groups.first().assetIds.toSet())
    }

    @Test
    fun representativeIsTheHighestResolutionImage() {
        val groups = DuplicateGrouper.group(
            listOf(
                entry(1, 0L, pixels = 100),
                entry(2, 0L, pixels = 900),
                entry(3, 0L, pixels = 400),
            ),
        )
        assertEquals(2L, groups.first().representativeId)
    }
}
