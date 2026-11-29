package com.zhumeng.fake115.data

import android.content.Context
import android.net.Uri
import androidx.core.net.toUri
import com.zhumeng.fake115.data.model.Actress
import com.zhumeng.fake115.data.model.ActressQuery
import com.zhumeng.fake115.data.model.ActressResponse
import com.zhumeng.fake115.data.model.ActressVideosFavoriteResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class ActressVideosFavoriteEvent(
    val actressId: Int,
    val favorite: Boolean,
)

internal fun parseActresses(rows: JSONArray?): List<Actress> {
    if (rows == null) return emptyList()

    return buildList {
        for (index in 0 until rows.length()) {
            val row = rows.optJSONObject(index) ?: continue
            val id = row.optInt("id")
            val name = row.optString("name").trim()
            if (id <= 0 || name.isBlank() || name == "null") continue
            add(
                Actress(
                    id = id,
                    name = name,
                    avatar = row.optString("avatar").trim().takeIf { it.isNotBlank() && it != "null" },
                    videoCount = row.optInt("videoCount").coerceAtLeast(0),
                    isFavorite = row.optInt("isFavorite"),
                    favoriteAt = row.optLong("favoriteAt").takeIf { it > 0L },
                    isFavoriteAllVideos = row.optInt("isFavoriteAllVideos"),
                )
            )
        }
    }
}

class ActressRepository(
    private val context: Context,
    private val overrideBaseUrl: String? = null,
) {
    private fun currentBaseUrl(): String = overrideBaseUrl ?: AppSettings.getApiBaseUrl(context)

    suspend fun fetchActresses(query: ActressQuery): ActressResponse = withContext(Dispatchers.IO) {
        val uri = buildUri("${currentBaseUrl()}/api/actresses", query.toMap())
        val json = requestJson(uri)

        ActressResponse(
            actresses = parseActresses(json.optJSONArray("actresses")),
            total = json.optInt("total").coerceAtLeast(0),
            page = json.optInt("page", query.page).coerceAtLeast(1),
            limit = json.optInt("limit", query.limit).coerceAtLeast(1),
        )
    }

    suspend fun updateFavorite(actressId: Int, favorite: Boolean): Boolean = withContext(Dispatchers.IO) {
        val uri = buildUri("${currentBaseUrl()}/api/actresses/$actressId/favorite", emptyMap())
        val json = requestJson(
            uri = uri,
            method = "POST",
            body = JSONObject().put("favorite", favorite).toString(),
        )
        json.optBoolean("favorite", favorite)
    }

    suspend fun updateVideosFavorite(actressId: Int, favorite: Boolean): ActressVideosFavoriteResult =
        withContext(Dispatchers.IO) {
            val uri = buildUri("${currentBaseUrl()}/api/actresses/$actressId/favorite-videos", emptyMap())
            val json = requestJson(
                uri = uri,
                method = "POST",
                body = JSONObject().put("favorite", favorite).toString(),
            )
            val result = ActressVideosFavoriteResult(
                favorite = json.optBoolean("favorite", favorite),
                count = json.optInt("count", 0).coerceAtLeast(0),
                deletedMissingCount = json.optInt("deletedMissingCount", 0).coerceAtLeast(0),
            )
            videosFavoriteEventsInternal.tryEmit(
                ActressVideosFavoriteEvent(
                    actressId = actressId,
                    favorite = result.favorite,
                )
            )
            result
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
        private val videosFavoriteEventsInternal = MutableSharedFlow<ActressVideosFavoriteEvent>(extraBufferCapacity = 16)
        val videosFavoriteEvents: SharedFlow<ActressVideosFavoriteEvent> = videosFavoriteEventsInternal.asSharedFlow()
    }
}
