package com.yvgui.mediafilter.domain.cloud

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CloudPresetsTest {

    @Test
    fun matchesKnownEndpoints() {
        assertEquals("deepseek", CloudPresets.match("https://api.deepseek.com")?.id)
        assertEquals("deepseek", CloudPresets.match("https://api.deepseek.com/")?.id)
        assertEquals("deepseek", CloudPresets.match("https://API.deepSeek.com/chat/completions")?.id)
        assertEquals("qwen", CloudPresets.match("https://dashscope.aliyuncs.com/compatible-mode/v1")?.id)
        assertEquals("zhipu", CloudPresets.match("https://open.bigmodel.cn/api/paas/v4")?.id)
        assertEquals("openai", CloudPresets.match("https://api.openai.com/v1")?.id)
    }

    @Test
    fun leavesCustomEndpointsUnmatched() {
        assertNull(CloudPresets.match(""))
        assertNull(CloudPresets.match("http://127.0.0.1:8080/v1"))
        assertNull(CloudPresets.match("https://api.example.com/v1"))
    }

    @Test
    fun everyPresetHasItsDefaultModel() {
        CloudPresets.ALL.forEach { preset ->
            assert(preset.models.contains(preset.defaultModel)) {
                "${preset.id} default model missing from its list"
            }
        }
    }
}
