package com.zhumeng.fake115.data

import android.content.Context
import com.zhumeng.fake115.data.model.NetDiskFile
import com.zhumeng.fake115.data.model.NetDiskDetailPathNode
import com.zhumeng.fake115.data.model.NetDiskFileDetail
import com.zhumeng.fake115.data.model.NetDiskFileLabel
import com.zhumeng.fake115.data.model.NetDiskPathNode
import com.zhumeng.fake115.data.model.NetDiskQuery
import com.zhumeng.fake115.data.model.NetDiskResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

private const val DEFAULT_FOLDER_NAME = "目录"

class NetDiskRepository(
    private val context: Context,
    private val baseUrl: String = "https://webapi.115.com/files",
) {
    private val operations = DriveOperations(context)

    init { require(baseUrl == "https://webapi.115.com/files") { "网盘仅允许固定 115 接口" } }

    suspend fun fetchFiles(query: NetDiskQuery): NetDiskResponse = withContext(Dispatchers.IO) {
        val json = operations.request(if (query.search.isNotBlank() || query.label.isNotEmpty()) "search" else "files", query.toMap())

        check(json.optJSONArray("data") != null) { "115 文件列表格式异常" }

        NetDiskResponse(
            files = parseFiles(json.optJSONArray("data")),
            count = json.optInt("count"),
            offset = json.optInt("offset", query.offset),
            limit = json.optInt("limit", query.limit),
            cid = json.opt("cid")?.toString().orEmpty(),
            path = parsePath(json.optJSONArray("path")),
        )
    }

    suspend fun fetchFileDetail(
        id: String,
        isDirectory: Boolean,
    ): NetDiskFileDetail = withContext(Dispatchers.IO) {
        val json = operations.request("details", mapOf("cid" to DriveContracts.id(id)))

        parseFileDetail(json, id, isDirectory)
    }

    suspend fun updateStar(
        fileId: String,
        star: Boolean,
    ): Boolean = withContext(Dispatchers.IO) {
        operations.execute("star", mapOf("file_id" to fileId, "star" to if (star) "1" else "0"))

        starredFileEventsInternal.tryEmit(StarredFileEvent(fileId = fileId, isStarred = star))
        star
    }

    suspend fun deleteFile(fileId: String): String {
        operations.execute("delete", mapOf("fid[0]" to fileId))
        return "删除成功"
    }

    suspend fun moveFile(fileId: String, targetCid: String): String {
        operations.execute("move", mapOf("fid[0]" to fileId, "pid" to targetCid))
        return "移动成功"
    }

    private fun parseFiles(rows: JSONArray?): List<NetDiskFile> {
        if (rows == null) return emptyList()

        return buildList {
            for (index in 0 until rows.length()) {
                val row = rows.optJSONObject(index) ?: continue
                val isDirectory = row.optMeaningfulString("fid") == null || row.optString("fid") == "0"
                val itemId = if (isDirectory) {
                    row.opt("cid")?.toString().orEmpty()
                } else {
                    row.opt("fid")?.toString().orEmpty()
                }
                val parentId = if (isDirectory) {
                    row.opt("pid")?.toString().orEmpty()
                } else {
                    row.opt("cid")?.toString().orEmpty()
                }
                val suffix = row.optMeaningfulString("ico") ?: row.optMeaningfulString("class")
                val updateTime = row.optEpoch("te") ?: row.optEpoch("t")
                val uploadTime = row.optEpoch("tp") ?: row.optEpoch("tu")

                add(
                    NetDiskFile(
                        id = DriveContracts.id(itemId),
                        parentId = parentId,
                        isDirectory = isDirectory,
                        n = row.optMeaningfulString("n") ?: DEFAULT_FOLDER_NAME,
                        ns = row.optMeaningfulString("ns"),
                        remark = row.optMeaningfulString("fdesc"),
                        size = row.optLong("s"),
                        updateTime = updateTime,
                        uploadTime = uploadTime,
                        durationSeconds = row.optLong("play_long").takeIf { it > 0L },
                        fileType = row.optMeaningfulString("class") ?: suffix,
                        suffix = suffix,
                        isStarred = row.optLong("star_time") > 0L || row.optInt("m") == 1,
                        isEncrypted = row.optInt("p") == 1,
                        isVideo = row.optInt("iv") == 1 || row.optLong("play_long") > 0L,
                        thumbnail = row.optMeaningfulString("u"),
                        pc = row.optMeaningfulString("pc"),
                        isPinned = row.optString("is_top") in setOf("1", "true"),
                    )
                )
            }
        }
    }

    private fun parsePath(rows: JSONArray?): List<NetDiskPathNode> {
        if (rows == null) return emptyList()

        return buildList {
            for (index in 0 until rows.length()) {
                val row = rows.optJSONObject(index) ?: continue
                add(
                    NetDiskPathNode(
                        cid = row.opt("cid")?.toString().orEmpty(),
                        pid = row.opt("pid")?.toString(),
                        name = row.optString("name").ifBlank { DEFAULT_FOLDER_NAME },
                    )
                )
            }
        }
    }

    private fun parseFileDetail(
        json: JSONObject,
        id: String,
        isDirectory: Boolean,
    ): NetDiskFileDetail {
        return NetDiskFileDetail(
            id = id,
            isDirectory = isDirectory,
            fileName = json.optMeaningfulString("file_name") ?: DEFAULT_FOLDER_NAME,
            pickCode = json.optMeaningfulString("pick_code").orEmpty(),
            sha1 = json.optMeaningfulString("sha1").orEmpty(),
            size = json.opt("size")?.toString().orEmpty(),
            count = json.opt("count")?.toString().orEmpty(),
            folderCount = json.opt("folder_count")?.toString().orEmpty(),
            playLongSeconds = json.optLong("play_long"),
            showPlayLongSeconds = json.optLong("show_play_long"),
            createTime = json.optEpoch("ctime"),
            updateTime = json.optEpoch("utime"),
            uploadTime = json.optEpoch("ptime"),
            openTime = json.optEpoch("open_time"),
            isShare = json.opt("is_share")?.toString() == "1",
            isPrivate = json.optInt("is_private") == 1,
            isMarked = json.opt("is_mark")?.toString() == "1",
            score = json.opt("score")?.toString().orEmpty(),
            desc = json.optMeaningfulString("desc").orEmpty(),
            fileCategory = json.opt("file_category")?.toString().orEmpty(),
            labels = parseFileLabels(json.optJSONArray("fl")),
            paths = parseDetailPath(json.optJSONArray("paths")),
        )
    }

    private fun parseFileLabels(rows: JSONArray?): List<NetDiskFileLabel> {
        if (rows == null) return emptyList()

        return buildList {
            for (index in 0 until rows.length()) {
                val row = rows.optJSONObject(index) ?: continue
                val name = row.optMeaningfulString("name") ?: continue
                add(
                    NetDiskFileLabel(
                        id = row.opt("id")?.toString().orEmpty(),
                        name = name,
                        sort = row.opt("sort")?.toString().orEmpty(),
                        color = row.optMeaningfulString("color").orEmpty(),
                        updateTime = row.optEpoch("update_time"),
                        createTime = row.optEpoch("create_time"),
                    )
                )
            }
        }
    }

    private fun parseDetailPath(rows: JSONArray?): List<NetDiskDetailPathNode> {
        if (rows == null) return emptyList()

        return buildList {
            for (index in 0 until rows.length()) {
                val row = rows.optJSONObject(index) ?: continue
                add(
                    NetDiskDetailPathNode(
                        fileId = row.opt("file_id")?.toString().orEmpty(),
                        fileName = row.optString("file_name").ifBlank { DEFAULT_FOLDER_NAME },
                    )
                )
            }
        }
    }

    companion object {
        const val CLASSIFIED_TARGET_CID = "3453630900415081379"

        private val starredFileEventsInternal = MutableSharedFlow<StarredFileEvent>(extraBufferCapacity = 16)
        private val deletedFileEventsInternal = MutableSharedFlow<String>(extraBufferCapacity = 16)

        val starredFileEvents: SharedFlow<StarredFileEvent> = starredFileEventsInternal.asSharedFlow()
        val deletedFileEvents: SharedFlow<String> = deletedFileEventsInternal.asSharedFlow()

        fun notifyFileDeleted(fileId: String) {
            deletedFileEventsInternal.tryEmit(fileId)
        }
    }
}

data class StarredFileEvent(
    val fileId: String,
    val isStarred: Boolean,
)

private fun JSONObject.optMeaningfulString(key: String): String? {
    val value = opt(key)?.toString()?.trim().orEmpty()
    return value.takeIf { it.isNotEmpty() && it != "null" }
}

private fun JSONObject.optEpoch(key: String): Long? {
    val raw = opt(key)?.toString()?.trim().orEmpty()
    if (raw.isEmpty() || raw == "null" || raw == "0") return null
    return raw.toLongOrNull()
}
