package com.zhumeng.fake115.ui.netdisk

object DriveSelection {
    fun range(visible: List<String>, anchor: String?, target: String): Set<String> {
        val end = visible.indexOf(target)
        if (end < 0) return emptySet()
        val start = visible.indexOf(anchor).takeIf { it >= 0 } ?: end
        return visible.subList(minOf(start, end), maxOf(start, end) + 1).toSet()
    }
    fun reconcile(selected: Set<String>, visible: List<String>): Set<String> = selected.intersect(visible.toSet())
}
