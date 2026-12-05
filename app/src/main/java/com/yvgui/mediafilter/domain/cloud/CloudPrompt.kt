package com.yvgui.mediafilter.domain.cloud

import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

/**
 * Prompt construction and response parsing for the OpenAI-compatible tagging request.
 * Everything here is pure JVM code; the network layer only moves bytes.
 */
object CloudPrompt {

    const val SYSTEM_PROMPT =
        "你是照片内容标注器。只输出 JSON，不要解释。" +
            "格式：{\"tags\":[{\"name\":\"标签\",\"confidence\":0.0}]}。" +
            "name 必须从候选词表里选，最多 5 个；confidence 低于 0.5 的不要输出。"

    /** Built-in labels first, then custom labels; case-insensitive de-duplication. */
    fun vocabulary(builtIn: List<String>, custom: List<String>): List<String> {
        val seen = HashSet<String>()
        return (builtIn + custom)
            .map { it.trim() }
            .filter { it.isNotEmpty() && seen.add(it.lowercase(Locale.ROOT)) }
    }

    fun userPrompt(vocabulary: List<String>, frameCount: Int): String {
        val list = vocabulary.joinToString("、")
        return if (frameCount > 1) {
            "候选词表：$list\n以下两帧来自同一段视频，请综合两帧内容标注。"
        } else {
            "候选词表：$list\n请标注这张图片。"
        }
    }

    /** Parses `choices[0].message.content` and returns at most five whitelisted labels. */
    fun parseResponse(content: String?, vocabulary: List<String>): List<CloudTag> {
        if (content.isNullOrBlank()) return emptyList()
        val text = stripCodeFence(content).trim()
        if (text.isEmpty()) return emptyList()
        val parsed = runCatching { JSONTokener(text).nextValue() }.getOrNull()
        val root = when (parsed) {
            is JSONObject, is JSONArray -> parsed
            else -> runCatching { parseEmbeddedJson(text) }.getOrNull() ?: return emptyList()
        }
        val array = when (root) {
            is JSONObject -> root.optJSONArray("tags") ?: return emptyList()
            is JSONArray -> root
            else -> return emptyList()
        }
        return parseTags(array, vocabulary)
    }

    /** Accepts a `tags` array directly; used by tests and by the lenient parser above. */
    fun parseTags(array: JSONArray, vocabulary: List<String>): List<CloudTag> {
        val allowed = vocabulary.associateBy { it.lowercase(Locale.ROOT) }
        val best = LinkedHashMap<String, CloudTag>()
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            val rawName = item.optString("name", "").trim()
            if (rawName.isEmpty()) continue
            val name = allowed[rawName.lowercase(Locale.ROOT)] ?: continue
            var confidence = item.optDouble("confidence", Double.NaN)
            if (confidence.isNaN()) confidence = 0.0
            if (confidence > 1.0) confidence /= 100.0
            confidence = confidence.coerceIn(0.0, 1.0)
            if (confidence < 0.5) continue
            val tag = CloudTag(name, confidence.toFloat())
            val existing = best[name]
            if (existing == null || tag.confidence > existing.confidence) best[name] = tag
        }
        return best.values
            .sortedByDescending { it.confidence }
            .take(5)
    }

    private fun stripCodeFence(raw: String): String {
        val trimmed = raw.trim()
        if (!trimmed.startsWith("```")) return trimmed
        val firstNewline = trimmed.indexOf('\n')
        if (firstNewline < 0) {
            return trimmed.removePrefix("```").removeSuffix("```").trim()
        }
        val body = trimmed.substring(firstNewline + 1)
        val closing = body.lastIndexOf("```")
        return if (closing >= 0) body.substring(0, closing) else body
    }

    /** Some models wrap the object in prose; try the outermost braces as a fallback. */
    private fun parseEmbeddedJson(text: String): Any? {
        val start = text.indexOf('{')
        val end = text.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        return JSONTokener(text.substring(start, end + 1)).nextValue()
    }
}
