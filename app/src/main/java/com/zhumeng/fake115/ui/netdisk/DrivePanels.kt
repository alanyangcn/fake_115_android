package com.zhumeng.fake115.ui.netdisk

import android.app.Application
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.zhumeng.fake115.data.DriveOperations
import com.zhumeng.fake115.data.DrivePendingException
import com.zhumeng.fake115.ui.theme.AppTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.util.Locale

/** Activity-owned work survives configuration changes, including accepted sequential batches. */
class DrivePanelViewModel(application: Application) : AndroidViewModel(application) {
    private val api = DriveOperations(application)
    private val reads = Mutex()
    var panel by mutableStateOf<String?>(null); private set
    var page by mutableIntStateOf(1); private set
    var pages by mutableIntStateOf(1); private set
    var total by mutableIntStateOf(0); private set
    var items by mutableStateOf<List<JSONObject>>(emptyList()); private set
    var storage by mutableStateOf<JSONObject?>(null); private set
    var selected by mutableStateOf<Set<String>>(emptySet()); private set
    var busy by mutableStateOf(false); private set
    var loading by mutableStateOf(false); private set
    var message by mutableStateOf(""); private set
    var changed by mutableIntStateOf(0); private set
    var links by mutableStateOf("")
    var target by mutableStateOf("0")
    var labelId by mutableStateOf("")
    var labelName by mutableStateOf("")
    var labelColor by mutableStateOf("")
    private var generation = 0
    private var loadJob: Job? = null
    private var mutateJob: Job? = null

    fun reset() {
        loadJob?.cancel()
        mutateJob?.cancel()
        loadJob = null
        mutateJob = null
        generation++
        panel = null
        page = 1
        pages = 1
        total = 0
        items = emptyList()
        storage = null
        selected = emptySet()
        busy = false
        loading = false
        message = ""
        changed = 0
        links = ""
        target = "0"
        labelId = ""
        labelName = ""
        labelColor = ""
    }

