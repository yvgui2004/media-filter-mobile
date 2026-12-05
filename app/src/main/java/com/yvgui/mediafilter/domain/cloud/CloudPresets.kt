package com.yvgui.mediafilter.domain.cloud

/**
 * Known OpenAI-compatible vision providers. Selecting one only fills the endpoint and
 * a default model; the key and prices are always entered by the user.
 */
data class CloudPreset(
    val id: String,
    val label: String,
    val endpoint: String,
    val defaultModel: String,
    val models: List<String>,
)

object CloudPresets {

    val ALL: List<CloudPreset> = listOf(
        CloudPreset(
            id = "deepseek",
            label = "DeepSeek",
            endpoint = "https://api.deepseek.com",
            defaultModel = "deepseek-flash",
            models = listOf("deepseek-flash", "deepseek-chat", "deepseek-reasoner"),
        ),
        CloudPreset(
            id = "qwen",
            label = "通义千问",
            endpoint = "https://dashscope.aliyuncs.com/compatible-mode/v1",
            defaultModel = "qwen-vl-plus",
            models = listOf("qwen-vl-plus", "qwen-vl-max", "qwen2.5-vl-72b-instruct"),
        ),
        CloudPreset(
            id = "zhipu",
            label = "智谱 GLM",
            endpoint = "https://open.bigmodel.cn/api/paas/v4",
            defaultModel = "glm-4v-flash",
            models = listOf("glm-4v-flash", "glm-4v-plus"),
        ),
        CloudPreset(
            id = "openai",
            label = "OpenAI",
            endpoint = "https://api.openai.com/v1",
            defaultModel = "gpt-4o-mini",
            models = listOf("gpt-4o-mini", "gpt-4o"),
        ),
    )

    /** Matches a saved endpoint, tolerating a trailing slash or `/chat/completions`. */
    fun match(endpoint: String): CloudPreset? {
        val normalized = normalizeEndpoint(endpoint)
        if (normalized.isEmpty()) return null
        return ALL.firstOrNull { normalizeEndpoint(it.endpoint) == normalized }
    }

    private fun normalizeEndpoint(raw: String): String {
        var value = CloudEndpoint.normalize(raw)
        if (value.endsWith(CloudEndpoint.CHAT_SUFFIX)) {
            value = value.removeSuffix(CloudEndpoint.CHAT_SUFFIX).trimEnd('/')
        }
        return value.lowercase()
    }
}
