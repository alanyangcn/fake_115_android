package com.zhumeng.fake115.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

object CookieStore {
    private val saveVersion = MutableStateFlow(0L)
    val changes = saveVersion.asStateFlow()

    private const val PREFS_NAME = "auth_115_prefs"
    private const val KEY_COOKIE = "cookie_115"

    @Synchronized
    fun getCookie(context: Context): String {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_COOKIE, "").orEmpty()
        if (!raw.startsWith(SecurePrefsCrypto.PREFIX)) return raw.trim()
        val result = SecurePrefsCrypto.decrypt(raw)
        if (result.corrupted) {
            prefs.edit().remove(KEY_COOKIE).apply()
            return ""
        }
        val cookie = result.plainText.trim()
        prefs.edit().putString(KEY_COOKIE, cookie).apply()
        return cookie
    }

    @Synchronized
    fun saveCookie(context: Context, cookie: String) {
        val trimmed = cookie.trim()
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_COOKIE, trimmed)
            .apply()
        saveVersion.value += 1
    }

    fun requireCookie(context: Context): String {
        return getCookie(context).ifBlank {
            throw IllegalStateException("未配置 115 Cookie，请先在设置页保存。")
        }
    }
}
