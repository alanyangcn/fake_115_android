package com.zhumeng.fake115.data

import android.content.Context
import android.net.Uri
import com.zhumeng.fake115.data.model.Actress
import com.zhumeng.fake115.data.model.ActressQuery
import com.zhumeng.fake115.data.model.ActressResponse
import com.zhumeng.fake115.data.model.ActressVideosFavoriteResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import androidx.core.net.toUri

class ActressRepository(
    private val context: Context,
    private val baseUrl: String = ApiConfig.BASE_URL,
) {
    suspend fun fetchActresses(query: ActressQuery): ActressResponse = withContext(Dispatchers.IO) {
        val uri = buildUri("$baseUrl/api/actresses", query.toMap())
        val json = requestJson(uri)

        ActressResponse(
            actresses = parseActresses(json.optJSONArray("actresses")),
            total = json.optInt("total"),
            page = json.optInt("page", query.page),
            limit = json.optInt("limit", query.limit),
        )
    }

    suspend fun updateFavorite(actressId: Int, favorite: Boolean): Boolean = withContext(Dispatchers.IO) {
        val uri = buildUri("$baseUrl/api/actresses/$actressId/favorite", emptyMap())
        val json = requestJson(
            uri = uri,
            method = "POST",
            body = JSONObject().put("favorite", favorite).toString(),
        )
        json.optBoolean("favorite", favorite)
    }

    suspend fun updateVideosFavorite(actressId: Int, favorite: Boolean): ActressVideosFavoriteResult =
        withContext(Dispatchers.IO) {
            val uri = buildUri("$baseUrl/api/actresses/$actressId/favorite-videos", emptyMap())
            val json = requestJson(
                uri = uri,
                method = "POST",
                body = JSONObject().put("favorite", favorite).toString(),
            )
            ActressVideosFavoriteResult(
                favorite = json.optBoolean("favorite", favorite),
                count = json.optInt("count", 0),
                deletedMissingCount = json.optInt("deletedMissingCount", 0),
            )
        }

    private fun buildUri(base: String, params: Map<String, String>): Uri {
        val builder = base.toUri().buildUpon()
        params.forEach { (key, value) -> builder.appendQueryParameter(key, value) }
        return builder.build()
    }

    private fun requestJson(
        uri: Uri,
        method: String = "GET",
        body: String? = null,
    ): JSONObject = SiteApi.requestJson(context, uri.toString(), method, body)

    private fun parseActresses(rows: JSONArray?): List<Actress> {
        if (rows == null) return emptyList()

        return buildList {
            for (index in 0 until rows.length()) {
                val row = rows.optJSONObject(index) ?: continue
                add(
                    Actress(
                        id = row.optInt("id"),
                        name = row.optString("name"),
                        avatar = row.optString("avatar").takeIf { it.isNotBlank() && it != "null" },
                        videoCount = row.optInt("videoCount"),
                        isFavorite = row.optInt("isFavorite"),
                        favoriteAt = row.optLong("favoriteAt").takeIf { it > 0L },
                        isFavoriteAllVideos = row.optInt("isFavoriteAllVideos"),
                    )
                )
            }
        }
    }
}
