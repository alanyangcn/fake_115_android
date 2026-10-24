package com.zhumeng.fake115.ui.netdisk

import android.text.Html
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.zhumeng.fake115.data.DriveContracts
import com.zhumeng.fake115.data.DriveOperations
import com.zhumeng.fake115.data.NetDiskRepository
import com.zhumeng.fake115.data.model.NetDiskFile
import com.zhumeng.fake115.data.model.NetDiskQuery
import com.zhumeng.fake115.data.model.NetDiskResponse
import com.zhumeng.fake115.data.model.FavoriteFilterMode
import com.zhumeng.fake115.ui.theme.AppTheme

@Composable
fun DriveManagementBar(files: NetDiskUiState, viewModel: NetDiskViewModel, manager: DriveManagementViewModel) {
    val state by manager.state.collectAsState()
    var panel by rememberSaveable { mutableStateOf<String?>(null) }
    var operation by rememberSaveable { mutableStateOf<String?>(null) }
    var menu by remember { mutableStateOf(false) }
    var categoryMenu by remember { mutableStateOf(false) }
    val chosen = files.files.filter { it.id in state.selected }
    val colors = AppTheme.colors
    val categories = linkedMapOf("" to "全部", "4" to "视频", "3" to "音频", "2" to "图片", "1" to "文档", "6" to "软件", "5" to "压缩包", "other" to "其他")
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            Box {
                TextButton(enabled = !state.busy, onClick = { categoryMenu = true }) { Text(categories[files.category] ?: "分类", color = colors.accentText) }
                DropdownMenu(expanded = categoryMenu, onDismissRequest = { categoryMenu = false }) {
                    categories.forEach { (id, name) -> DropdownMenuItem(text = { Text(name) }, onClick = { categoryMenu = false; viewModel.setCategory(id) }) }
                }
            }
            TextButton(enabled = !state.busy, onClick = { viewModel.setSearchAll(!files.searchAll) }) { Text(if (files.searchAll) "搜索：全盘" else "搜索：当前目录", color = colors.accentText) }
            TextButton(enabled = !state.busy, onClick = manager::selectionMode) { Text(if (state.selectionMode) "退出多选" else "多选", color = colors.accentText) }
            TextButton(enabled = !state.busy, onClick = { operation = "folders" }) { Text("新建", color = colors.accentText) }
            TextButton(enabled = !state.busy && !files.isLoading, onClick = viewModel::refresh) { Text("刷新", color = colors.accentText) }
            Box {
                TextButton(enabled = !state.busy, onClick = { menu = true }) { Text("更多", color = colors.accentText) }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    listOf("labels" to "文件标签", "recycle" to "回收站", "offline" to "云下载", "storage" to "容量").forEach { (key, name) ->
                        DropdownMenuItem(text = { Text(name) }, onClick = { menu = false; panel = key })
                    }
                    DropdownMenuItem(text = { Text("加载全部") }, enabled = !files.isLoadingAll, onClick = { menu = false; viewModel.loadAllFiles() })
                }
            }
            if (state.clipboard.isNotEmpty()) TextButton(enabled = !state.busy, onClick = { operation = "paste" }) { Text("粘贴 ${state.clipboard.size} 项", color = colors.accentText) }
        }
        if (files.labelFilter.isNotEmpty()) TextButton(onClick = { viewModel.setLabelFilter("") }) { Text("已按标签筛选 · 清除") }
        if (files.favoriteFilter == FavoriteFilterMode.Unfavorite || files.durationSortOrder != null) Text("未星标筛选 / 时长排序仅作用于已加载数据", color = colors.textTertiary, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 12.dp))
        if (state.selectionMode) {
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                TextButton(enabled = !state.busy, onClick = { manager.selectPage(files.files) }) { Text("全选当前页 (${state.selected.size})") }
                TextButton(enabled = !state.busy, onClick = manager::resetSelection) { Text("清除") }
                TextButton(enabled = chosen.isNotEmpty() && !state.busy, onClick = { operation = "actions" }) { Text("操作选中项") }
            }
            Text("点按选择，长按可选中锚点至此项的范围", color = colors.textTertiary, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 12.dp))
        }
        if (files.isLoadingAll) Text("正在加载全部文件…", color = colors.textSecondary, modifier = Modifier.padding(horizontal = 12.dp))
        if (files.errorMessage != null && files.files.isNotEmpty()) Text(files.errorMessage, color = colors.danger, modifier = Modifier.padding(horizontal = 12.dp))
        if (state.busy) { LinearProgressIndicator(Modifier.fillMaxWidth()); Text(state.progress, color = colors.textSecondary, modifier = Modifier.padding(8.dp)) }
    }
    DrivePanels(panel, files.currentCid, onDismiss = { panel = null }, onLabelFilter = { panel = null; viewModel.setLabelFilter(it) }, onChanged = viewModel::refresh)
    if (state.result.isNotEmpty()) DriveDialog("操作结果", { manager.clearResult() }, confirm = { TextButton(onClick = manager::clearResult) { Text("知道了") } }) { Text(state.result) }
    if (operation == "actions") DriveDialog("已选 ${chosen.size} 项", { operation = null }) {
        val actions = listOf("rename" to "重命名", "parentRename" to "以父目录命名", "copyClipboard" to "复制", "cutClipboard" to "剪切", "copy" to "复制到…", "move" to "移动到…", "delete" to "移至回收站", "star" to "设为星标", "unstar" to "取消星标", "top" to "置顶", "untop" to "取消置顶", "tag" to "添加 / 移除标签", "note" to "编辑备注")
        actions.forEach { (key, name) -> TextButton(enabled = key != "note" || chosen.size == 1, onClick = {
            when (key) {
                "copyClipboard", "cutClipboard" -> { manager.clipboard(chosen, key == "cutClipboard"); operation = null }
                "star", "unstar", "top", "untop" -> {
                    val star = key == "star" || key == "unstar"
                    manager.run(if (star) "star" else "top", chosen.map { it.id to mapOf("file_id" to it.id, (if (star) "star" else "top") to if (key == "star" || key == "top") "1" else "0") }); operation = null
                }
                else -> operation = key
            }
        }) { Text(name) } }
    }
    when (operation) {
        "folders", "rename", "parentRename", "note" -> DriveEditDialog(operation!!, files.currentCid, chosen, onDismiss = { operation = null }, onSubmit = { action, entries -> manager.run(action, entries); operation = null })
        "copy", "move" -> DriveFolderDialog(chosen.map { it.id }.toSet(), onDismiss = { operation = null }, onChoose = { target -> manager.run(operation!!, chosen.map { it.id to mapOf("fid[0]" to it.id, "pid" to target) }); operation = null })
        "paste" -> DriveDialog("粘贴到当前目录", { operation = null }, confirm = { TextButton(onClick = { manager.run(if (state.cut) "move" else "copy", state.clipboard.map { it.id to mapOf("fid[0]" to it.id, "pid" to files.currentCid) }, true); operation = null }) { Text("确认粘贴") } }) { Text("将 ${state.clipboard.size} 项${if (state.cut) "移动" else "复制"}到 ${files.path.lastOrNull()?.name ?: "根目录"}") }
        "delete" -> DriveDialog("移至回收站", { operation = null }, confirm = { TextButton(onClick = { manager.run("delete", chosen.map { it.id to mapOf("fid[0]" to it.id) }); operation = null }) { Text("确认删除") } }) { Text("将选中的 ${chosen.size} 项移至回收站，可在回收站还原。") }
        "tag" -> DriveTagDialog(chosen, { operation = null }) { entries -> manager.run("tag", entries); operation = null }
    }
}

