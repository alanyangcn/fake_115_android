package com.zhumeng.fake115.update

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.zhumeng.fake115.BuildConfig

@Composable
fun UpdateDialog(model: UpdateViewModel = viewModel()) {
    val state by model.state.collectAsState()
    val context = LocalContext.current
    fun install() {
        val file = model.state.value.apk ?: return
        try {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", file)
            context.startActivity(Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            })
        } catch (e: Exception) { model.installationError(e.message ?: "无法打开安装程序") }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (context.packageManager.canRequestPackageInstalls()) install()
        else model.installationError("尚未允许安装，请点击安装并授权")
    }
    fun requestInstall() {
        if (context.packageManager.canRequestPackageInstalls()) install()
        else {
            try {
                permission.launch(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")))
            } catch (e: Exception) { model.installationError("无法打开安装权限设置") }
        }
    }
    var autoInstallRequested by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(state.apk) {
        if (state.apk == null) autoInstallRequested = false
        else if (!autoInstallRequested) {
            autoInstallRequested = true
            requestInstall()
        }
    }
    val release = state.release
    if (release != null) {
        AlertDialog(
            onDismissRequest = model::dismiss,
            title = { Text("发现新版本 ${release.tag}") },
            text = {
                Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                    Text(release.notes.ifBlank { "修复问题并改进使用体验" })
                    if (state.downloading) {
                        Text("正在下载 ${state.progress}%")
                        LinearProgressIndicator(progress = { state.progress / 100f })
                    }
                    state.message?.let { Text(it) }
                    if (state.apk != null) Text("安装包已校验，请确认系统安装提示")
                }
            },
            confirmButton = {
                TextButton(enabled = !state.downloading, onClick = {
                    if (state.apk != null) requestInstall() else model.download()
                }) { Text(if (state.apk != null) "安装" else "下载并更新") }
            },
            dismissButton = { TextButton(enabled = !state.downloading, onClick = model::dismiss) { Text("稍后") } },
        )
    } else if (state.message != null) {
        AlertDialog(onDismissRequest = model::dismiss,
            title = { Text("检查更新") }, text = { Text(state.message!!) },
            confirmButton = { TextButton(onClick = model::dismiss) { Text("确定") } })
    }
}

@Composable
fun UpdateCheckButton(model: UpdateViewModel = viewModel()) {
    val state by model.state.collectAsState()
    TextButton(enabled = !state.checking && !state.downloading, onClick = { model.check() }) {
        Text(if (state.checking) "正在检查…" else "检查更新 · ${BuildConfig.VERSION_NAME}")
    }
}
