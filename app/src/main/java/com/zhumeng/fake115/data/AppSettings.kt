package com.zhumeng.fake115.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object AppSettings {
    private const val PREFS_NAME = "app_settings"
    private const val KEY_QUICK_MANAGEMENT = "quick_management"
    private const val KEY_API_BASE_URL = "api_base_url"
    private const val KEY_CLASSIFIED_TARGET_CID = "classified_target_cid"

    private val quickManagementEnabled = MutableStateFlow(false)
    private val apiBaseUrl = MutableStateFlow(ApiConfig.BASE_URL)
    private val classifiedTargetCid = MutableStateFlow(NetDiskRepository.CLASSIFIED_TARGET_CID)
    private var initialized = false

    fun quickManagementEnabledFlow(context: Context): StateFlow<Boolean> {
        ensureInitialized(context)
        return quickManagementEnabled.asStateFlow()
    }

    fun isQuickManagementEnabled(context: Context): Boolean {
        ensureInitialized(context)
        return quickManagementEnabled.value
    }

    fun setQuickManagementEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_QUICK_MANAGEMENT, enabled).apply()
        quickManagementEnabled.value = enabled
    }

    fun apiBaseUrlFlow(context: Context): StateFlow<String> {
        ensureInitialized(context)
        return apiBaseUrl.asStateFlow()
    }

    fun getApiBaseUrl(context: Context): String {
        ensureInitialized(context)
        return apiBaseUrl.value
    }

    fun setApiBaseUrl(context: Context, url: String): String {
        val normalized = normalizeBaseUrl(url)
        prefs(context).edit().putString(KEY_API_BASE_URL, normalized).apply()
        apiBaseUrl.value = normalized
        return normalized
    }

    fun classifiedTargetCidFlow(context: Context): StateFlow<String> {
        ensureInitialized(context)
        return classifiedTargetCid.asStateFlow()
    }

    fun getClassifiedTargetCid(context: Context): String {
        ensureInitialized(context)
        return classifiedTargetCid.value
    }

    fun setClassifiedTargetCid(context: Context, cid: String): String {
        val normalized = cid.trim().ifBlank { NetDiskRepository.CLASSIFIED_TARGET_CID }
        DriveContracts.id(normalized)
        prefs(context).edit().putString(KEY_CLASSIFIED_TARGET_CID, normalized).apply()
        classifiedTargetCid.value = normalized
        return normalized
    }

    @Synchronized
    private fun ensureInitialized(context: Context) {
        if (initialized) return
        val sharedPrefs = prefs(context)
        quickManagementEnabled.value = sharedPrefs.getBoolean(KEY_QUICK_MANAGEMENT, false)
        val savedBaseUrl = sharedPrefs.getString(KEY_API_BASE_URL, null)
        apiBaseUrl.value = savedBaseUrl
            ?.takeIf { it.isNotBlank() }
            ?.let { runCatching { normalizeBaseUrl(it) }.getOrNull() }
            ?: ApiConfig.BASE_URL
        val savedCid = sharedPrefs.getString(KEY_CLASSIFIED_TARGET_CID, null)?.trim()
        classifiedTargetCid.value = savedCid
            ?.takeIf { it.isNotBlank() && runCatching { DriveContracts.id(it) }.isSuccess }
            ?: NetDiskRepository.CLASSIFIED_TARGET_CID
        initialized = true
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    internal fun normalizeBaseUrl(raw: String): String {
        val trimmed = raw.trim().trimEnd('/')
        if (trimmed.isEmpty() || trimmed.equals("https://115.529528.xyz", ignoreCase = true)) {
            return ApiConfig.BASE_URL
        }
        require(trimmed.startsWith("https://", ignoreCase = true) || trimmed.startsWith("http://", ignoreCase = true)) {
            "服务地址必须以 https:// 或 http:// 开头"
        }
        return trimmed
    }
}