@Composable
internal fun DriveDialog(title: String, onDismiss: () -> Unit, confirm: @Composable () -> Unit = {}, content: @Composable ColumnScope.() -> Unit) {
    AlertDialog(onDismissRequest = onDismiss, title = { Text(title) }, text = { Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp), content = content) }, confirmButton = confirm, dismissButton = { TextButton(onClick = onDismiss) { Text("关闭") } }, containerColor = AppTheme.colors.elevatedSurface, titleContentColor = AppTheme.colors.textPrimary, textContentColor = AppTheme.colors.textSecondary)
}

@Composable
private fun DriveEditDialog(kind: String, cid: String, files: List<NetDiskFile>, onDismiss: () -> Unit, onSubmit: (String, List<Pair<String, Map<String, String>>>) -> Unit) {
    val context = LocalContext.current
    val repository = remember { NetDiskRepository(context.applicationContext) }
    var text by rememberSaveable { mutableStateOf(if (kind == "rename" && files.size == 1) files.first().name else "") }
    var start by rememberSaveable { mutableStateOf("1") }
    var extension by rememberSaveable { mutableStateOf(true) }
    var loading by remember { mutableStateOf(kind == "note" || kind == "parentRename") }
    var error by remember { mutableStateOf<String?>(null) }
    var parentNames by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    LaunchedEffect(kind) {
        try {
            if (kind == "note") text = Html.fromHtml(repository.fetchFileDetail(files.single().id, files.single().isDirectory).desc, Html.FROM_HTML_MODE_LEGACY).toString()
            if (kind == "parentRename") parentNames = files.associate { file ->
                val detail = repository.fetchFileDetail(file.id, file.isDirectory)
                val parent = detail.paths.lastOrNull() ?: error("无法确认父目录")
                require(parent.fileId != "0") { "根目录项目没有可用的父目录名称" }
                file.id to DriveContracts.name(parent.fileName)
            }
        } catch (e: Exception) { error = e.message ?: "读取失败" } finally { loading = false }
    }
    val preview = runCatching {
        when {
            kind == "parentRename" -> files.map { file -> file.id to DriveContracts.name((parentNames[file.id] ?: error("正在读取父目录")) + if (!file.isDirectory && file.name.lastIndexOf('.') > 0) file.name.substring(file.name.lastIndexOf('.')) else "") }
            kind != "rename" -> emptyList()
            files.size == 1 -> listOf(files.single().id to DriveContracts.name(text))
            else -> DriveContracts.renamePreview(files, text, start.toIntOrNull() ?: -1, extension)
        }
    }
    val title = when (kind) { "folders" -> "新建文件夹"; "note" -> "编辑备注"; "parentRename" -> "以父目录命名"; else -> "重命名" }
    DriveDialog(title, onDismiss, confirm = {
        TextButton(enabled = !loading && error == null && (kind == "note" || kind == "folders" && text.isNotBlank() || kind in listOf("rename", "parentRename") && preview.isSuccess), onClick = {
            try {
                val entries = when (kind) {
                    "folders" -> listOf(cid to mapOf("pid" to cid, "cname" to DriveContracts.name(text)))
                    "note" -> listOf(files.single().id to mapOf("fid" to files.single().id, "file_desc" to text))
                    else -> preview.getOrThrow().map { (id, name) -> id to mapOf("files_new_name[$id]" to name) }
                }
                onSubmit(if (kind == "parentRename") "rename" else kind, entries)
            } catch (e: Exception) { error = e.message }
        }) { Text("确定") }
    }) {
        if (loading) CircularProgressIndicator()
        if (kind != "parentRename") OutlinedTextField(value = text, onValueChange = { text = it; if (kind != "note") error = null }, enabled = !loading && !(kind == "note" && error != null), label = { Text(if (kind == "note") "备注" else if (files.size > 1 && kind == "rename") "名称前缀" else "名称") }, modifier = Modifier.fillMaxWidth(), minLines = if (kind == "note") 3 else 1)
        if (kind == "rename" && files.size > 1) {
            OutlinedTextField(value = start, onValueChange = { start = it }, label = { Text("起始序号") })
            Row { Checkbox(checked = extension, onCheckedChange = { extension = it }); Text("保留扩展名") }
        }
        if (kind in listOf("rename", "parentRename")) {
            Text("预览（${files.size} 项）")
            preview.getOrNull()?.forEach { (id, name) -> Text("${files.firstOrNull { it.id == id }?.name} → $name", style = MaterialTheme.typography.bodySmall) }
            preview.exceptionOrNull()?.message?.let { Text(it) }
        }
        error?.let { Text(it, color = AppTheme.colors.danger) }
    }
}

