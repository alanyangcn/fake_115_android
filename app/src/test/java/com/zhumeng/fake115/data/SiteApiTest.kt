package com.zhumeng.fake115.data

import org.junit.Assert.*
import org.junit.Test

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
        assertEquals("请求失败，HTTP 502。", siteErrorMessage(502, "<html>bad gateway</html>"))
        assertEquals("请求失败，HTTP 500。", siteErrorMessage(500, ""))
    }
}
