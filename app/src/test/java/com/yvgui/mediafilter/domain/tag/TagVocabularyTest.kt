package com.yvgui.mediafilter.domain.tag

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TagVocabularyTest {

    @Test
    fun mapsCocoNamesToBuiltInTags() {
        val tags = TagVocabulary.tagsFor(
            listOf("person", "tv", "laptop", "cell phone", "pizza", "cat", "dog", "bus"),
        )
        assertEquals(
            setOf("person", "screen", "computer", "phone", "food", "cat", "dog", "car"),
            tags,
        )
    }

    @Test
    fun ignoresUnknownCocoNames() {
        assertTrue(TagVocabulary.tagsFor(listOf("traffic light", "zebra")).isEmpty())
    }

    @Test
    fun everyBuiltInTagHasAVocabularyEntry() {
        val builtInIds = TagVocabulary.BUILT_IN_TAGS.map { it.id }.toSet()
        assertEquals(8, builtInIds.size)
        assertEquals(setOf("person", "screen", "computer", "phone", "food", "cat", "dog", "car"), builtInIds)
    }

    @Test
    fun stateHasNoWorkWhenQueueIsEmpty() {
        assertFalse(TaggingState(total = 0).hasWork)
    }

    @Test
    fun stateReportsProgressAndWork() {
        val state = TaggingState(pending = 4, active = 1, done = 5, failed = 1, total = 11)
        assertTrue(state.hasWork)
        assertEquals(5, state.remaining)
        assertEquals(6f / 11f, state.progress, 0.0001f)
    }
}
