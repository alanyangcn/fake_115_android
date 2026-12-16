package com.zhumeng.fake115.ui.home

import com.zhumeng.fake115.data.model.GenreOption
import com.zhumeng.fake115.data.model.LibraryMovie
import com.zhumeng.fake115.data.model.LibraryQuery
import com.zhumeng.fake115.data.model.LibraryResponse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryOptimizationTest {

    private fun movie(id: Int) = LibraryMovie(
        id = id,
        fid = "fid_$id",
        pc = "pc_$id",
        fanhao = "ABC-$id",
        name = "Movie $id",
        cover = null,
        actressIds = null,
        isFavorite = 0,
        favoriteAt = null,
    )

    @Test
    fun defaultPageSizeIs60AndInPageSizeOptions() {
        assertEquals(60, LIBRARY_DEFAULT_PAGE_SIZE)
        assertTrue(60 in LIBRARY_PAGE_SIZE_OPTIONS)
        assertEquals(60, LibraryUiState().limit)
        assertEquals(60, nextPageSize(30))
        assertEquals(120, nextPageSize(60))
        assertEquals(30, nextPageSize(120))
    }

    @Test
    fun libraryQueryToMapIncludesSkipCountOnlyWhenEnabled() {
        val defaultMap = LibraryQuery(page = 1, limit = 60).toMap()
        assertFalse("skipCount" in defaultMap)

        val appendMap = LibraryQuery(page = 2, limit = 60, skipCount = true).toMap()
        assertEquals("1", appendMap["skipCount"])
        assertEquals("2", appendMap["page"])
        assertEquals("60", appendMap["limit"])
    }

    @Test
    fun mergeLibraryPageInitialLoadUsesServerTotal() {
        val firstPage = (1..60).map(::movie)
        val merged = mergeLibraryPage(
            currentMovies = emptyList(),
            currentTotal = 0,
            currentLimit = 60,
            response = LibraryResponse(videos = firstPage, total = 150, page = 1, limit = 60),
            append = false,
        )

        assertEquals(60, merged.movies.size)
        assertEquals(150, merged.total)
        assertEquals(1, merged.page)
        assertTrue(merged.hasMore)
    }

    @Test
    fun mergeLibraryPageAppendWithSkipCountPreservesTotalAndComputesHasMore() {
        val page1 = (1..60).map(::movie)
        val page2 = (61..120).map(::movie)
        val afterPage2 = mergeLibraryPage(
            currentMovies = page1,
            currentTotal = 150,
            currentLimit = 60,
            response = LibraryResponse(videos = page2, total = 0, page = 2, limit = 60),
            append = true,
        )

        assertEquals(120, afterPage2.movies.size)
        assertEquals(150, afterPage2.total)
        assertEquals(2, afterPage2.page)
        assertTrue(afterPage2.hasMore)

        val page3 = (121..150).map(::movie)
        val afterPage3 = mergeLibraryPage(
            currentMovies = afterPage2.movies,
            currentTotal = afterPage2.total,
            currentLimit = 60,
            response = LibraryResponse(videos = page3, total = 0, page = 3, limit = 60),
            append = true,
        )

        assertEquals(150, afterPage3.movies.size)
        assertEquals(150, afterPage3.total)
        assertEquals(3, afterPage3.page)
        assertFalse(afterPage3.hasMore)
    }

    @Test
    fun mergeLibraryPageAppendStopsWhenShortPageOrExactTotalReached() {
        val page1 = (1..60).map(::movie)

        // Short page (server deleted some items so merged < preservedTotal, but page < limit -> no more)
        val shortPage = mergeLibraryPage(
            currentMovies = page1,
            currentTotal = 150,
            currentLimit = 60,
            response = LibraryResponse(videos = (61..85).map(::movie), total = 0, page = 2, limit = 60),
            append = true,
        )
        assertEquals(85, shortPage.movies.size)
        assertEquals(150, shortPage.total)
        assertFalse(shortPage.hasMore)

        // Exact total reached with full page (120 == 120) -> no more
        val exactTotal = mergeLibraryPage(
            currentMovies = page1,
            currentTotal = 120,
            currentLimit = 60,
            response = LibraryResponse(videos = (61..120).map(::movie), total = 0, page = 2, limit = 60),
            append = true,
        )
        assertEquals(120, exactTotal.movies.size)
        assertEquals(120, exactTotal.total)
        assertFalse(exactTotal.hasMore)

        // Deduplicates overlapping items by id
        val overlapping = mergeLibraryPage(
            currentMovies = page1,
            currentTotal = 150,
            currentLimit = 60,
            response = LibraryResponse(videos = (60..119).map(::movie), total = 0, page = 2, limit = 60),
            append = true,
        )
        assertEquals(119, overlapping.movies.size)
        assertTrue(overlapping.hasMore)
    }

    @Test
    fun genresCacheKeyIsolatesBaseUrlsAndNormalizesTrailingSlash() {
        assertEquals(
            genresCachePrefsKey("https://Site-A.Example///"),
            genresCachePrefsKey("https://site-a.example"),
        )
        assertNotEquals(
            genresCachePrefsKey("https://site-a.example"),
            genresCachePrefsKey("https://site-b.example"),
        )
    }

    @Test
    fun genresCachePayloadRoundTripsWithinTtlAndExpiresAfter24Hours() {
        val genres = listOf(
            GenreOption(id = 1, name = "剧情", videoCount = 42),
            GenreOption(id = 2, name = "科幻", videoCount = 7),
        )
        val cachedAt = 1_700_000_000_000L
        val encoded = encodeGenresCachePayload(genres, cachedAt)

        assertEquals(
            genres,
            decodeGenresCachePayload(encoded, nowMs = cachedAt),
        )
        assertEquals(
            genres,
            decodeGenresCachePayload(encoded, nowMs = cachedAt + GENRES_CACHE_TTL_MS - 1L),
        )
        assertNull(decodeGenresCachePayload(encoded, nowMs = cachedAt + GENRES_CACHE_TTL_MS))
        assertNull(decodeGenresCachePayload(encoded, nowMs = cachedAt - 1L))
        assertNull(decodeGenresCachePayload(null, nowMs = cachedAt))
        assertNull(decodeGenresCachePayload("not-json", nowMs = cachedAt))
        assertNull(decodeGenresCachePayload(encodeGenresCachePayload(emptyList(), cachedAt), nowMs = cachedAt))
    }
}
