package com.zhumeng.fake115.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

class DrivePendingException(message: String = "请求结果未确认，请刷新列表核对后再操作") : IOException(message)

/** Fixed-host transport and serial, single-item writes shared by legacy and management screens. */
class DriveOperations(private val context: Context) {
    suspend fun execute(action: String, params: Map<String, String>): Unit = withContext(Dispatchers.IO) {
        val outbound = DriveContracts.validate(action, params).toMutableMap()
        writes.withLock {
            if (action == "move" || action == "copy") {
                val target = outbound.getValue("pid")
                val ancestors = if (target == "0") emptyList() else {
                    val detail = request("details", mapOf("cid" to target))
                    require(detail.optString("file_category") == "0") { "目标必须是文件夹" }
                    val paths = detail.optJSONArray("paths") ?: error("无法验证目标目录，请刷新后重试")
                    (0 until paths.length()).map { i ->
                        val node = paths.getJSONObject(i)
                        DriveContracts.id(node.optString("file_id", node.optString("cid")), true)
                    }
                }
                DriveContracts.assertTarget(outbound.getValue("fid[0]"), target, ancestors)
            }
            if (action == "delete") {
                outbound["pid"] = parent(request("details", mapOf("cid" to outbound.getValue("fid[0]"))))
                outbound["ignore_warn"] = "1"
            }
            val result = request(action, outbound)
            if (action == "move") {
                var confirmed = false
                repeat(6) { attempt ->
                    if (!confirmed) {
                        confirmed = runCatching {
                            parent(request("details", mapOf("cid" to outbound.getValue("fid[0]")))) == outbound.getValue("pid")
                        }.getOrDefault(false)
                        if (!confirmed && attempt < 5) delay(500)
                    }
                }
                if (!confirmed) throw DrivePendingException("移动已受理，尚未确认完成，请刷新核对")
            } else if (result.has("move_proid") || result.has("task_id")) {
                throw DrivePendingException("操作已受理，尚未确认完成，请刷新核对")
            }
        }
    }

    suspend fun read(resource: String, params: Map<String, String> = emptyMap()): JSONObject = withContext(Dispatchers.IO) {
        fun number(key: String, fallback: Int, min: Int, max: Int) =
            (params[key]?.toIntOrNull()?.takeIf { it >= min } ?: fallback).coerceAtMost(max).toString()
        val outbound = when (resource) {
            "labels", "recycle" -> {
                require(params.keys.all { it in setOf("offset", "limit") }) { "列表参数无效" }
                mapOf("offset" to number("offset", 0, 0, 10_000_000), "limit" to number("limit", 100, 1, 1150)) +
                    if (resource == "recycle") mapOf("format" to "json") else emptyMap()
            }
            "offline" -> { require(params.keys.all { it == "page" }); mapOf("page" to number("page", 1, 1, Int.MAX_VALUE)) }
            "storage" -> { require(params.isEmpty()); emptyMap() }
            else -> throw IllegalArgumentException("不支持的网盘列表")
        }
        request(if (resource == "offline") "offlineList" else resource, outbound)
    }

