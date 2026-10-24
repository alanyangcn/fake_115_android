package com.zhumeng.fake115.data

import com.zhumeng.fake115.data.model.NetDiskFile
import java.net.URI
import java.net.URLDecoder

/** Pure boundary validation; only normalized, explicitly allowed form fields leave the device. */
object DriveContracts {
    fun id(value: String, root: Boolean = false): String {
        require(value.matches(Regex("[1-9][0-9]*")) || (root && value == "0")) { "文件 ID 无效" }
        return value
    }

    fun name(value: String): String {
        val result = value.trim()
        require(result.isNotEmpty() && result != "." && result != ".." && result.length <= 255 &&
            result.none { it == '/' || it == '\\' || it.code < 32 }) { "名称无效，最长 255 字符，不能包含路径或控制字符" }
        return result
    }

    fun renamePreview(files: List<NetDiskFile>, prefix: String, start: Int, keepExtension: Boolean): List<Pair<String, String>> {
        require(start >= 0 && start.toLong() + files.size <= Int.MAX_VALUE) { "起始序号无效" }
        val base = name(prefix)
        return files.mapIndexed { index, file ->
            val dot = file.name.lastIndexOf('.')
            val extension = if (keepExtension && !file.isDirectory && dot > 0) file.name.substring(dot) else ""
            id(file.id) to name("$base${start + index}$extension")
        }
    }

    fun assertTarget(source: String, target: String, ancestors: List<String>) {
        id(source); id(target, true)
        require(source != target && source !in ancestors) { "不能移动或复制到自身或子目录" }
    }

    fun validate(action: String, params: Map<String, String>): Map<String, String> {
        fun value(key: String) = requireNotNull(params[key]) { "缺少参数：$key" }
        fun allowed(vararg keys: String) { require(params.keys.all { it in keys }) { "操作包含不支持的参数" } }
        fun bit(key: String): String = value(key).also { require(it == "0" || it == "1") { "开关参数无效" } }
        fun labels(value: String) = value.split(',').also { require(it.size in 1..1150) }.map { id(it) }.distinct().joinToString(",")
        fun color(value: String) = value.also { require(it.isEmpty() || it.matches(Regex("#[0-9a-fA-F]{6}"))) { "标签颜色无效" } }
        return when (action) {
            "folders" -> { allowed("pid", "cname"); mapOf("pid" to id(value("pid"), true), "cname" to name(value("cname"))) }
            "rename" -> {
                require(params.size == 1) { "请逐项重命名" }
                val entry = params.entries.single()
                val match = Regex("files_new_name\\[([0-9]+)]").matchEntire(entry.key)
                require(match != null) { "重命名参数无效" }
                mapOf("files_new_name[${id(match.groupValues[1])}]" to name(entry.value))
            }
            "move", "copy" -> { allowed("fid[0]", "pid"); mapOf("fid[0]" to id(value("fid[0]")), "pid" to id(value("pid"), true)) }
            "delete" -> { allowed("fid[0]"); mapOf("fid[0]" to id(value("fid[0]"))) }
            "star", "top" -> { allowed("file_id", action); mapOf("file_id" to id(value("file_id")), action to bit(action)) }
            "note" -> {
                allowed("fid", "file_desc")
                val text = value("file_desc")
                require(text.length <= 10000) { "备注最多 10000 字符" }
                mapOf("fid" to id(value("fid")), "file_desc" to text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace(Regex("\\r?\\n"), "<br>"))
            }
            "tag" -> {
                allowed("file_ids", "file_label", "action")
                val mode = value("action")
                require(mode == "add" || mode == "remove") { "标签操作只能添加或移除" }
                mapOf("file_ids" to id(value("file_ids")), "file_label" to labels(value("file_label")), "action" to mode)
            }
            "labelCreate" -> {
                allowed("name[]")
                val parts = value("name[]").split('\u0007')
                require(parts.size <= 2) { "标签参数无效" }
                mapOf("name[]" to "${name(parts[0])}\u0007${color(parts.getOrElse(1) { "" })}")
            }
            "labelEdit" -> { allowed("id", "name", "color"); mapOf("id" to id(value("id")), "name" to name(value("name")), "color" to color(params["color"].orEmpty())) }
            "labelDelete" -> { allowed("id"); mapOf("id" to id(value("id"))) }
            "restore" -> { allowed("rid[0]"); mapOf("rid[0]" to id(value("rid[0]"))) }
            "clean" -> {
                allowed("rid[0]", "password", "confirmation")
                val confirmation = if (params.containsKey("rid[0]")) "永久删除" else "清空回收站"
                require(params["confirmation"] == confirmation) { "请输入“$confirmation”确认" }
                val password = params["password"].orEmpty()
                require(password.length <= 128) { "安全密码无效" }
                buildMap { params["rid[0]"]?.let { put("rid[0]", id(it)) }; put("password", password) }
            }
            "offlineDelete" -> {
                allowed("hash[0]")
                val hash = value("hash[0]")
                require(hash.matches(Regex("[a-fA-F0-9]{40}"))) { "任务标识无效" }
                mapOf("hash[0]" to hash)
            }
            "offlineAdd" -> {
                allowed("url", "wp_path_id")
                val url = value("url").trim()
                require(url.length <= 8192 && validOfflineUrl(url)) { "请输入有效的 HTTP、HTTPS、magnet 或 ed2k 文件链接" }
                mapOf("url" to url, "wp_path_id" to id(value("wp_path_id"), true), "savepath" to "")
            }
            else -> throw IllegalArgumentException("不支持的网盘操作")
        }
    }

    private fun validOfflineUrl(value: String): Boolean = runCatching {
        if (value.startsWith("ed2k:", true)) return@runCatching value.matches(Regex("ed2k://\\|file\\|[^|]+\\|[0-9]+\\|[a-f0-9]{32}\\|/?", RegexOption.IGNORE_CASE))
        val uri = URI(value)
        when (uri.scheme?.lowercase()) {
            "http", "https" -> !uri.host.isNullOrEmpty() && uri.rawUserInfo == null
            "magnet" -> {
                val query = value.substringAfter('?', "")
                val xt = query.split('&').firstOrNull { it.substringBefore('=') == "xt" }?.substringAfter('=', "").orEmpty()
                URLDecoder.decode(xt, "UTF-8").matches(Regex("urn:btih:([a-f0-9]{40}|[a-z2-7]{32})", RegexOption.IGNORE_CASE))
            }
            else -> false
        }
    }.getOrDefault(false)
}
