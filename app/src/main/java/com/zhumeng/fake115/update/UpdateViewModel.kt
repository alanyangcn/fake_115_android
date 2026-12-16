package com.zhumeng.fake115.update

import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.zhumeng.fake115.BuildConfig
import com.zhumeng.fake115.data.AppSettings
import com.zhumeng.fake115.data.HttpClients
import com.zhumeng.fake115.data.awaitResponse
import com.zhumeng.fake115.data.readBoundedUtf8
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext

data class UpdateState(
    val checking: Boolean = false,
    val release: UpdateRelease? = null,
    val downloading: Boolean = false,
    val progress: Int = 0,
    val apk: File? = null,
    val message: String? = null,
)

class UpdateViewModel(application: Application) : AndroidViewModel(application) {
    private val prefs = application.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val mutableState = MutableStateFlow(UpdateState())
    val state = mutableState.asStateFlow()
    init { check(manual = false) }

    fun check(manual: Boolean = true) {
        if (state.value.checking || state.value.downloading) return
        if (!manual) {
            val lastSuccessCheckMs = prefs.getLong(KEY_LAST_SUCCESS_CHECK_MS, 0L)
            if (shouldSkipAutoUpdateCheck(lastSuccessCheckMs, System.currentTimeMillis())) {
                return
            }
        }
        mutableState.value = UpdateState(checking = true)
        viewModelScope.launch {
            try {
                val release = withContext(Dispatchers.IO) {
                    val baseUrl = AppSettings.getApiBaseUrl(getApplication())
                    val request = Request.Builder()
                        .url("$baseUrl/api/app-releases/latest")
                        .header("Accept", "application/json")
                        .header("User-Agent", "Fake115/${BuildConfig.VERSION_NAME}")
                        .build()
                    HttpClients.shared.awaitResponse(request).use { response ->
                        if (response.code == 404) return@withContext null
                        check(response.isSuccessful) { "检查失败（HTTP ${response.code}），请稍后重试" }
                        UpdateRelease.parse(JSONObject(response.body.readBoundedUtf8(1_000_000)), BuildConfig.VERSION_CODE, baseUrl)
                    }
                }
                prefs.edit().putLong(KEY_LAST_SUCCESS_CHECK_MS, System.currentTimeMillis()).apply()
                mutableState.value = UpdateState(release = release, message = if (manual && release == null) "暂无可安装的新版本" else null)
            } catch (e: CancellationException) { throw e
            } catch (e: Exception) {
                mutableState.value = UpdateState(message = if (manual) e.message ?: "检查更新失败" else null)
            }
        }
    }

    fun dismiss() {
        if (!state.value.downloading) mutableState.value = UpdateState()
    }
    fun installationError(message: String) { mutableState.update { it.copy(message = message) } }

    fun download() {
        val release = state.value.release ?: return
        if (state.value.downloading) return
        mutableState.update { it.copy(downloading = true, message = null, progress = 0) }
        viewModelScope.launch {
            try {
                val file = withContext(Dispatchers.IO) {
                    val directory = File(getApplication<Application>().cacheDir, "updates").apply { mkdirs() }
                    directory.listFiles()?.forEach { it.delete() }
                    val partial = File(directory, "update.part")
                    try {
                        val request = Request.Builder().url(release.url).build()
                        HttpClients.shared.awaitResponse(request).use { response ->
                            check(response.isSuccessful) { "下载失败（HTTP ${response.code}）" }
                            val body = checkNotNull(response.body) { "下载内容为空" }
                            val digest = MessageDigest.getInstance("SHA-256")
                            var downloaded = 0L
                            body.byteStream().use { input ->
                                partial.outputStream().use { output ->
                                    val buffer = ByteArray(64 * 1024)
                                    while (true) {
                                        coroutineContext.ensureActive()
                                        val count = input.read(buffer)
                                        if (count < 0) break
                                        downloaded += count
                                        check(downloaded <= release.size) { "安装包大小异常" }
                                        digest.update(buffer, 0, count)
                                        output.write(buffer, 0, count)
                                        mutableState.update { it.copy(progress = (downloaded * 100 / release.size).toInt()) }
                                    }
                                }
                            }
                            check(downloaded == release.size) { "安装包下载不完整，请重试" }
                            val hash = digest.digest().joinToString("") { "%02x".format(it) }
                            check(hash == release.sha256) { "安装包校验失败，请重试" }
                        }
                        validatePackage(partial, release)
                        val apk = File(directory, "fake115-${release.tag}.apk")
                        check(partial.renameTo(apk)) { "保存安装包失败" }
                        apk
                    } finally { partial.delete() }
                }
                mutableState.update { it.copy(downloading = false, apk = file) }
            } catch (e: CancellationException) { throw e
            } catch (e: Exception) {
                mutableState.update { it.copy(downloading = false, message = e.message ?: "下载更新失败") }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun validatePackage(file: File, release: UpdateRelease) {
        val app = getApplication<Application>()
        val manager = app.packageManager
        val candidate = checkNotNull(manager.getPackageArchiveInfo(file.absolutePath, PackageManager.GET_SIGNING_CERTIFICATES)) { "安装包无法解析" }
        check(candidate.packageName == app.packageName && candidate.longVersionCode == release.code.toLong()) { "安装包版本或包名不匹配" }
        val current = manager.getPackageInfo(app.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        val installedSigners = current.signingInfo?.apkContentsSigners?.map { it.toCharsString() }?.toSet()
        val newSigners = candidate.signingInfo?.apkContentsSigners?.map { it.toCharsString() }?.toSet()
        check(!installedSigners.isNullOrEmpty() && installedSigners == newSigners) { "安装包签名不一致，无法覆盖当前应用；请确认使用相同的发布签名" }
    }

    companion object {
        private const val PREFS_NAME = "update_prefs"
        private const val KEY_LAST_SUCCESS_CHECK_MS = "last_success_check_ms"
    }
}

internal const val AUTO_UPDATE_CHECK_COOLDOWN_MS = 12L * 60L * 60L * 1000L

internal fun shouldSkipAutoUpdateCheck(
    lastSuccessCheckMs: Long,
    nowMs: Long,
    cooldownMs: Long = AUTO_UPDATE_CHECK_COOLDOWN_MS,
): Boolean {
    if (lastSuccessCheckMs <= 0L) return false
    val elapsed = nowMs - lastSuccessCheckMs
    return elapsed in 0L until cooldownMs
}