@Composable
private fun DriveFolderDialog(excluded: Set<String>, onDismiss: () -> Unit, onChoose: (String) -> Unit) {
    val context = LocalContext.current
    val repository = remember { NetDiskRepository(context.applicationContext) }
    var cid by rememberSaveable { mutableStateOf("0") }
    var offset by remember { mutableIntStateOf(0) }
    var response by remember { mutableStateOf<NetDiskResponse?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    LaunchedEffect(cid, offset, retry) {
        loading = true; error = null; response = null
        try { response = repository.fetchFiles(NetDiskQuery(cid = cid, limit = 100, offset = offset, foldersOnly = true)) }
        catch (e: Exception) { error = e.message ?: "目录读取失败" }
        finally { loading = false }
    }
    DriveDialog("选择目标文件夹", onDismiss, confirm = { TextButton(enabled = !loading && error == null && cid !in excluded && response?.path?.none { it.cid in excluded } != false, onClick = { onChoose(cid) }) { Text("选定此目录") } }) {
        Text(response?.path?.joinToString(" / ") { it.name }?.ifBlank { "根目录" } ?: "根目录")
        Row {
            TextButton(onClick = { cid = "0"; offset = 0 }) { Text("根目录") }
            TextButton(enabled = cid != "0", onClick = { cid = response?.path?.dropLast(1)?.lastOrNull()?.cid ?: "0"; offset = 0 }) { Text("上一级") }
        }
        if (loading) CircularProgressIndicator()
        error?.let { Text(it); TextButton(onClick = { retry++ }) { Text("重试") } }
        response?.files?.filter { it.isDirectory }?.forEach { folder -> TextButton(enabled = folder.id !in excluded, onClick = { cid = folder.id; offset = 0 }) { Text(folder.name) } }
        Row { TextButton(enabled = !loading && offset > 0, onClick = { offset = (offset - 100).coerceAtLeast(0) }) { Text("上一页") }; TextButton(enabled = !loading && offset + 100 < (response?.count ?: 0), onClick = { offset += 100 }) { Text("下一页") } }
    }
}

@Composable
private fun DriveTagDialog(files: List<NetDiskFile>, onDismiss: () -> Unit, onSubmit: (List<Pair<String, Map<String, String>>>) -> Unit) {
    val context = LocalContext.current
    var labels by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    var remove by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        try {
            val all = mutableListOf<Pair<String, String>>()
            var offset = 0
            do {
                val data = DriveOperations(context.applicationContext).read("labels", mapOf("offset" to offset.toString(), "limit" to "100")).getJSONObject("data")
                val rows = data.getJSONArray("list")
                repeat(rows.length()) { val row = rows.getJSONObject(it); all += row.getString("id") to row.optString("name") }
                offset += rows.length()
            } while (offset < data.optInt("total") && rows.length() > 0)
            labels = all
        } catch (e: Exception) { error = e.message } finally { loading = false }
    }
    DriveDialog("添加 / 移除标签", onDismiss, confirm = { TextButton(enabled = selected.isNotEmpty() && !loading && error == null, onClick = { onSubmit(files.map { it.id to mapOf("file_ids" to it.id, "file_label" to selected.joinToString(","), "action" to if (remove) "remove" else "add") }) }) { Text("确定") } }) {
        Row { Checkbox(checked = remove, onCheckedChange = { remove = it }); Text("移除标签（默认添加，保留其他标签）") }
        if (loading) CircularProgressIndicator()
        error?.let { Text(it) }
        if (!loading && labels.isEmpty() && error == null) Text("暂无标签，请先在更多 → 文件标签中新建")
        labels.forEach { (id, name) -> Row { Checkbox(checked = id in selected, onCheckedChange = { selected = if (id in selected) selected - id else selected + id }); Text(name) } }
    }
}
