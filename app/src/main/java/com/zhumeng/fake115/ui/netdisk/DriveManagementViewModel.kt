package com.zhumeng.fake115.ui.netdisk

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.zhumeng.fake115.data.DriveOperations
import com.zhumeng.fake115.data.DrivePendingException
import com.zhumeng.fake115.data.NetDiskRepository
import com.zhumeng.fake115.data.model.NetDiskFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class DriveManagementState(
    val selectionMode: Boolean = false,
    val selected: Set<String> = emptySet(),
    val anchor: String? = null,
    val clipboard: List<NetDiskFile> = emptyList(),
    val cut: Boolean = false,
    val busy: Boolean = false,
    val progress: String = "",
    val result: String = "",
    val changeVersion: Int = 0,
    val panel: String? = null,
)

class DriveManagementViewModel(application: Application) : AndroidViewModel(application) {
    private val operations = DriveOperations(application)
    private val mutable = MutableStateFlow(DriveManagementState())
    val state = mutable.asStateFlow()
    private var runJob: Job? = null

    init {
        viewModelScope.launch {
            NetDiskRepository.deletedFileEvents.collect { deletedId ->
                pruneRemovedIds(setOf(deletedId))
            }
        }
    }

    fun reset() {
        runJob?.cancel()
        runJob = null
        mutable.value = DriveManagementState()
    }

    fun selectionMode() { if (!mutable.value.busy) mutable.update { it.copy(selectionMode = !it.selectionMode, selected = emptySet(), anchor = null) } }
    fun resetSelection() { mutable.update { it.copy(selected = emptySet(), anchor = null) } }
    fun reconcile(files: List<NetDiskFile>) {
        val visibleIds = files.map { f -> f.id }
        mutable.update {
            it.copy(
                selected = DriveSelection.reconcile(it.selected, visibleIds),
                anchor = DriveSelection.reconcileAnchor(it.anchor, visibleIds),
            )
        }
    }
    fun toggle(id: String) { if (!mutable.value.busy) mutable.update { it.copy(selected = if (id in it.selected) it.selected - id else it.selected + id, anchor = id) } }
    fun range(files: List<NetDiskFile>, id: String) { if (!mutable.value.busy) mutable.update { it.copy(selectionMode = true, selected = it.selected + DriveSelection.range(files.map { f -> f.id }, it.anchor, id), anchor = id) } }
    fun selectPage(files: List<NetDiskFile>) { if (!mutable.value.busy) mutable.update { it.copy(selectionMode = true, selected = files.map { f -> f.id }.toSet()) } }
    fun clipboard(files: List<NetDiskFile>, cut: Boolean) { if (files.isNotEmpty() && !mutable.value.busy) mutable.update { it.copy(clipboard = files.toList(), cut = cut, selected = emptySet(), anchor = null, result = "已${if (cut) "剪切" else "复制"} ${files.size} 项，进入目标目录后粘贴") } }
    fun clearResult() { mutable.update { it.copy(result = "") } }
    fun openPanel(panel: String?) { mutable.update { it.copy(panel = panel) } }

    private fun pruneRemovedIds(removedIds: Set<String>) {
        if (removedIds.isEmpty()) return
        mutable.update { state ->
            val nextClipboard = DriveSelection.pruneClipboard(state.clipboard, removedIds)
            state.copy(
                selected = state.selected - removedIds,
                anchor = state.anchor?.takeUnless { it in removedIds },
                clipboard = nextClipboard,
                cut = if (nextClipboard.isEmpty()) false else state.cut,
            )
        }
    }

    fun run(action: String, entries: List<Pair<String, Map<String, String>>>, fromClipboard: Boolean = false) {
        if (mutable.value.busy || entries.isEmpty()) return
        mutable.update { it.copy(busy = true, result = "", progress = "正在准备…") }
        runJob = viewModelScope.launch {
            val success = mutableSetOf<String>()
            val failures = mutableListOf<String>()
            val pending = mutableSetOf<String>()
            try {
                for ((index, entry) in entries.withIndex()) {
                    mutable.update { it.copy(progress = "正在处理 ${index + 1} / ${entries.size}") }
                    try {
                        operations.execute(action, entry.second)
                        success += entry.first
                    } catch (cancelled: CancellationException) { throw cancelled
                    } catch (unknown: DrivePendingException) {
                        pending += entry.first
                        failures += "${entry.first}：${unknown.message ?: "结果待确认"}"
                        if (index + 1 < entries.size) failures += "剩余 ${entries.size - index - 1} 项未执行"
                        break
                    } catch (error: Exception) { failures += "${entry.first}：${error.message ?: "操作失败"}" }
                }
                mutable.update { state ->
                    val nextClipboard = when {
                        fromClipboard && state.cut -> DriveSelection.pruneClipboard(state.clipboard, success + pending)
                        action == "delete" -> DriveSelection.pruneClipboard(state.clipboard, success)
                        else -> state.clipboard
                    }
                    state.copy(
                        selected = state.selected - success,
                        anchor = state.anchor?.takeUnless { it in success },
                        clipboard = nextClipboard,
                        cut = if (nextClipboard.isEmpty()) false else state.cut,
                        result = "成功 ${success.size} 项，待确认 ${pending.size} 项" + if (failures.isEmpty()) "" else "\n" + failures.joinToString("\n"),
                        changeVersion = state.changeVersion + 1,
                    )
                }
            } finally { mutable.update { it.copy(busy = false, progress = "") } }
        }
    }
}
