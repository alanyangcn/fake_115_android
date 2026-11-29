package com.zhumeng.fake115.data

import android.content.Context
import android.util.Log
import com.zhumeng.fake115.BuildConfig
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

private const val SESSION_COOKIE = "driver_session"
private val sessionTokenPattern = Regex("""^\s*$SESSION_COOKIE=([a-f0-9]{64})(?:;|$)""")
private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

internal fun parseSessionToken(setCookies: List<String>): String? {
    return setCookies.firstNotNullOfOrNull { sessionTokenPattern.find(it)?.groupValues?.get(1) }
}

internal fun isLoginApiUrl(url: String): Boolean {
    return url.contains("/api/auth/login", ignoreCase = true)
}

internal fun shouldClearSessionOnHttpStatus(code: Int, url: String): Boolean {
    return code == 401 && !isLoginApiUrl(url)
}

internal fun siteErrorMessage(code: Int, body: String): String {
    val message = runCatching {
        val json = JSONObject(body)
        listOf(
            json.optString("message"),
            json.optString("statusMessage"),
            json.optJSONObject("data")?.optString("message").orEmpty(),
        ).firstOrNull { it.isNotBlank() && it != "null" }.orEmpty()
    }.getOrNull().orEmpty()
    if (message.isNotBlank()) return message
    return when (code) {
        401 -> "登录状态已失效，请重新登录。"
        429 -> "请求过于频繁，请稍后再试。"
        else -> "请求失败，HTTP $code。"
    }
}

internal fun parseSiteJsonObject(
    body: String,
    fallbackMessage: String = "服务响应格式异常，请稍后重试。",
): JSONObject {
    return try {
        JSONObject(body)
    } catch (_: JSONException) {
        throw IllegalStateException(fallbackMessage)
    }
}

internal fun formatSiteNetworkError(error: IOException): String {
    if (error.message == "响应过大") return "响应过大，请稍后重试。"
    return when (error) {
        is SocketTimeoutException -> "请求超时，请检查网络后重试。"
        is UnknownHostException, is ConnectException -> "无法连接服务器，请检查网络或服务地址。"
        is SSLException -> "安全连接失败，请检查网络或服务地址。"
        else -> "网络连接异常，请稍后重试。"
    }
}

internal fun isSensitiveApiUrl(url: String): Boolean {
    return url.contains("/api/auth/", ignoreCase = true) ||
        url.contains("/api/auth115/cookie", ignoreCase = true) ||
        url.contains(".m3u8", ignoreCase = true)
}

class SiteApiException(
    val statusCode: Int,
    message: String,
) : IllegalStateException(message)

// 访问网站接口的统一入口：携带登录会话，写操作附带 Origin 以通过服务端来源校验。
object SiteApi {
    private const val TAG = "SiteApi"
    private const val LOG_PREVIEW_LENGTH = 500

    private class ApiResponse(
        val code: Int,
        val body: String,
        val setCookies: List<String>,
    )

    suspend fun requestJson(
        context: Context,
        url: String,
        method: String = "GET",
        body: String? = null,
    ): JSONObject {
        val origin = AppSettings.getApiBaseUrl(context)
        val response = send(url, method, body, SiteSession.token(context), origin)
        if (response.code !in 200..299) {
            if (shouldClearSessionOnHttpStatus(response.code, url)) {
                SiteSession.clear(context)
            }
            throw SiteApiException(response.code, siteErrorMessage(response.code, response.body))
        }
        return parseSiteJsonObject(response.body)
    }

    suspend fun login(context: Context, username: String, password: String): SiteUser {
        val baseUrl = AppSettings.getApiBaseUrl(context)
        val body = JSONObject()
            .put("username", username)
            .put("password", password)
            .toString()
        val response = send("$baseUrl/api/auth/login", "POST", body, token = "", origin = baseUrl)
        if (response.code !in 200..299) {
            throw SiteApiException(response.code, siteErrorMessage(response.code, response.body))
        }

        val token = parseSessionToken(response.setCookies)
            ?: throw IllegalStateException("登录成功但未获取到会话，请稍后重试。")
        val user = parseSiteJsonObject(response.body, "登录响应格式异常。").optJSONObject("user")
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

    suspend fun logout(context: Context) {
        val baseUrl = AppSettings.getApiBaseUrl(context)
        val token = SiteSession.token(context)
        if (token.isNotBlank()) {
            suspendRunCatching { send("$baseUrl/api/auth/logout", "POST", null, token, origin = baseUrl) }
                .onFailure { Log.w(TAG, "Logout request failed", it) }
        }
        SiteSession.clear(context)
    }

    private suspend fun send(
        url: String,
        method: String,
        body: String?,
        token: String,
        origin: String,
    ): ApiResponse {
        val requestBody = when {
            body != null -> body.toRequestBody(jsonMediaType)
            method == "POST" || method == "PUT" || method == "PATCH" -> ByteArray(0).toRequestBody(null)
            else -> null
        }

        val requestBuilder = Request.Builder()
            .url(url)
            .method(method, requestBody)
            .header("Accept", "application/json")

        if (token.isNotBlank()) {
            requestBuilder.header("Cookie", "$SESSION_COOKIE=$token")
        }
        if (method != "GET") {
            requestBuilder.header("Origin", origin)
        }

        if (BuildConfig.DEBUG) {
            // 不记录请求体，避免登录密码进入日志。
            Log.d(TAG, "Request: $method $url")
        }

        try {
            HttpClients.siteApi.awaitResponse(
                request = requestBuilder.build(),
                retryIdempotentGet = method.equals("GET", ignoreCase = true),
            ).use { response ->
                val code = response.code
                val responseBody = response.body.readBoundedUtf8(HttpClients.MAX_API_RESPONSE_BYTES)
                if (BuildConfig.DEBUG) {
                    if (isSensitiveApiUrl(url)) {
                        Log.d(TAG, "Response[$code]: <redacted>")
                    } else {
                        Log.d(TAG, "Response[$code]: ${responseBody.take(LOG_PREVIEW_LENGTH)}")
                    }
                }
                val setCookies = response.headers("Set-Cookie")
                return ApiResponse(code, responseBody, setCookies)
            }
        } catch (error: IOException) {
            throw IOException(formatSiteNetworkError(error), error)
        }
    }
}
