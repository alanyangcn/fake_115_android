package com.zhumeng.fake115.update

import org.json.JSONObject

data class UpdateRelease(val tag: String, val code: Int, val notes: String, val url: String, val size: Long, val sha256: String) {
    companion object {
        fun versionCode(tag: String): Int? {
            val match = Regex("v(0|[1-9][0-9]*)\\.(0|[1-9][0-9]*)\\.(0|[1-9][0-9]*)").matchEntire(tag) ?: return null
            val parts = match.groupValues.drop(1).map { it.toLongOrNull() ?: return null }
            if (parts[0] > 2099 || parts[1] > 999 || parts[2] > 999) return null
            return (parts[0] * 1_000_000 + parts[1] * 1000 + parts[2]).takeIf { it in 1..2_100_000_000L }?.toInt()
        }
        fun parse(json: JSONObject, installedCode: Int, baseUrl: String): UpdateRelease? {
            val release = json.optJSONObject("release") ?: return null
            val tag = release.optString("tag")
            val code = versionCode(tag)?.takeIf { it > installedCode } ?: return null
            if (release.optInt("versionCode") != code) return null
            val path = release.optString("downloadPath")
            if (path != "/api/app-releases/$code/download") return null
            val digest = release.optString("sha256")
            if (!Regex("[a-fA-F0-9]{64}").matches(digest)) return null
            val size = release.optLong("size")
            if (size !in 1..33_554_432L) return null
            return UpdateRelease(tag, code, release.optString("notes").take(12000), baseUrl.trimEnd('/') + path, size, digest.lowercase())
        }
    }
}
