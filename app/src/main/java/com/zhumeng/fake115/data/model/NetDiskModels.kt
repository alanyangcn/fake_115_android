package com.zhumeng.fake115.data.model

data class NetDiskFile(
    val id: String,
    val parentId: String,
    val isDirectory: Boolean,
    val n: String,
    val ns: String?,
    val remark: String?,
    val size: Long,
    val updateTime: Long?,
    val uploadTime: Long?,
    val durationSeconds: Long?,
    val fileType: String?,
    val suffix: String?,
    val isStarred: Boolean,
    val isEncrypted: Boolean,
    val isVideo: Boolean,
    val thumbnail: String?,
    val pc: String?,
    val isPinned: Boolean = false,
) {
    val name: String
        get() = n
}

data class NetDiskPathNode(
    val cid: String,
    val pid: String?,
    val name: String,
)

data class NetDiskFileDetail(
    val id: String,
    val isDirectory: Boolean,
    val fileName: String,
    val pickCode: String,
    val sha1: String,
    val size: String,
    val count: String,
    val folderCount: String,
    val playLongSeconds: Long,
    val showPlayLongSeconds: Long,
    val createTime: Long?,
    val updateTime: Long?,
    val uploadTime: Long?,
    val openTime: Long?,
    val isShare: Boolean,
    val isPrivate: Boolean,
    val isMarked: Boolean,
    val score: String,
    val desc: String,
    val fileCategory: String,
    val labels: List<NetDiskFileLabel>,
    val paths: List<NetDiskDetailPathNode>,
)

data class NetDiskFileLabel(
    val id: String,
    val name: String,
    val sort: String,
    val color: String,
    val updateTime: Long?,
    val createTime: Long?,
)

data class NetDiskDetailPathNode(
    val fileId: String,
    val fileName: String,
)

data class NetDiskResponse(
    val files: List<NetDiskFile>,
    val count: Int,
    val offset: Int,
    val limit: Int,
    val cid: String,
    val path: List<NetDiskPathNode>,
)

data class NetDiskQuery(
    val aid: String = "1",
    val cid: String? = null,
    val type: String? = null,
    val limit: Int = 50,
    val offset: Int = 0,
    val suffix: String? = null,
    val asc: Int = 0,
    val orderBy: String = "file_size",
    val customOrder: String = "1",
    val star: String = "",
    val showDir: Int = 1,
    val code: String = "",
    val scid: String = "",
    val snap: Int = 0,
    val natsort: Int = 1,
    val recordOpenTime: Int = 1,
    val countFolders: Int = 1,
    val source: String = "",
    val format: String = "json",
    val isShare: String = "",
    val fcMix: String = "",
    val isQ: Int = 0,
    val search: String = "",
    val searchAll: Boolean = false,
    val label: String = "",
    val foldersOnly: Boolean = false,
) {
    fun toMap(): Map<String, String> {
        val term = search.trim().take(255)
        return buildMap {
            put("aid", "1")
            put("cid", com.zhumeng.fake115.data.DriveContracts.id(if (term.isNotEmpty() && searchAll) "0" else cid ?: "0", true))
            put("o", if (orderBy == "duration") "user_utime" else orderBy)
            put("asc", if (asc == 0) "0" else "1")
            // 不带 custom_order 时 115 会沿用文件夹自己记住的排序，忽略 o / asc。
            put("custom_order", customOrder)
            put("limit", limit.coerceIn(1, 1150).toString())
            put("offset", offset.coerceIn(0, 10_000_000).toString())
            put("type", type ?: "0")
            put("show_dir", "1")
            put("count_folders", "1")
            put("format", "json")
            put("fc_mix", "0")
            put("natsort", "1")
            if (term.isNotEmpty()) put("search_value", term)
            if (label.isNotEmpty()) put("file_label", com.zhumeng.fake115.data.DriveContracts.id(label))
            if (star == "1") put("star", "1")
            if (foldersOnly) put("nf", "1")
        }
    }
}
