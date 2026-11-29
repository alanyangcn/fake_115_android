package com.zhumeng.fake115.data

import kotlinx.coroutines.CancellationException

/**
 * 协程安全的 runCatching：遇到 CancellationException 时直接向上抛出，避免吞掉结构化并发取消信号。
 */
suspend inline fun <T> suspendRunCatching(block: suspend () -> T): Result<T> {
    return try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        Result.failure(e)
    }
}
