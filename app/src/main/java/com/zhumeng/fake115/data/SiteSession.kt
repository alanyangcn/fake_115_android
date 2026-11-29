package com.zhumeng.fake115.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class SiteUser(
    val username: String,
    val role: String,
)

// 网站登录会话，对应服务端的 driver_session cookie。
object SiteSession {
    private const val PREFS_NAME = "site_session_prefs"
    private const val KEY_TOKEN = "driver_session"
    private const val KEY_USERNAME = "username"
    private const val KEY_ROLE = "role"

    private val user = MutableStateFlow<SiteUser?>(null)
    private var initialized = false

    fun userFlow(context: Context): StateFlow<SiteUser?> {
        ensureInitialized(context)
        return user.asStateFlow()
    }

    @Synchronized
    fun token(context: Context): String {
        val prefs = prefs(context)
        val raw = prefs.getString(KEY_TOKEN, "").orEmpty()
        if (raw.isEmpty()) return ""
        val result = SecurePrefsCrypto.decrypt(raw)
        if (result.corrupted) {
            prefs.edit().remove(KEY_TOKEN).apply()
            return ""
        }
        val decrypted = result.plainText
        if (result.needsMigration && decrypted.isNotEmpty()) {
            runCatching {
                prefs.edit().putString(KEY_TOKEN, SecurePrefsCrypto.encrypt(decrypted)).apply()
            }
        }
        return decrypted
    }

    @Synchronized
    fun save(context: Context, token: String, siteUser: SiteUser) {
        val storedToken = if (token.isEmpty()) "" else SecurePrefsCrypto.encrypt(token)
        prefs(context).edit()
            .putString(KEY_TOKEN, storedToken)
            .putString(KEY_USERNAME, siteUser.username)
            .putString(KEY_ROLE, siteUser.role)
            .apply()
        user.value = siteUser
        initialized = true
    }

    @Synchronized
    fun clear(context: Context) {
        prefs(context).edit().clear().apply()
        user.value = null
        initialized = true
    }

    @Synchronized
    private fun ensureInitialized(context: Context) {
        if (initialized) return
        val prefs = prefs(context)
        val username = prefs.getString(KEY_USERNAME, "").orEmpty()
        user.value = if (token(context).isNotBlank() && username.isNotBlank()) {
            SiteUser(username = username, role = prefs.getString(KEY_ROLE, "").orEmpty())
        } else {
            null
        }
        initialized = true
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
}