    fun open(value: String?, cid: String) {
        if (busy || value == panel) return
        panel = value; page = 1; pages = 1; selected = emptySet(); items = emptyList()
        storage = null; message = ""; generation++; loading = false
        labelId = ""; labelName = ""; labelColor = ""
        target = cid
        if (value != null) refresh()
    }
    fun go(delta: Int) {
        if (busy || loading) return
        page = (page + delta).coerceIn(1, pages); selected = emptySet(); items = emptyList(); generation++; refresh()
    }
    fun toggle(id: String) { if (!busy) selected = if (id in selected) selected - id else selected + id }
    fun selectPage() { if (!busy) selected = if (items.all { it.optString("id") in selected }) emptySet() else items.map { it.optString("id") }.filter { it.isNotBlank() }.toSet() }
    fun refresh() { loadJob = viewModelScope.launch { load() } }
    private suspend fun load() {
        val resource = panel ?: return
        val requestPage = page
        val version = generation
        reads.withLock {
            if (version != generation) return@withLock
            loading = true
            try {
                val params = if (resource == "offline") mapOf("page" to "$requestPage") else mapOf("offset" to "${(requestPage - 1) * 30}", "limit" to "30")
                val raw = api.read(resource, if (resource == "storage") emptyMap() else params)
                if (version != generation) return@withLock
                val data = raw.optJSONObject("data")
                val array = when (resource) { "labels" -> data?.optJSONArray("list"); "recycle" -> raw.optJSONArray("data"); "offline" -> raw.optJSONArray("tasks"); else -> null }
                items = (0 until (array?.length() ?: 0)).mapNotNull { array?.optJSONObject(it) }
                selected = selected.intersect(items.map { it.optString("id") }.toSet())
                total = if (resource == "labels") data?.optInt("total") ?: 0 else raw.optInt("count")
                pages = if (resource == "offline") raw.optInt("page_count", 1).coerceAtLeast(1) else ((total + 29) / 30).coerceAtLeast(1)
                if (resource == "storage") {
                    val capacity = raw.optJSONObject("1")
                    require(capacity != null && capacity.optDouble("total", -1.0) >= 0 && capacity.optDouble("used", -1.0) >= 0) { "无法读取容量信息。" }
                    storage = capacity
                }
            } catch (e: CancellationException) { throw e
            } catch (e: Exception) { if (version == generation) {
                val error = resultError(e)
                message = if (message.isBlank()) error else "$message\n刷新失败：$error"
            } }
            finally { if (version == generation) loading = false }
        }
    }
    private fun resultError(e: Exception): String = if (e is DrivePendingException) "结果待确认，请刷新核实，勿重复提交。" else e.message?.takeIf { it.isNotBlank() } ?: "操作失败，请核实后重试。"
    private fun mutate(work: suspend () -> Unit) {
        if (busy) return
        busy = true; message = ""
        mutateJob = viewModelScope.launch {
            try { work() } catch (e: CancellationException) { throw e } catch (e: Exception) { message = resultError(e) }
            finally { busy = false; load() }
        }
    }
    fun saveLabel() {
        val name = labelName.trim(); val color = labelColor.trim(); val id = labelId
        if (name.isBlank() || (color.isNotEmpty() && !Regex("#[0-9a-fA-F]{6}").matches(color))) { message = "请输入标签名称，颜色使用 #RRGGBB 或留空。"; return }
        mutate {
            api.execute(if (id.isBlank()) "labelCreate" else "labelEdit", if (id.isBlank()) mapOf("name[]" to "$name\u0007$color") else mapOf("id" to id, "name" to name, "color" to color))
            labelId = ""; labelName = ""; labelColor = ""; changed++; message = "标签已保存。"
        }
    }
    fun deleteLabel(id: String) = mutate { api.execute("labelDelete", mapOf("id" to id)); changed++; message = "标签已删除。" }
    fun recycle(action: String, password: String = "", clear: Boolean = false) {
        val ids = selected.toList()
        if (!clear && ids.isEmpty()) return
        mutate {
            if (clear) { api.execute("clean", mapOf("password" to password, "confirmation" to "清空回收站")); selected = emptySet(); changed++; message = "回收站已清空。" }
            else {
                var succeeded = 0; var failed = 0; var pending = 0
                val details = mutableListOf<String>()
                val names = items.associate { it.optString("id") to it.optString("file_name") }
                for ((index, id) in ids.withIndex()) {
                    try {
                        api.execute(action, if (action == "restore") mapOf("rid[0]" to id) else mapOf("rid[0]" to id, "password" to password, "confirmation" to "永久删除"))
                        selected = selected - id; succeeded++; changed++
                    } catch (e: CancellationException) { throw e
                    } catch (e: DrivePendingException) {
                        pending++
                        details += "${names[id] ?: id}：${resultError(e)}"
                        val remaining = ids.size - index - 1
                        if (remaining > 0) details += "剩余 $remaining 项未执行"
                        break
                    } catch (e: Exception) {
                        failed++
                        details += "${names[id] ?: id}：${resultError(e)}"
                    }
                }
                message = "成功 $succeeded 项，失败 $failed 项，待确认 $pending 项。" +
                    (if (pending > 0) "请刷新核实待确认项，勿重复提交。" else "") +
                    (if (details.isNotEmpty()) "\n" + details.joinToString("\n") else "")
            }
        }
    }
    fun addOffline() {
        val urls = links.lineSequence().map(String::trim).filter(String::isNotBlank).distinct().toList()
        val cid = target.trim()
        if (urls.size !in 1..100) { message = "请输入 1 至 100 个链接，每行一个（重复链接只提交一次）。"; return }
        if (!Regex("\\d+").matches(cid)) { message = "请输入有效目标目录 ID。"; return }
        mutate {
            var count = 0
            for ((index, url) in urls.withIndex()) {
                try {
                    api.execute("offlineAdd", mapOf("url" to url, "wp_path_id" to cid))
                    count++; changed++; links = urls.drop(index + 1).joinToString("\n")
                } catch (e: CancellationException) { throw e
                } catch (e: Exception) { message = "已提交 $count 条，剩余 ${urls.size - count} 条。${resultError(e)}"; return@mutate }
            }
            message = "已提交 $count 条云任务。"
        }
    }
    fun removeOffline(hash: String) = mutate { api.execute("offlineDelete", mapOf("hash[0]" to hash)); changed++; message = "任务已移除，文件已保留。" }
}

