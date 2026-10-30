package com.zhumeng.fake115.ui.login

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.zhumeng.fake115.data.SiteApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class LoginUiState(
    val username: String = "",
    val password: String = "",
    val isSubmitting: Boolean = false,
    val message: String? = null,
)

class LoginViewModel(
    application: Application,
) : AndroidViewModel(application) {
    private val _uiState = MutableStateFlow(LoginUiState())
    val uiState: StateFlow<LoginUiState> = _uiState.asStateFlow()

    fun onUsernameChanged(value: String) {
        _uiState.update { it.copy(username = value, message = null) }
    }

    fun onPasswordChanged(value: String) {
        _uiState.update { it.copy(password = value, message = null) }
    }

    fun login() {
        val state = _uiState.value
        if (state.isSubmitting) return
        val username = state.username.trim()
        if (username.isBlank() || state.password.isBlank()) {
            _uiState.update { it.copy(message = "请输入用户名和密码。") }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isSubmitting = true, message = null) }
            // 登录成功后 SiteSession 会更新，MainActivity 随之切换到主界面。
            runCatching {
                withContext(Dispatchers.IO) { SiteApi.login(getApplication(), username, state.password) }
            }
                .onSuccess {
                    _uiState.update { it.copy(password = "", isSubmitting = false) }
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            isSubmitting = false,
                            message = error.message ?: "登录失败，请稍后重试。",
                        )
                    }
                }
        }
    }
}
