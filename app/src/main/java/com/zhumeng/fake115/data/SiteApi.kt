package com.zhumeng.fake115.data

import android.content.Context
import android.util.Log
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

private const val SESSION_COOKIE = "driver_session"
private val sessionTokenPattern = Regex("""^\s*$SESSION_COOKIE=([a-f0-9]{64})(?:;|$)""")

internal fun parseSessionToken(setCookies: List<String>): String? {
    return setCookies.firstNotNullOfOrNull { sessionTokenPattern.find(it)?.groupValues?.get(1) }
}

internal fun siteErrorMessage(code: Int, body: String): String {
    val message = runCatching { JSONObject(body).optString("message") }.getOrNull().orEmpty()
    return message.ifBlank { "请求失败，HTTP $code。" }
}

class SiteApiException(
    val statusCode: Int,
    message: String,
) : IllegalStateException(message)

// 访问网站接口的统一入口：携带登录会话，写操作附带 Origin 以通过服务端来源校验。
object SiteApi {
    private const val TAG = "SiteApi"
    private const val LOG_PREVIEW_LENGTH = 500

    private class Response(
        val code: Int,
        val body: String,
        val setCookies: List<String>,
    )

    fun requestJson(
        context: Context,
        url: String,
        method: String = "GET",
        body: String? = null,
    ): JSONObject {
        val response = send(url, method, body, SiteSession.token(context))
        if (response.code !in 200..299) {
            if (response.code == 401) SiteSession.clear(context)
            throw SiteApiException(response.code, siteErrorMessage(response.code, response.body))
        }
        return JSONObject(response.body)
    }

    fun login(context: Context, username: String, password: String): SiteUser {
        val body = JSONObject()
            .put("username", username)
            .put("password", password)
            .toString()
        val response = send("${ApiConfig.BASE_URL}/api/auth/login", "POST", body, token = "")
        if (response.code !in 200..299) {
            throw SiteApiException(response.code, siteErrorMessage(response.code, response.body))
        }

        val token = parseSessionToken(response.setCookies)
            ?: throw IllegalStateException("登录成功但未获取到会话，请稍后重试。")
        val user = JSONObject(response.body).optJSONObject("user")
            ?: throw IllegalStateException("登录响应格式异常。")
        if (user.optBoolean("mustChangePassword")) {
            throw IllegalStateException("该账号需要先在网页上修改默认密码。")
        }

        val siteUser = SiteUser(
            username = user.optString("username"),
            role = user.optString("role"),
        )
        SiteSession.save(context, token, siteUser)
        return siteUser
    }

    fun logout(context: Context) {
        val token = SiteSession.token(context)
        if (token.isNotBlank()) {
            runCatching { send("${ApiConfig.BASE_URL}/api/auth/logout", "POST", null, token) }
                .onFailure { Log.w(TAG, "Logout request failed", it) }
        }
        SiteSession.clear(context)
    }

    private fun send(
        url: String,
        method: String,
        body: String?,
        token: String,
    ): Response {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 15_000
            readTimeout = 15_000
            instanceFollowRedirects = false
            setRequestProperty("Accept", "application/json")
            if (token.isNotBlank()) {
                setRequestProperty("Cookie", "$SESSION_COOKIE=$token")
            }
            if (method != "GET") {
                setRequestProperty("Origin", ApiConfig.BASE_URL)
            }
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
        }

        return try {
            // 不记录请求体，避免登录密码进入日志。
            Log.d(TAG, "Request: $method $url")
            if (body != null) {
                OutputStreamWriter(connection.outputStream, Charsets.UTF_8).use { writer ->
                    writer.write(body)
                }
            }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val responseBody = stream?.use { input ->
                BufferedReader(InputStreamReader(input)).readText()
            }.orEmpty()
            Log.d(TAG, "Response[$code]: ${responseBody.take(LOG_PREVIEW_LENGTH)}")

            val setCookies = connection.headerFields
                .filterKeys { it != null && it.equals("Set-Cookie", ignoreCase = true) }
                .values
                .flatten()
            Response(code, responseBody, setCookies)
        } finally {
            connection.disconnect()
        }
    }
}
