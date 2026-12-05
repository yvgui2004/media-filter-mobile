package com.yvgui.mediafilter.domain.cloud

import java.net.URI

/**
 * OpenAI 兼容端点校验。基础地址由用户填写，App 追加 `/chat/completions`。
 * 默认必须 https；只有本机调试地址允许明文 http。
 */
object CloudEndpoint {

    const val CHAT_SUFFIX = "/chat/completions"

    private val LOCAL_HOSTS = setOf(
        "localhost",
        "127.0.0.1",
        "::1",
        "[::1]",
        "10.0.2.2",
    )

    fun normalize(raw: String): String = raw.trim().trimEnd('/')

    fun chatUrl(raw: String): String {
        val base = normalize(raw)
        return if (base.endsWith(CHAT_SUFFIX)) base else base + CHAT_SUFFIX
    }

    /** Returns null when valid, otherwise a short user-facing reason. */
    fun validate(raw: String): String? {
        val value = raw.trim()
        if (value.isEmpty()) return "请填写服务端点"
        val uri = runCatching { URI(value) }.getOrNull() ?: return "端点格式不正确"
        val scheme = uri.scheme?.lowercase() ?: return "端点需要包含 https://"
        if (scheme != "https" && scheme != "http") return "端点必须以 https:// 开头"
        val host = uri.host?.lowercase() ?: return "端点缺少主机名"
        if (scheme == "http" && host !in LOCAL_HOSTS) {
            return "除本机调试地址外必须使用 https://"
        }
        if (!uri.query.isNullOrEmpty() || !uri.fragment.isNullOrEmpty()) {
            return "端点不能包含查询参数"
        }
        return null
    }

    fun isPlainHttp(raw: String): Boolean =
        raw.trim().startsWith("http://", ignoreCase = true)
}
