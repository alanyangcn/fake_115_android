package com.zhumeng.fake115.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resumeWithException

internal object HttpClients {
    const val MAX_DRIVE_RESPONSE_BYTES = 20_000_000L
    const val MAX_API_RESPONSE_BYTES = 10_000_000L

    val shared: OkHttpClient = OkHttpClient.Builder()
        .connectionPool(ConnectionPool(5, 5, TimeUnit.MINUTES))
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    val siteApi: OkHttpClient = shared.newBuilder()
        .followRedirects(false)
        .followSslRedirects(false)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    val drive: OkHttpClient = shared.newBuilder()
        .followRedirects(false)
        .followSslRedirects(false)
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()
}

internal const val DEFAULT_GET_MAX_RETRIES = 1
internal const val DEFAULT_GET_RETRY_DELAY_MS = 300L

internal fun shouldRetryIdempotentGet(
    method: String,
    error: Throwable,
    attempt: Int,
    maxRetries: Int = DEFAULT_GET_MAX_RETRIES,
): Boolean {
    if (attempt >= maxRetries) return false
    if (!method.equals("GET", ignoreCase = true)) return false
    if (error is CancellationException) return false
    return error is IOException
}

internal suspend fun OkHttpClient.awaitResponse(
    request: Request,
    retryIdempotentGet: Boolean = false,
    maxRetries: Int = DEFAULT_GET_MAX_RETRIES,
    retryDelayMs: Long = DEFAULT_GET_RETRY_DELAY_MS,
): Response {
    var attempt = 0
    while (true) {
        try {
            return newCall(request).awaitResponse()
        } catch (e: IOException) {
            currentCoroutineContext().ensureActive()
            if (!retryIdempotentGet || !shouldRetryIdempotentGet(request.method, e, attempt, maxRetries)) {
                throw e
            }
            attempt += 1
            delay(retryDelayMs)
        }
    }
}

internal suspend fun Call.awaitResponse(): Response = suspendCancellableCoroutine { continuation ->
    continuation.invokeOnCancellation {
        cancel()
    }
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            if (!continuation.isCancelled) {
                continuation.resumeWithException(e)
            }
        }

        override fun onResponse(call: Call, response: Response) {
            if (continuation.isActive) {
                continuation.resume(response) { _, value, _ -> value.close() }
            } else {
                response.close()
            }
        }
    })
}

internal fun ResponseBody?.readBoundedUtf8(maxBytes: Long = HttpClients.MAX_API_RESPONSE_BYTES): String {
    if (this == null) return ""
    val declaredLength = contentLength()
    if (declaredLength > maxBytes) {
        close()
        throw IOException("响应过大")
    }
    return use { body ->
        val source = body.byteStream()
        val buffer = ByteArray(8192)
        val out = java.io.ByteArrayOutputStream()
        var total = 0L
        while (true) {
            val read = source.read(buffer)
            if (read < 0) break
            total += read
            if (total > maxBytes) {
                throw IOException("响应过大")
            }
            out.write(buffer, 0, read)
        }
        out.toString(Charsets.UTF_8.name())
    }
}