    internal fun request(operation: String, params: Map<String, String>): JSONObject {
        val endpoint = endpoints[operation] ?: throw IllegalArgumentException("不支持的网盘接口")
        val form = params.toMutableMap()
        val cookie = CookieStore.requireCookie(context)
        if (operation == "storage") { form["ct"] = "ajax"; form["ac"] = "get_storage_info" }
        if (operation in setOf("offlineList", "offlineAdd", "offlineDelete")) {
            val signed = request("offlineSign", emptyMap())
            val uid = Regex("(?:^|;\\s*)UID=([0-9]+)").find(cookie)?.groupValues?.get(1)
            val sign = signed.optString("sign")
            val time = signed.optString("time")
            check(!uid.isNullOrEmpty() && sign.isNotEmpty() && time.isNotEmpty()) { "无法获取云下载签名，请重新登录 115" }
            form["uid"] = uid; form["sign"] = sign; form["time"] = time
        }
        val host = if (operation == "storage" || operation.startsWith("offline")) "https://115.com" else "https://webapi.115.com"
        val encoded = form.entries.joinToString("&") { (k, v) -> "${URLEncoder.encode(k, "UTF-8")}=${URLEncoder.encode(v, "UTF-8")}" }
        val isPost = endpoint.first == "POST"
        val write = isPost && operation != "offlineList"
        val address = host + endpoint.second + if (!isPost && encoded.isNotEmpty()) (if ('?' in endpoint.second) "&" else "?") + encoded else ""
        val connection = (URL(address).openConnection() as HttpURLConnection).apply {
            requestMethod = endpoint.first
            instanceFollowRedirects = false
            connectTimeout = 30_000; readTimeout = 30_000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", ApiConfig.USER_AGENT_115)
            setRequestProperty("Cookie", cookie)
            setRequestProperty("Referer", "https://115.com/")
            if (isPost) {
                doOutput = true
                setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=utf-8")
                // Streaming prevents HttpURLConnection from silently replaying a buffered POST.
                setFixedLengthStreamingMode(encoded.toByteArray(Charsets.UTF_8).size)
            }
        }
        try {
            if (isPost) connection.outputStream.use { it.write(encoded.toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            if (status !in 200..299) {
                if (write) throw DrivePendingException()
                error("115 请求失败（HTTP $status）")
            }
            val body = connection.inputStream.bufferedReader().use { reader ->
                val result = StringBuilder()
                val buffer = CharArray(8192)
                while (true) {
                    val n = reader.read(buffer)
                    if (n < 0) break
                    result.append(buffer, 0, n)
                    if (result.length > 20_000_000) throw IOException("响应过大")
                }
                result.toString()
            }
            val json = try { JSONObject(body) } catch (_: Exception) {
                if (write) throw DrivePendingException()
                error("115 响应格式异常")
            }
            if (operation == "storage") {
                val stats = json.optJSONObject("1") ?: error("无法读取容量信息")
                val total = stats.optString("total").toDoubleOrNull()
                val used = stats.optString("used").toDoubleOrNull()
                check(total != null && used != null && total.isFinite() && used.isFinite() && total >= 0 && used >= 0) { "无法读取容量信息" }
                return json
            }
            ensureSuccess(json)
            return json
        } catch (e: DrivePendingException) {
            throw e
        } catch (_: IOException) {
            if (write) throw DrivePendingException()
            throw IOException("无法连接 115，请稍后重试")
        } finally {
            connection.disconnect()
        }
    }

    private fun parent(detail: JSONObject): String {
        val paths = detail.optJSONArray("paths") ?: error("无法确认文件所在目录")
        check(paths.length() > 0) { "无法确认文件所在目录" }
        return DriveContracts.id(paths.getJSONObject(paths.length() - 1).optString("file_id"), true)
    }

    companion object {
        private val writes = Mutex()
        private val endpoints = mapOf(
            "files" to ("GET" to "/files"), "search" to ("GET" to "/files/search"), "details" to ("GET" to "/category/get"),
            "folders" to ("POST" to "/files/add"), "rename" to ("POST" to "/files/batch_rename"),
            "move" to ("POST" to "/files/move"), "copy" to ("POST" to "/files/copy"), "delete" to ("POST" to "/rb/delete"),
            "star" to ("POST" to "/files/star"), "top" to ("POST" to "/files/top"), "note" to ("POST" to "/files/edit"), "tag" to ("POST" to "/files/batch_label"),
            "labels" to ("GET" to "/label/list"), "labelCreate" to ("POST" to "/label/add_multi"), "labelEdit" to ("POST" to "/label/edit"), "labelDelete" to ("POST" to "/label/delete"),
            "recycle" to ("GET" to "/rb"), "restore" to ("POST" to "/rb/revert"), "clean" to ("POST" to "/rb/clean"),
            "storage" to ("GET" to "/index.php"), "offlineSign" to ("GET" to "/?ct=offline&ac=space"),
            "offlineList" to ("POST" to "/web/lixian/?ct=lixian&ac=task_lists"), "offlineAdd" to ("POST" to "/web/lixian/?ct=lixian&ac=add_task_url"), "offlineDelete" to ("POST" to "/web/lixian/?ct=lixian&ac=task_del"),
        )
        private fun ensureSuccess(json: JSONObject) {
            if (json.optString("state") in setOf("true", "1")) return
            val code = listOf("errno", "errNo", "errcode", "errCode", "msg_code", "code").firstNotNullOfOrNull { key -> json.opt(key)?.toString() }
            val message = listOf("error", "message", "msg").joinToString(" ") { json.optString(it) }
            if (code == "99" || Regex("登录|login|cookie", RegexOption.IGNORE_CASE).containsMatchIn(message)) error("115 登录已失效，请重新登录")
            if (code == "911") error("115 要求安全验证，请在官方网页完成后重试")
            val safeCode = code.orEmpty().replace(Regex("[^a-zA-Z0-9_-]"), "").take(30)
            error("115 操作失败" + if (safeCode.isEmpty()) "" else "（错误码 $safeCode）")
        }
    }
}
