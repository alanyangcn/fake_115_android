package com.zhumeng.fake115.ui.netdisk

import com.zhumeng.fake115.data.model.NetDiskFile

object DriveSelection {
    fun range(visible: List<String>, anchor: String?, target: String): Set<String> {
        val end = visible.indexOf(target)
        if (end < 0) return emptySet()
        val start = visible.indexOf(anchor).takeIf { it >= 0 } ?: end
        return visible.subList(minOf(start, end), maxOf(start, end) + 1).toSet()
    }
    fun reconcile(selected: Set<String>, visible: List<String>): Set<String> = selected.intersect(visible.toSet())
    fun reconcileAnchor(anchor: String?, visible: List<String>): String? = anchor?.takeIf { it in visible }
    fun pruneClipboard(clipboard: List<NetDiskFile>, removedIds: Set<String>): List<NetDiskFile> =
        if (removedIds.isEmpty()) clipboard else clipboard.filterNot { it.id in removedIds }
}
