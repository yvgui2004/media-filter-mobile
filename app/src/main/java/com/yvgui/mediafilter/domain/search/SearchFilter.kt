package com.yvgui.mediafilter.domain.search

import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

enum class TypeFilter { ALL, IMAGE, VIDEO }

enum class TagMode { ANY, ALL }

data class SearchFilter(
    val query: String = "",
    val tags: Set<String> = emptySet(),
    val tagMode: TagMode = TagMode.ANY,
    val type: TypeFilter = TypeFilter.ALL,
    val screenshotsOnly: Boolean = false,
    val screenRecordingsOnly: Boolean = false,
) {
    val hasNoCriteria: Boolean
        get() = query.isBlank() &&
            tags.isEmpty() &&
            type == TypeFilter.ALL &&
            !screenshotsOnly &&
            !screenRecordingsOnly

    fun withQuery(value: String): SearchFilter = copy(query = value.trim())

    /** Stored in `smart_album.query_json`; URL-encoding keeps arbitrary query text safe. */
    fun encode(): String {
        val encodedTags = tags.sorted().joinToString(",") { encodePart(it) }
        return listOf(
            "q=${encodePart(query)}",
            "tags=$encodedTags",
            "mode=${tagMode.name}",
            "type=${type.name}",
            "shot=$screenshotsOnly",
            "rec=$screenRecordingsOnly",
        ).joinToString("&")
    }

    companion object {
        fun decode(value: String): SearchFilter {
            if (value.isBlank()) return SearchFilter()
            val values = value.split("&").mapNotNull { part ->
                val index = part.indexOf('=')
                if (index <= 0) null else part.substring(0, index) to part.substring(index + 1)
            }.toMap()
            val tags = values["tags"]
                .orEmpty()
                .split(",")
                .filter { it.isNotBlank() }
                .map { decodePart(it) }
                .toSet()
            return SearchFilter(
                query = decodePart(values["q"].orEmpty()),
                tags = tags,
                tagMode = runCatching { TagMode.valueOf(values["mode"].orEmpty()) }
                    .getOrDefault(TagMode.ANY),
                type = runCatching { TypeFilter.valueOf(values["type"].orEmpty()) }
                    .getOrDefault(TypeFilter.ALL),
                screenshotsOnly = values["shot"] == "true",
                screenRecordingsOnly = values["rec"] == "true",
            )
        }

        private fun encodePart(value: String): String =
            URLEncoder.encode(value, StandardCharsets.UTF_8.name())

        private fun decodePart(value: String): String =
            runCatching { URLDecoder.decode(value, StandardCharsets.UTF_8.name()) }
                .getOrDefault(value)
    }
}
