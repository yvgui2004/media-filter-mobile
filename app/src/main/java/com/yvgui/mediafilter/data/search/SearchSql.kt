package com.yvgui.mediafilter.data.search

import com.yvgui.mediafilter.domain.model.MediaType
import com.yvgui.mediafilter.domain.search.SearchFilter
import com.yvgui.mediafilter.domain.search.TagMode
import com.yvgui.mediafilter.domain.search.TypeFilter

data class SqlQuery(val sql: String, val args: List<String>)

/**
 * Builds the search SQL shared by the search screen, smart-album covers and counts.
 * Query text is always bound as a parameter; only the tag placeholder count is dynamic.
 */
object SearchSql {

    fun select(filter: SearchFilter, limit: Int? = null): SqlQuery {
        val where = whereClause(filter)
        val sql = buildString {
            append(
                "SELECT a.id, a.uri, a.media_type, a.display_name, a.duration_ms, " +
                    "a.size_bytes, a.date_taken_ms, a.date_added_ms, a.date_modified_ms " +
                    "FROM media_asset a WHERE ",
            )
            append(where.first)
            append(" ORDER BY a.date_taken_ms DESC")
            if (limit != null) {
                append(" LIMIT ")
                append(limit.coerceAtLeast(1))
            }
        }
        return SqlQuery(sql, where.second)
    }

    fun count(filter: SearchFilter): SqlQuery {
        val where = whereClause(filter)
        return SqlQuery(
            "SELECT COUNT(*) FROM media_asset a WHERE ${where.first}",
            where.second,
        )
    }

    fun whereClause(filter: SearchFilter): Pair<String, List<String>> {
        val clauses = mutableListOf("a.deleted_at_ms IS NULL")
        val args = mutableListOf<String>()

        val query = filter.query.trim()
        if (query.isNotEmpty()) {
            val like = "%${escapeLike(query)}%"
            clauses += """
                (
                  a.display_name LIKE ? ESCAPE '\'
                  OR IFNULL(a.bucket_name, '') LIKE ? ESCAPE '\'
                  OR IFNULL(a.relative_path, '') LIKE ? ESCAPE '\'
                  OR EXISTS (
                    SELECT 1 FROM asset_tag st
                    JOIN tag stg ON stg.id = st.tag_id
                    WHERE st.asset_id = a.id
                      AND (
                        st.tag_id LIKE ? ESCAPE '\'
                        OR stg.label_zh LIKE ? ESCAPE '\'
                        OR stg.label_en LIKE ? ESCAPE '\'
                      )
                  )
                  OR EXISTS (
                    SELECT 1 FROM asset_text ot
                    WHERE ot.asset_id = a.id AND ot.text LIKE ? ESCAPE '\'
                  )
                )
            """.trimIndent()
            repeat(7) { args += like }
        }

        when (filter.type) {
            TypeFilter.ALL -> Unit
            TypeFilter.IMAGE -> clauses += "a.media_type = ${MediaType.IMAGE.value}"
            TypeFilter.VIDEO -> clauses += "a.media_type = ${MediaType.VIDEO.value}"
        }
        if (filter.screenshotsOnly) clauses += "a.is_screenshot = 1"
        if (filter.screenRecordingsOnly) clauses += "a.is_screen_recording = 1"

        val tags = filter.tags.sorted()
        if (tags.isNotEmpty()) {
            if (filter.tagMode == TagMode.ALL) {
                tags.forEach { tag ->
                    clauses += "EXISTS (SELECT 1 FROM asset_tag ft WHERE ft.asset_id = a.id AND ft.tag_id = ?)"
                    args += tag
                }
            } else {
                val placeholders = tags.joinToString(",") { "?" }
                clauses += "EXISTS (SELECT 1 FROM asset_tag ft WHERE ft.asset_id = a.id AND ft.tag_id IN ($placeholders))"
                args += tags
            }
        }

        return clauses.joinToString(" AND ") to args
    }

    internal fun escapeLike(value: String): String = value
        .replace("\\", "\\\\")
        .replace("%", "\\%")
        .replace("_", "\\_")
}
