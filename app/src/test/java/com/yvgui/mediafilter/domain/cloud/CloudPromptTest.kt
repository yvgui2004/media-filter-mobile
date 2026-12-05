package com.yvgui.mediafilter.domain.cloud

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudPromptTest {

    private val vocabulary = listOf("人物", "屏幕", "电脑", "手机", "食物", "猫", "狗", "车", "手办")

    @Test
    fun vocabularyTrimsDedupesAndKeepsOrder() {
        val result = CloudPrompt.vocabulary(
            builtIn = listOf(" 人物 ", "猫", ""),
            custom = listOf("人物", "手办", "手办"),
        )
        assertEquals(listOf("人物", "猫", "手办"), result)
    }

    @Test
    fun parsesPlainJson() {
        val content = """{"tags":[{"name":"猫","confidence":0.92},{"name":"狗","confidence":0.61}]}"""
        val tags = CloudPrompt.parseResponse(content, vocabulary)
        assertEquals(listOf("猫", "狗"), tags.map { it.name })
        assertEquals(0.92f, tags[0].confidence, 0.001f)
    }

    @Test
    fun stripsCodeFence() {
        val content = """
            ```json
            {"tags":[{"name":"手办","confidence":0.88}]}
            ```
        """.trimIndent()
        assertEquals(listOf("手办"), CloudPrompt.parseResponse(content, vocabulary).map { it.name })
    }

    @Test
    fun extractsJsonFromProse() {
        val content = "结果如下： {\"tags\":[{\"name\":\"车\",\"confidence\":0.7}]} 完毕"
        assertEquals(listOf("车"), CloudPrompt.parseResponse(content, vocabulary).map { it.name })
    }

    @Test
    fun dropsUnknownLabelsAndLowConfidence() {
        val content = """{"tags":[
            {"name":"不存在","confidence":0.99},
            {"name":"猫","confidence":0.49},
            {"name":"狗","confidence":0.5}
        ]}"""
        val tags = CloudPrompt.parseResponse(content, vocabulary)
        assertEquals(listOf("狗"), tags.map { it.name })
        assertEquals(0.5f, tags[0].confidence, 0.001f)
    }

    @Test
    fun normalizesPercentageConfidenceAndBounds() {
        val content = """{"tags":[
            {"name":"猫","confidence":92},
            {"name":"狗","confidence":-3},
            {"name":"车","confidence":180}
        ]}"""
        val tags = CloudPrompt.parseResponse(content, vocabulary)
        assertEquals(listOf("车", "猫"), tags.map { it.name })
        assertEquals(1f, tags[0].confidence, 0.001f)
        assertEquals(0.92f, tags[1].confidence, 0.001f)
    }

    @Test
    fun keepsHighestConfidencePerNameAndLimitsFive() {
        val content = """{"tags":[
            {"name":"猫","confidence":0.6},
            {"name":"猫","confidence":0.9},
            {"name":"狗","confidence":0.8},
            {"name":"车","confidence":0.7},
            {"name":"人物","confidence":0.75},
            {"name":"食物","confidence":0.65},
            {"name":"电脑","confidence":0.55}
        ]}"""
        val tags = CloudPrompt.parseResponse(content, vocabulary)
        assertEquals(5, tags.size)
        assertEquals("猫", tags[0].name)
        assertEquals(0.9f, tags[0].confidence, 0.001f)
    }

    @Test
    fun invalidJsonIsEmptyNotThrow() {
        assertEquals(emptyList<CloudTag>(), CloudPrompt.parseResponse("not json", vocabulary))
        assertEquals(emptyList<CloudTag>(), CloudPrompt.parseResponse("", vocabulary))
        assertEquals(emptyList<CloudTag>(), CloudPrompt.parseResponse(null, vocabulary))
        assertEquals(emptyList<CloudTag>(), CloudPrompt.parseResponse("""{"other":[]}""", vocabulary))
    }

    @Test
    fun videoPromptExplainsTwoFrames() {
        val prompt = CloudPrompt.userPrompt(listOf("猫", "狗"), frameCount = 2)
        assertTrue(prompt.contains("同一段视频"))
        assertTrue(prompt.contains("猫、狗"))
    }
}
