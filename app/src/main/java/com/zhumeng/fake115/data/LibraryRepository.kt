package com.zhumeng.fake115.data

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.core.net.toUri
import com.zhumeng.fake115.BuildConfig
import com.zhumeng.fake115.data.model.GenreOption
import com.zhumeng.fake115.data.model.LibraryMovie
import com.zhumeng.fake115.data.model.LibraryQuery
import com.zhumeng.fake115.data.model.LibraryResponse
import com.zhumeng.fake115.data.model.VideoDetail
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

private fun JSONObject.optCleanString(key: String): String {
    if (isNull(key)) return ""
    return optString(key).takeUnless { it == "null" }.orEmpty()
}

internal fun parseLibraryVideos(rows: JSONArray?): List<LibraryMovie> {
    if (rows == null) return emptyList()

    return buildList {
        for (index in 0 until rows.length()) {
            val row = rows.optJSONObject(index) ?: continue
            val id = row.optInt("id")
            if (id <= 0) continue
            add(
                LibraryMovie(
                    id = id,
                    fid = row.optCleanString("fid"),
                    pc = row.optCleanString("pc"),
                    fanhao = row.optCleanString("fanhao"),
                    name = row.optCleanString("name"),
                    cover = row.optCleanString("cover").takeIf { it.isNotBlank() },
                    actressIds = row.optCleanString("actressIds").takeIf { it.isNotBlank() },
                    isFavorite = row.optInt("isFavorite"),
                    favoriteAt = row.optLong("favoriteAt").takeIf { it > 0L },
                )
            )
        }
    }
}

internal fun parseLibraryGenres(rows: JSONArray?): List<GenreOption> {
    if (rows == null) return emptyList()

    return buildList {
        for (index in 0 until rows.length()) {
            val row = rows.optJSONObject(index) ?: continue
            val id = row.optInt("id")
            val name = row.optCleanString("name").trim()
            if (id <= 0 || name.isBlank()) continue
            add(
                GenreOption(
                    id = id,
                    name = name,
                    videoCount = row.optInt("videoCount", 0).coerceAtLeast(0),
                )
            )
        }
    }
}

internal fun parseLibraryVideoDetail(json: JSONObject): VideoDetail {
    return VideoDetail(
        id = json.optInt("id"),
        fid = json.optCleanString("fid"),
        fileName = json.optCleanString("fileName"),
        pc = json.optCleanString("pc"),
        fanhao = json.optCleanString("fanhao"),
        name = json.optCleanString("name"),
        size = json.optLong("size").coerceAtLeast(0L),
        uploadDate = json.optLong("uploadDate").coerceAtLeast(0L),
        releaseDate = json.optCleanString("releaseDate").takeIf { it.isNotBlank() },
        duration = json.optInt("duration").coerceAtLeast(0),
        cover = json.optCleanString("cover").takeIf { it.isNotBlank() },
        isFavorite = json.optInt("isFavorite"),
        favoriteAt = json.optLong("favoriteAt").takeIf { it > 0L },
        createdAt = json.optLong("createdAt").coerceAtLeast(0L),
        studio = json.optCleanString("studio").takeIf { it.isNotBlank() },
        publisher = json.optCleanString("publisher").takeIf { it.isNotBlank() },
        series = json.optCleanString("series").takeIf { it.isNotBlank() },
        genres = parseLibraryStringList(json.optJSONArray("genres")),
        actresses = parseLibraryStringList(json.optJSONArray("actresses")),
    )
}

internal fun parsePlayableM3u8Url(playlistBody: String): String {
    return playlistBody.lineSequence()
        .map { it.trim() }
        .firstOrNull { it.isNotBlank() && !it.startsWith("#") && it.startsWith("http") }
        ?: throw IllegalStateException("未获取到可用的播放地址，请重试。")
}

private fun parseLibraryStringList(rows: JSONArray?): List<String> {
    if (rows == null) return emptyList()
    return buildList {
        for (index in 0 until rows.length()) {
            rows.optString(index)
                .takeIf { it.isNotBlank() && it != "null" }
                ?.let(::add)
        }
    }
}

data class FavoriteMovieEvent(
    val movieId: Int,
    val favorite: Boolean,
)

