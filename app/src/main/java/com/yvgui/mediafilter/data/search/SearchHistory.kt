package com.yvgui.mediafilter.data.search

import android.content.Context
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

class SearchHistory(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(): List<String> =
        prefs.getString(KEY_RECENT, "")
            .orEmpty()
            .split('\n')
            .filter { it.isNotBlank() }
            .map { decode(it) }

    fun add(query: String): List<String> {
        val clean = query.trim()
        if (clean.isEmpty()) return load()
        val updated = (listOf(clean) + load().filter { it != clean }).take(MAX_RECENT)
        prefs.edit()
            .putString(KEY_RECENT, updated.joinToString("\n") { encode(it) })
            .apply()
        return updated
    }

    fun clear() {
        prefs.edit().remove(KEY_RECENT).apply()
    }

    private fun encode(value: String): String =
        URLEncoder.encode(value, StandardCharsets.UTF_8.name())

    private fun decode(value: String): String =
        runCatching { URLDecoder.decode(value, StandardCharsets.UTF_8.name()) }
            .getOrDefault(value)

    private companion object {
        const val PREFS_NAME = "search_history"
        const val KEY_RECENT = "recent"
        const val MAX_RECENT = 5
    }
}
