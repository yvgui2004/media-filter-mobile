package com.yvgui.mediafilter.domain.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchFilterTest {

    @Test
    fun roundTripsTextTagsAndFlags() {
        val filter = SearchFilter(
            query = "猫 & 100%_x\n第二行",
            tags = setOf("cat", "food"),
            tagMode = TagMode.ALL,
            type = TypeFilter.VIDEO,
            screenshotsOnly = true,
            screenRecordingsOnly = true,
        )
        assertEquals(filter, SearchFilter.decode(filter.encode()))
    }

    @Test
    fun decodesEmptyAndMalformedValues() {
        assertEquals(SearchFilter(), SearchFilter.decode(""))
        assertEquals(SearchFilter(), SearchFilter.decode("q=&tags=&mode=??&type=??"))
    }

    @Test
    fun emptyCriteriaIgnoresBlankQuery() {
        assertTrue(SearchFilter(query = "   ").hasNoCriteria)
        assertFalse(SearchFilter(tags = setOf("cat")).hasNoCriteria)
        assertFalse(SearchFilter(screenshotsOnly = true).hasNoCriteria)
    }
}