@Composable
fun DrivePanels(panel: String?, currentCid: String, onDismiss: () -> Unit, onLabelFilter: (String) -> Unit, onChanged: () -> Unit) {
    val vm: DrivePanelViewModel = viewModel()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val colors = AppTheme.colors
    var confirmation by remember { mutableStateOf<String?>(null) }
    var confirmationId by remember { mutableStateOf("") }
    var typed by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    val changedCallback by rememberUpdatedState(onChanged)
    var lastHandledChangeVersion by rememberSaveable { mutableIntStateOf(vm.changed) }
    LaunchedEffect(panel) { vm.open(panel, currentCid); confirmation = null; password = ""; typed = "" }
    LaunchedEffect(vm.changed) {
        if (vm.changed > lastHandledChangeVersion) {
            lastHandledChangeVersion = vm.changed
            changedCallback()
        } else if (vm.changed < lastHandledChangeVersion) {
            lastHandledChangeVersion = vm.changed
        }
    }
    LaunchedEffect(panel, lifecycle) {
        if (panel == "offline") lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) { delay(15_000); if (!vm.busy && !vm.loading) vm.refresh() }
        }
    }
    if (panel == null) return
    Dialog(onDismissRequest = { if (!vm.busy) onDismiss() }, properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnBackPress = !vm.busy, dismissOnClickOutside = !vm.busy)) {
        Surface(modifier = Modifier.fillMaxWidth().fillMaxHeight(.92f).padding(12.dp), color = colors.appBackground, contentColor = colors.textPrimary, shape = MaterialTheme.shapes.large) {
            Column(Modifier.padding(16.dp)) {
                Text(when (panel) { "labels" -> "标签管理"; "recycle" -> "回收站"; "offline" -> "云下载"; else -> "存储容量" }, style = MaterialTheme.typography.titleLarge)
                if (vm.busy || vm.loading) LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 8.dp))
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (vm.message.isNotBlank()) Text(vm.message, modifier = Modifier.padding(vertical = 8.dp), color = colors.accentText)
                    when (panel) {
                        "labels" -> {
                            Text("点击筛选将使用该标签筛选网盘。")
                            OutlinedTextField(vm.labelName, { vm.labelName = it }, label = { Text(if (vm.labelId.isBlank()) "新标签名称" else "编辑标签名称") }, enabled = !vm.busy, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(vm.labelColor, { vm.labelColor = it }, label = { Text("颜色 #RRGGBB（可选）") }, enabled = !vm.busy, modifier = Modifier.fillMaxWidth())
                            Row { Button(onClick = vm::saveLabel, enabled = !vm.busy) { Text("保存标签") }; TextButton(onClick = { vm.labelId = ""; vm.labelName = ""; vm.labelColor = "" }, enabled = !vm.busy) { Text("重置") } }
                            vm.items.forEach { item ->
                                Text(item.optString("name"), style = MaterialTheme.typography.titleMedium)
                                Row {
                                    TextButton(onClick = { onLabelFilter(item.optString("id")); onDismiss() }, enabled = !vm.busy) { Text("筛选") }
                                    TextButton(onClick = { vm.labelId = item.optString("id"); vm.labelName = item.optString("name"); vm.labelColor = item.optString("color") }, enabled = !vm.busy) { Text("编辑") }
                                    TextButton(onClick = { confirmationId = item.optString("id"); confirmation = "删除标签" }, enabled = !vm.busy) { Text("删除") }
                                }
                                HorizontalDivider()
                            }
                        }
                        "recycle" -> {
                            Text("已选 ${vm.selected.size} 项；翻页会清空选择。")
                            Row { TextButton(onClick = vm::selectPage, enabled = !vm.busy && vm.items.isNotEmpty()) { Text("当前页全选/取消") }; TextButton(onClick = { vm.recycle("restore") }, enabled = !vm.busy && vm.selected.isNotEmpty()) { Text("还原") } }
                            Row { TextButton(onClick = { typed = ""; password = ""; confirmation = "永久删除" }, enabled = !vm.busy && vm.selected.isNotEmpty()) { Text("永久删除所选") }; TextButton(onClick = { typed = ""; password = ""; confirmation = "清空回收站" }, enabled = !vm.busy) { Text("清空回收站") } }
                            vm.items.forEach { item ->
                                Row { Checkbox(item.optString("id") in vm.selected, { vm.toggle(item.optString("id")) }, enabled = !vm.busy); Column(Modifier.weight(1f)) { Text(item.optString("file_name")); Text("${drivePanelBytes(item.optDouble("file_size"))} · ${item.optString("dtime")}", color = colors.textTertiary); Text(item.optString("parent_name"), color = colors.textTertiary) } }
                                HorizontalDivider()
                            }
                        }
                        "offline" -> {
                            OutlinedTextField(vm.links, { vm.links = it }, label = { Text("每行一个 HTTP / magnet / ed2k 链接") }, enabled = !vm.busy, minLines = 3, maxLines = 6, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(vm.target, { vm.target = it }, label = { Text("目标目录 ID（默认当前目录）") }, enabled = !vm.busy, modifier = Modifier.fillMaxWidth())
                            Button(onClick = vm::addOffline, enabled = !vm.busy) { Text("依次添加") }
                            Text("面板在前台时每 15 秒刷新。移除任务会保留文件。", color = colors.textTertiary)
                            vm.items.forEach { item ->
                                Text(item.optString("name"), style = MaterialTheme.typography.titleMedium)
                                val progress = item.optDouble("percentDone", 0.0).coerceIn(0.0, 100.0)
                                Text("${item.optString("status_text", item.optString("display_status", item.optString("status")))} · ${progress.toInt()}%")
                                LinearProgressIndicator(progress = { (progress / 100).toFloat() }, modifier = Modifier.fillMaxWidth())
                                Text("${drivePanelBytes(item.optDouble("size"))} · ${drivePanelBytes(item.optDouble("rateDownload"))}/s", color = colors.textTertiary)
                                TextButton(onClick = { confirmationId = item.optString("info_hash"); confirmation = "移除云任务" }, enabled = !vm.busy) { Text("移除任务") }
                                HorizontalDivider()
                            }
                        }
                        "storage" -> vm.storage?.let { capacity ->
                            val used = capacity.optDouble("used"); val total = capacity.optDouble("total")
                            Text("已用 ${drivePanelBytes(used)}", style = MaterialTheme.typography.headlineSmall)
                            Text("总容量 ${drivePanelBytes(total)}")
                            Text("剩余 ${drivePanelBytes((total - used).coerceAtLeast(0.0))}")
                            LinearProgressIndicator(progress = { if (total > 0) (used / total).toFloat().coerceIn(0f, 1f) else 0f }, modifier = Modifier.fillMaxWidth())
                        }
                    }
                    if (!vm.loading && panel != "storage" && vm.items.isEmpty()) Text("暂无数据", color = colors.textTertiary)
                }
                if (panel != "storage") Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = { vm.go(-1) }, enabled = !vm.busy && !vm.loading && vm.page > 1) { Text("上一页") }
                    Text("${vm.page}/${vm.pages} · ${vm.total} 项", Modifier.padding(top = 12.dp))
                    TextButton(onClick = { vm.go(1) }, enabled = !vm.busy && !vm.loading && vm.page < vm.pages) { Text("下一页") }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = vm::refresh, enabled = !vm.busy && !vm.loading) { Text("刷新") }
                    TextButton(onClick = onDismiss, enabled = !vm.busy) { Text(if (vm.busy) "处理中" else "关闭") }
                }
            }
        }
    }
    confirmation?.let { action ->
        val destructive = action == "永久删除" || action == "清空回收站"
        AlertDialog(onDismissRequest = { confirmation = null; password = "" }, containerColor = colors.elevatedSurface,
            title = { Text(action) }, text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(when (action) { "永久删除" -> "永久删除所选 ${vm.selected.size} 项，无法撤销。"; "清空回收站" -> "永久删除回收站全部内容，包含其他页面，无法撤销。"; "移除云任务" -> "仅移除此云任务，保留已下载文件。"; else -> "删除此标签？" })
                    if (destructive) {
                        OutlinedTextField(typed, { typed = it }, label = { Text("输入“$action”确认") })
                        OutlinedTextField(password, { password = it.take(128) }, label = { Text("安全密码（如已设置）") }, visualTransformation = PasswordVisualTransformation())
                    }
                }
            }, confirmButton = {
                TextButton(enabled = !destructive || typed == action, onClick = {
                    when (action) { "永久删除" -> vm.recycle("clean", password); "清空回收站" -> vm.recycle("clean", password, clear = true); "移除云任务" -> vm.removeOffline(confirmationId); else -> vm.deleteLabel(confirmationId) }
                    confirmation = null; password = ""; typed = ""
                }) { Text("确认") }
            }, dismissButton = { TextButton(onClick = { confirmation = null; password = "" }) { Text("取消") } })
    }
}

private fun drivePanelBytes(bytes: Double): String {
    if (!bytes.isFinite() || bytes <= 0) return "0 B"
    val units = arrayOf("B", "KB", "MB", "GB", "TB", "PB")
    var value = bytes; var unit = 0
    while (value >= 1024 && unit < units.lastIndex) { value /= 1024; unit++ }
    return String.format(Locale.ROOT, "%.1f %s", value, units[unit])
}