class LibraryRepository(
    private val context: Context,
    private val overrideBaseUrl: String? = null,
) {
    private fun currentBaseUrl(): String = overrideBaseUrl ?: AppSettings.getApiBaseUrl(context)

    fun build115RequestHeaders(): Map<String, String> {
        val cookie = CookieStore.getCookie(context)
        return buildMap {
            put("accept", "*/*")
            put("accept-language", "zh-CN,zh;q=0.9")
            put("user-agent", ApiConfig.USER_AGENT_115)
            if (cookie.isNotBlank()) {
                put("cookie", cookie)
            }
        }
    }

    suspend fun fetchLibrary(query: LibraryQuery): LibraryResponse = withContext(Dispatchers.IO) {
        val uri = buildUri("${currentBaseUrl()}/api/videos/library", query.toMap())
        val json = requestJson(uri)

        LibraryResponse(
            videos = parseLibraryVideos(json.optJSONArray("videos")),
            total = json.optInt("total").coerceAtLeast(0),
            page = json.optInt("page", query.page).coerceAtLeast(1),
            limit = json.optInt("limit", query.limit).coerceAtLeast(1),
        )
    }

    suspend fun fetchGenres(): List<GenreOption> = withContext(Dispatchers.IO) {
        val uri = buildUri("${currentBaseUrl()}/api/genres", emptyMap())
        val json = requestJson(uri)
        parseLibraryGenres(json.optJSONArray("genres"))
    }

    suspend fun fetchVideoDetail(videoId: Int): VideoDetail = withContext(Dispatchers.IO) {
        val uri = buildUri("${currentBaseUrl()}/api/videos/$videoId", emptyMap())
        parseLibraryVideoDetail(requestJson(uri))
    }

    suspend fun updateFavorite(movieId: Int, favorite: Boolean): Boolean = withContext(Dispatchers.IO) {
        val uri = buildUri("${currentBaseUrl()}/api/videos/$movieId/favorite", emptyMap())
        val json = requestJson(
            uri = uri,
            method = "POST",
            body = JSONObject().put("favorite", favorite).toString(),
        )
        val updated = json.optBoolean("favorite", favorite)
        favoriteMovieEventsInternal.tryEmit(FavoriteMovieEvent(movieId = movieId, favorite = updated))
        updated
    }

    suspend fun deleteMovie(movieId: Int): String = withContext(Dispatchers.IO) {
        val uri = buildUri("${currentBaseUrl()}/api/videos/$movieId", emptyMap())
        val json = requestJson(
            uri = uri,
            method = "DELETE",
        )
        deletedMovieEventsInternal.tryEmit(movieId)
        json.optCleanString("message").ifBlank { "删除成功" }
    }

    fun buildProxyUrl(pc: String): String {
        return buildUri("${currentBaseUrl()}/api/proxy/v", mapOf("pc" to pc)).toString()
    }

    suspend fun resolve115PlayableUrl(pc: String): String = withContext(Dispatchers.IO) {
        val cookie = CookieStore.requireCookie(context)
        val playlistUrl = "https://115.com/api/video/m3u8/${Uri.encode(pc)}.m3u8"
        val requestBuilder = Request.Builder()
            .url(playlistUrl)
            .get()
        buildMap {
            putAll(build115RequestHeaders())
            put("cookie", cookie)
        }.forEach { (key, value) ->
            requestBuilder.header(key, value)
        }

        if (BuildConfig.DEBUG) {
            Log.d(TAG, "Request: GET $playlistUrl")
        }

        try {
            HttpClients.shared.awaitResponse(
                request = requestBuilder.build(),
                retryIdempotentGet = true,
            ).use { response ->
                val code = response.code
                val body = response.body.readBoundedUtf8(HttpClients.MAX_API_RESPONSE_BYTES)
                if (BuildConfig.DEBUG) {
                    // 不输出 m3u8 签名播放地址明文。
                    Log.d(TAG, "Response[$code]: <m3u8 redacted, length=${body.length}>")
                }

                if (code !in 200..299) {
                    throw IllegalStateException("获取播放列表失败（HTTP $code），请重试。")
                }

                parsePlayableM3u8Url(body)
            }
        } catch (error: IOException) {
            throw IOException(formatSiteNetworkError(error), error)
        }
    }

    private fun buildUri(base: String, params: Map<String, String>): Uri {
        val builder = base.toUri().buildUpon()
        params.forEach { (key, value) -> builder.appendQueryParameter(key, value) }
        return builder.build()
    }

    private suspend fun requestJson(
        uri: Uri,
        method: String = "GET",
        body: String? = null,
    ): JSONObject = SiteApi.requestJson(context, uri.toString(), method, body)

    companion object {
        private const val TAG = "LibraryRepository"
        private val deletedMovieEventsInternal = MutableSharedFlow<Int>(extraBufferCapacity = 8)
        private val favoriteMovieEventsInternal = MutableSharedFlow<FavoriteMovieEvent>(extraBufferCapacity = 16)

        val deletedMovieEvents: SharedFlow<Int> = deletedMovieEventsInternal.asSharedFlow()
        val favoriteMovieEvents: SharedFlow<FavoriteMovieEvent> = favoriteMovieEventsInternal.asSharedFlow()
    }
}
