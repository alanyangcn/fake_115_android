package com.zhumeng.fake115.data

import org.junit.Assert.*
import org.junit.Test
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLHandshakeException

class SiteApiTest {
    private val token = "a".repeat(64)

    @Test fun sessionTokenIsReadFromSetCookieHeaders() {
        assertEquals(token, parseSessionToken(listOf("other=1; Path=/", "driver_session=$token; Max-Age=604800; Path=/; HttpOnly; Secure; SameSite=Strict")))
    }
    @Test fun sessionTokenRejectsMissingOrMalformedValues() {
        assertNull(parseSessionToken(emptyList()))
        assertNull(parseSessionToken(listOf("driver_session=; Max-Age=0; Path=/")))
        assertNull(parseSessionToken(listOf("driver_session=not-a-token; Path=/")))
        assertNull(parseSessionToken(listOf("old_driver_session=$token; Path=/")))
    }
    @Test fun errorMessagePrefersServerMessage() {
        assertEquals("请先登录", siteErrorMessage(401, """{"error":true,"statusCode":401,"message":"请先登录"}"""))
        assertEquals("登录失败次数过多，请 15 分钟后再试", siteErrorMessage(429, """{"statusCode":429,"message":"登录失败次数过多，请 15 分钟后再试"}"""))
        assertEquals("服务限流", siteErrorMessage(429, """{"statusMessage":"服务限流"}"""))
        assertEquals("嵌套提示", siteErrorMessage(429, """{"message":"null","data":{"message":"嵌套提示"}}"""))
        assertEquals("请求过于频繁，请稍后再试。", siteErrorMessage(429, "<html>Too Many Requests</html>"))
        assertEquals("登录状态已失效，请重新登录。", siteErrorMessage(401, ""))
        assertEquals("请求失败，HTTP 502。", siteErrorMessage(502, "<html>bad gateway</html>"))
        assertEquals("请求失败，HTTP 500。", siteErrorMessage(500, ""))
    }

    @Test fun shouldClearSessionOnlyOnNonLogin401() {
        assertTrue(shouldClearSessionOnHttpStatus(401, "https://example.com/api/videos/library"))
        assertTrue(shouldClearSessionOnHttpStatus(401, "https://example.com/api/auth115/cookie"))
        assertFalse(shouldClearSessionOnHttpStatus(401, "https://example.com/api/auth/login"))
        assertFalse(shouldClearSessionOnHttpStatus(401, "https://example.com/API/AUTH/LOGIN"))
        assertFalse(shouldClearSessionOnHttpStatus(429, "https://example.com/api/videos/library"))
        assertFalse(shouldClearSessionOnHttpStatus(403, "https://example.com/api/videos/library"))
    }

    @Test fun parseSiteJsonObjectWrapsMalformedBodyWithFriendlyMessage() {
        val parsed = parseSiteJsonObject("""{"ok":true}""")
        assertTrue(parsed.optBoolean("ok"))

        val err = assertThrows(IllegalStateException::class.java) {
            parseSiteJsonObject("<html><body>Bad Gateway</body></html>")
        }
        assertEquals("服务响应格式异常，请稍后重试。", err.message)

        val customErr = assertThrows(IllegalStateException::class.java) {
            parseSiteJsonObject("", "登录响应格式异常。")
        }
        assertEquals("登录响应格式异常。", customErr.message)
    }

    @Test fun formatSiteNetworkErrorProducesFriendlyChineseMessages() {
        assertTrue(formatSiteNetworkError(SocketTimeoutException("timeout")).contains("超时"))
        assertTrue(formatSiteNetworkError(UnknownHostException("host")).contains("无法连接"))
        assertTrue(formatSiteNetworkError(ConnectException("refused")).contains("无法连接"))
        assertTrue(formatSiteNetworkError(SSLHandshakeException("cert")).contains("安全连接"))
        assertTrue(formatSiteNetworkError(IOException("响应过大")).contains("响应过大"))
        assertTrue(formatSiteNetworkError(IOException("broken pipe")).contains("网络连接异常"))
    }
}
