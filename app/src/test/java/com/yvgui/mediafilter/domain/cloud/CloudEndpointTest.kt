package com.yvgui.mediafilter.domain.cloud

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CloudEndpointTest {

    @Test
    fun acceptsHttpsAndLocalHttp() {
        assertNull(CloudEndpoint.validate("https://dashscope.aliyuncs.com/compatible-mode/v1"))
        assertNull(CloudEndpoint.validate("https://example.com/v1/"))
        assertNull(CloudEndpoint.validate("http://localhost:8080/v1"))
        assertNull(CloudEndpoint.validate("http://127.0.0.1:8080/v1"))
        assertNull(CloudEndpoint.validate("http://10.0.2.2:8080/v1"))
    }

    @Test
    fun rejectsRemotePlainHttpAndMissingScheme() {
        assertEquals("除本机调试地址外必须使用 https://", CloudEndpoint.validate("http://example.com/v1"))
        assertEquals("端点需要包含 https://", CloudEndpoint.validate("example.com/v1"))
        assertEquals("请填写服务端点", CloudEndpoint.validate("  "))
    }

    @Test
    fun rejectsQueryAndFragment() {
        assertEquals("端点不能包含查询参数", CloudEndpoint.validate("https://example.com/v1?x=1"))
        assertEquals("端点不能包含查询参数", CloudEndpoint.validate("https://example.com/v1#x"))
    }

    @Test
    fun buildsChatUrlOnce() {
        assertEquals(
            "https://example.com/v1/chat/completions",
            CloudEndpoint.chatUrl("https://example.com/v1/"),
        )
        assertEquals(
            "https://example.com/v1/chat/completions",
            CloudEndpoint.chatUrl("https://example.com/v1/chat/completions"),
        )
    }

    @Test
    fun retryBackoffGrowsAndClamps() {
        assertEquals(2_000L, CloudRetry.delayFor(1))
        assertEquals(8_000L, CloudRetry.delayFor(2))
        assertEquals(30_000L, CloudRetry.delayFor(3))
        assertEquals(30_000L, CloudRetry.delayFor(9))
        assertEquals(2_000L, CloudRetry.delayFor(0))
    }
}
