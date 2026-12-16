package com.zhumeng.fake115.ui.netdisk

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zhumeng.fake115.data.SiteSession
import com.zhumeng.fake115.ui.theme.AppTheme
import com.zhumeng.fake115.ui.theme.Fake115Theme
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

class RecycleBinActivity : ComponentActivity() {
    private val vm by viewModels<DrivePanelViewModel>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            Fake115Theme {
                val user by remember { SiteSession.userFlow(applicationContext) }.collectAsState()
                LaunchedEffect(user) {
                    if (user == null) finish() else vm.open("recycle", "0")
                }
                if (user != null) {
                    BackHandler { if (!vm.busy) finish() }
                    RecycleBinScreen(vm, ::finish)
                }
            }
        }
    }

    override fun finish() {
        if (vm.changed > 0) setResult(RESULT_OK)
        super.finish()
    }
}

private val deletionTime = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.systemDefault())

@Composable
private fun RecycleBinScreen(vm: DrivePanelViewModel, onBack: () -> Unit) {
    val colors = AppTheme.colors
    val ready = !vm.busy && !vm.loading
    var confirmation by remember { mutableStateOf<String?>(null) }
    Surface(Modifier.fillMaxSize(), color = colors.appBackground, contentColor = colors.textPrimary) {
        Column(Modifier.safeDrawingPadding().padding(horizontal = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack, enabled = !vm.busy) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回")
                }
                Text("回收站", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                IconButton(onClick = vm::refresh, enabled = ready) { Icon(Icons.Rounded.Refresh, "刷新") }
                if (vm.selected.isEmpty()) {
                    TextButton(onClick = { confirmation = "清空回收站" }, enabled = ready && vm.total > 0) {
                        Text("清空回收站", color = if (ready && vm.total > 0) colors.danger else colors.textTertiary)
                    }
                }
            }
            if (vm.loading || vm.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = vm::selectPage, enabled = ready && vm.items.isNotEmpty()) {
                    Text(if (vm.selected.isNotEmpty() && vm.selected.size == vm.items.size) "取消全选" else "全选本页")
                }
                Text(if (vm.selected.isEmpty()) "共 ${vm.total} 项" else "本页已选 ${vm.selected.size} 项",
                    color = colors.textSecondary, style = MaterialTheme.typography.bodySmall)
            }
            if (vm.message.isNotBlank()) {
                Text(vm.message, Modifier.heightIn(max = 88.dp).verticalScroll(rememberScrollState()).padding(8.dp),
                    color = colors.accentText, style = MaterialTheme.typography.bodySmall)
            }
            if (vm.items.isEmpty()) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    if (ready && vm.panel != null) Text(if (vm.total == 0 && vm.message.isBlank()) "回收站为空" else "暂无文件", color = colors.textTertiary)
                }
            } else {
                LazyColumn(Modifier.weight(1f)) {
                    items(vm.items) { file ->
                        val id = file.optString("id")
                        val enabled = ready && id.isNotBlank()
                        val time = file.optString("dtime")
                        val date = time.toLongOrNull()?.takeIf { it in 1..9999999999L }
                            ?.let { deletionTime.format(Instant.ofEpochSecond(it)) } ?: time
                        Row(Modifier.fillMaxWidth().clickable(enabled) { vm.toggle(id) }.padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(id in vm.selected, null, Modifier.padding(horizontal = 12.dp), enabled = enabled)
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(file.optString("file_name"), maxLines = 2, overflow = TextOverflow.Ellipsis)
                                val parent = file.optString("parent_name")
                                if (parent.isNotBlank()) Text("原目录：$parent", maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    color = colors.textSecondary, style = MaterialTheme.typography.bodySmall)
                                Text(listOfNotNull(file.optDouble("file_size").takeIf { it > 0 }?.let(::drivePanelBytes),
                                    date.takeIf { it.isNotBlank() }).joinToString(" · "),
                                    color = colors.textTertiary, style = MaterialTheme.typography.bodySmall)
                            }
                            if (vm.selected.isEmpty()) {
                                TextButton(onClick = { vm.recycle("restore", restoreId = id) }, enabled = enabled) { Text("恢复") }
                            }
                        }
                        HorizontalDivider()
                    }
                }
            }
            if (vm.selected.isNotEmpty()) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = { confirmation = "永久删除" }, enabled = ready) { Text("永久删除所选", color = colors.danger) }
                    Button(onClick = { vm.recycle("restore") }, enabled = ready) { Text("恢复所选 (${vm.selected.size})") }
                }
            }
            if (vm.pages > 1) {
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    TextButton({ vm.go(-1) }, enabled = ready && vm.page > 1) { Text("上一页") }
                    Text("${vm.page} / ${vm.pages}")
                    TextButton({ vm.go(1) }, enabled = ready && vm.page < vm.pages) { Text("下一页") }
                }
            }
        }
    }
    confirmation?.let { action ->
        var typed by remember { mutableStateOf("") }
        var password by remember { mutableStateOf("") }
        val clear = action == "清空回收站"
        AlertDialog(
            onDismissRequest = { confirmation = null },
            containerColor = colors.elevatedSurface,
            title = { Text(action) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (clear) "将永久删除所有页面的全部文件，无法撤销。" else "将永久删除所选 ${vm.selected.size} 项，无法撤销。")
                    OutlinedTextField(typed, { typed = it }, label = { Text("输入“$action”确认") }, singleLine = true)
                    OutlinedTextField(password, { password = it.take(128) }, label = { Text("安全密码（如已设置）") },
                        singleLine = true, visualTransformation = PasswordVisualTransformation())
                }
            },
            confirmButton = {
                TextButton(enabled = ready && typed == action, onClick = {
                    vm.recycle("clean", password, clear = clear)
                    confirmation = null
                }) { Text(action) }
            },
            dismissButton = { TextButton(onClick = { confirmation = null }) { Text("取消") } }
        )
    }
}
