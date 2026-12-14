package com.zhumeng.fake115.ui.settings

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.zhumeng.fake115.data.ApiConfig
import com.zhumeng.fake115.data.AppSettings
import com.zhumeng.fake115.data.CookieStore
import com.zhumeng.fake115.data.NetDiskRepository
import com.zhumeng.fake115.data.SiteApi
import com.zhumeng.fake115.data.SiteSession
import com.zhumeng.fake115.data.SiteUser
import com.zhumeng.fake115.data.suspendRunCatching
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class SettingsUiState(
    val cookieInput: String = "",
    val isFetching: Boolean = false,
    val isSavingCookie: Boolean = false,
    val isLoggingOut: Boolean = false,
    val message: String? = null,
    val hasSavedCookie: Boolean = false,
    val pendingCookieSave: Boolean = false,
    val quickManagementEnabled: Boolean = false,
    val apiBaseUrlInput: String = ApiConfig.BASE_URL,
    val savedApiBaseUrl: String = ApiConfig.BASE_URL,
    val classifiedTargetCidInput: String = NetDiskRepository.CLASSIFIED_TARGET_CID,
    val savedClassifiedTargetCid: String = NetDiskRepository.CLASSIFIED_TARGET_CID,
    val advancedMessage: String? = null,
)

class SettingsViewModel(
    application: Application,
) : AndroidViewModel(application) {
    private val _uiState = MutableStateFlow(
        SettingsUiState().copyFromSavedCookie(
            CookieStore.getCookie(application)
        ).copy(
            quickManagementEnabled = AppSettings.isQuickManagementEnabled(application),
            apiBaseUrlInput = AppSettings.getApiBaseUrl(application),
            savedApiBaseUrl = AppSettings.getApiBaseUrl(application),
            classifiedTargetCidInput = AppSettings.getClassifiedTargetCid(application),
            savedClassifiedTargetCid = AppSettings.getClassifiedTargetCid(application),
        )
    )
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()
    val siteUser: StateFlow<SiteUser?> = SiteSession.userFlow(application)
    private var fetchCookieJob: Job? = null

    fun logout() {
        if (_uiState.value.isLoggingOut) return
        fetchCookieJob?.cancel()
        fetchCookieJob = null
        _uiState.update { it.copy(isLoggingOut = true, isFetching = false) }
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    SiteApi.logout(getApplication())
                }
            } finally {
                _uiState.update { it.copy(isLoggingOut = false) }
            }
        }
    }

    fun onCookieChanged(value: String) {
        _uiState.update {
            it.copy(
                cookieInput = value,
                pendingCookieSave = true,
                message = null,
            )
        }
    }

    fun saveCookie() {
        val state = _uiState.value
        if (state.isFetching || state.isSavingCookie) return
        val cookie = state.cookieInput.trim()
        _uiState.update { it.copy(isSavingCookie = true, message = null) }
        viewModelScope.launch {
            try {
                suspendRunCatching {
                    withContext(Dispatchers.IO) {
                        CookieStore.saveCookie(getApplication(), cookie)
                    }
                }.onSuccess {
                    _uiState.update {
                        it.copy(
                            cookieInput = cookie,
                            hasSavedCookie = cookie.isNotBlank(),
                            pendingCookieSave = false,
                            isSavingCookie = false,
                            message = if (cookie.isBlank()) {
                                "Cookie 已清空。"
                            } else {
                                "Cookie 已保存到本地。"
                            },
                        )
                    }
                }.onFailure { error ->
                    _uiState.update {
                        it.copy(
                            isSavingCookie = false,
                            message = error.message ?: "Cookie 保存失败，请重试。",
                        )
                    }
                }
            } finally {
                _uiState.update { it.copy(isSavingCookie = false) }
            }
        }
    }

    fun setQuickManagementEnabled(enabled: Boolean) {
        AppSettings.setQuickManagementEnabled(getApplication(), enabled)
        _uiState.update {
            it.copy(quickManagementEnabled = enabled)
        }
    }

    fun onApiBaseUrlChanged(value: String) {
        _uiState.update { it.copy(apiBaseUrlInput = value, advancedMessage = null) }
    }

    fun onClassifiedTargetCidChanged(value: String) {
        _uiState.update { it.copy(classifiedTargetCidInput = value, advancedMessage = null) }
    }

    fun saveAdvancedSettings() {
        val state = _uiState.value
        val previousUrl = AppSettings.getApiBaseUrl(getApplication())
        runCatching {
            val savedUrl = AppSettings.setApiBaseUrl(getApplication(), state.apiBaseUrlInput)
            val savedCid = AppSettings.setClassifiedTargetCid(getApplication(), state.classifiedTargetCidInput)
            savedUrl to savedCid
        }.onSuccess { (savedUrl, savedCid) ->
            val urlChanged = savedUrl != previousUrl
            _uiState.update {
                it.copy(
                    apiBaseUrlInput = savedUrl,
                    savedApiBaseUrl = savedUrl,
                    classifiedTargetCidInput = savedCid,
                    savedClassifiedTargetCid = savedCid,
                    advancedMessage = if (urlChanged) "配置已保存，请重新登录。" else "配置已保存。",
                )
            }
            if (urlChanged) {
                fetchCookieJob?.cancel()
                fetchCookieJob = null
                _uiState.update { it.copy(isFetching = false) }
                SiteSession.clear(getApplication())
            }
        }.onFailure { error ->
            _uiState.update {
                it.copy(advancedMessage = error.message ?: "配置格式无效。")
            }
        }
    }

    fun resetAdvancedSettings() {
        val previousUrl = AppSettings.getApiBaseUrl(getApplication())
        runCatching {
            val defaultUrl = AppSettings.setApiBaseUrl(getApplication(), ApiConfig.BASE_URL)
            val defaultCid = AppSettings.setClassifiedTargetCid(getApplication(), NetDiskRepository.CLASSIFIED_TARGET_CID)
            defaultUrl to defaultCid
        }.onSuccess { (defaultUrl, defaultCid) ->
            val urlChanged = defaultUrl != previousUrl
            _uiState.update {
                it.copy(
                    apiBaseUrlInput = defaultUrl,
                    savedApiBaseUrl = defaultUrl,
                    classifiedTargetCidInput = defaultCid,
                    savedClassifiedTargetCid = defaultCid,
                    advancedMessage = if (urlChanged) "已恢复默认配置，请重新登录。" else "已恢复默认配置。",
                )
            }
            if (urlChanged) {
                fetchCookieJob?.cancel()
                fetchCookieJob = null
                _uiState.update { it.copy(isFetching = false) }
                SiteSession.clear(getApplication())
            }
        }.onFailure { error ->
            _uiState.update {
                it.copy(advancedMessage = error.message ?: "恢复默认配置失败。")
            }
        }
    }

    fun fetchCookie() {
        val state = _uiState.value
        if (state.isFetching || state.isSavingCookie) return

        _uiState.update { it.copy(isFetching = true, message = null) }
        fetchCookieJob?.cancel()
        fetchCookieJob = viewModelScope.launch {
            try {
                suspendRunCatching {
                    val cookie = fetchCookieFromServer()
                    withContext(Dispatchers.IO) {
                        CookieStore.saveCookie(getApplication(), cookie)
                    }
                    cookie
                }
                    .onSuccess { cookie ->
                        _uiState.update {
                            it.copyFromSavedCookie(cookie).copy(
                                isFetching = false,
                                pendingCookieSave = false,
                                message = "已获取并保存 Cookie。",
                            )
                        }
                    }
                    .onFailure { error ->
                        _uiState.update {
                            it.copy(
                                isFetching = false,
                                message = error.message ?: "获取 Cookie 失败。",
                            )
                        }
                    }
            } finally {
                _uiState.update { it.copy(isFetching = false) }
            }
        }
    }

    private suspend fun fetchCookieFromServer(): String = withContext(Dispatchers.IO) {
        val baseUrl = AppSettings.getApiBaseUrl(getApplication())
        val json = SiteApi.requestJson(getApplication(), "$baseUrl/api/auth115/cookie")
        if (!json.optBoolean("success")) {
            throw IllegalStateException(
                json.optString("message").ifBlank { "获取 Cookie 失败。" }
            )
        }
        if (!json.optBoolean("configured")) {
            throw IllegalStateException("服务端还没有配置 Cookie。")
        }

        (json.opt("cookie") as? String).orEmpty().trim()
            .ifBlank { throw IllegalStateException("返回的 Cookie 为空。") }
    }

    private fun SettingsUiState.copyFromSavedCookie(savedCookie: String): SettingsUiState {
        return copy(
            cookieInput = savedCookie,
            hasSavedCookie = savedCookie.isNotBlank(),
        )
    }
}
