package com.yvgui.mediafilter.domain.cloud

sealed class CloudRequestException(
    message: String,
    val retryable: Boolean,
    val requiresConfig: Boolean = false,
) : Exception(message)

/** 401/403/404/400/重定向/证书：直接终止批次，避免继续浪费额度。 */
class CloudConfigException(message: String) : CloudRequestException(
    message = message,
    retryable = false,
    requiresConfig = true,
)

/** 超时、429、5xx：指数退避后重试。 */
class CloudRetryableException(message: String) : CloudRequestException(
    message = message,
    retryable = true,
)

/** 响应不是合法 JSON 或缺少 choices：本项失败，不重试。 */
class CloudParseException(message: String = "云端返回无法解析") : CloudRequestException(
    message = message,
    retryable = false,
)
