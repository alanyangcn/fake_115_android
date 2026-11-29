package com.zhumeng.fake115.data

import android.content.Context

object CookieStore {
    private const val PREFS_NAME = "auth_115_prefs"
    private const val KEY_COOKIE = "cookie_115"

    @Synchronized
    fun getCookie(context: Context): String {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_COOKIE, "").orEmpty()
        if (raw.isEmpty()) return ""
        val result = SecurePrefsCrypto.decrypt(raw)
        if (result.corrupted) {
            prefs.edit().remove(KEY_COOKIE).apply()
            return ""
        }
        val cookie = result.plainText.trim()
        if (result.needsMigration && cookie.isNotEmpty()) {
            runCatching {
                prefs.edit().putString(KEY_COOKIE, SecurePrefsCrypto.encrypt(cookie)).apply()
            }
        }
        return cookie
    }

    @Synchronized
    fun saveCookie(context: Context, cookie: String) {
        val trimmed = cookie.trim()
        val stored = if (trimmed.isEmpty()) "" else SecurePrefsCrypto.encrypt(trimmed)
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_COOKIE, stored)
            .apply()
    }

    fun requireCookie(context: Context): String {
        return getCookie(context).ifBlank {
            throw IllegalStateException("未配置 115 Cookie，请先在设置页保存。")
        }
    }
}
