package com.yvgui.mediafilter.data.search

import com.yvgui.mediafilter.domain.search.SearchFilter
import com.yvgui.mediafilter.domain.search.TagMode
import com.yvgui.mediafilter.domain.search.TypeFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchSqlTest {

    @Test
    fun textSearchBindsSevenEscapedArguments() {
        val query = SearchSql.whereClause(SearchFilter(query = "50%_猫"))
        assertEquals(7, query.second.size)
        assertTrue(query.second.all { it == "%50\\%\\_猫%" })
        assertTrue(query.first.contains("ESCAPE '\\'"))
        assertTrue(query.first.contains("FROM asset_text ot"))
    }

    @Test
    fun typeAndScreenshotFiltersBecomeClauses() {
        val query = SearchSql.whereClause(
            SearchFilter(type = TypeFilter.VIDEO, screenshotsOnly = true),
        )
        assertTrue(query.first.contains("a.media_type = 2"))
        assertTrue(query.first.contains("a.is_screenshot = 1"))
        assertTrue(query.second.isEmpty())
    }

    @Test
    fun tagAnyUsesOneInClauseAndAllUsesOneExistsPerTag() {
        val any = SearchSql.whereClause(
            SearchFilter(tags = setOf("cat", "dog"), tagMode = TagMode.ANY),
        )
        assertEquals(listOf("cat", "dog"), any.second)
        assertTrue(any.first.contains("IN (?,?)"))

        val all = SearchSql.whereClause(
            SearchFilter(tags = setOf("cat", "dog"), tagMode = TagMode.ALL),
        )
        assertEquals(2, all.second.size)
        assertEquals(2, Regex("EXISTS \\(SELECT 1 FROM asset_tag ft").findAll(all.first).count())
    }

    @Test
    fun selectAppliesLimitAndCountDoesNot() {
        val filter = SearchFilter(tags = setOf("food"))
        assertTrue(SearchSql.select(filter, limit = 4).sql.endsWith("LIMIT 4"))
        assertTrue(SearchSql.count(filter).sql.startsWith("SELECT COUNT(*)"))
    }

    @Test
    fun selectReadsOnlyGridColumns() {
        val sql = SearchSql.select(SearchFilter()).sql
        assertTrue(sql.contains("a.id, a.uri, a.media_type, a.display_name, a.duration_ms"))
        assertTrue(sql.contains("a.size_bytes"))
        assertTrue(sql.contains("a.date_added_ms"))
        assertFalse(sql.contains("a.*"))
    }

    @Test
    fun emptyFilterReturnsAllActiveRows() {
        val query = SearchSql.select(SearchFilter())
        assertEquals("a.deleted_at_ms IS NULL", query.sql.substringAfter("WHERE ").substringBefore(" ORDER BY"))
        assertTrue(query.args.isEmpty())
    }
}
