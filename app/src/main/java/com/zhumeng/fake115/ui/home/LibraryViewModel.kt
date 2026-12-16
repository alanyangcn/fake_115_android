package com.zhumeng.fake115.ui.home

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.zhumeng.fake115.data.ActressRepository
import com.zhumeng.fake115.data.AppSettings
import com.zhumeng.fake115.data.LibraryRepository
import com.zhumeng.fake115.data.parseLibraryGenres
import com.zhumeng.fake115.data.suspendRunCatching
import com.zhumeng.fake115.data.model.FavoriteFilterMode
import com.zhumeng.fake115.data.model.GenreOption
import com.zhumeng.fake115.data.model.LibraryMovie
import com.zhumeng.fake115.data.model.LibraryQuery
import com.zhumeng.fake115.data.model.LibraryResponse
import com.zhumeng.fake115.data.model.SortOption
import com.zhumeng.fake115.data.model.ViewMode
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

data class LibraryUiState(
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val isLoadingMore: Boolean = false,
    val favoriteUpdatingIds: Set<Int> = emptySet(),
    val deletingIds: Set<Int> = emptySet(),
    val errorMessage: String? = null,
    val movies: List<LibraryMovie> = emptyList(),
    val genres: List<GenreOption> = emptyList(),
    val total: Int = 0,
    val page: Int = 1,
    val limit: Int = LIBRARY_DEFAULT_PAGE_SIZE,
    val hasMore: Boolean = false,
    val searchInput: String = "",
    val sortOption: SortOption = SortOption.ReleaseDate,
    val sortOrder: String = "desc",
    val favoriteFilter: FavoriteFilterMode = FavoriteFilterMode.All,
    val viewMode: ViewMode = ViewMode.Normal,
    val selectedYear: String? = null,
    val selectedMonth: String? = null,
    val selectedGenres: Set<String> = emptySet(),
    val selectedActress: String? = null,
    val selectedStudio: String? = null,
    val selectedPublisher: String? = null,
    val selectedSeries: String? = null,
    val selectedFanhaoSeries: String? = null,
) {
    val activeDetailFilterLabel: String?
        get() = when {
            selectedStudio != null -> "制作商：$selectedStudio"
            selectedPublisher != null -> "发行商：$selectedPublisher"
            selectedSeries != null -> "系列：$selectedSeries"
            selectedFanhaoSeries != null -> "番号系列：$selectedFanhaoSeries"
            selectedActress != null -> "演出人员：$selectedActress"
            selectedGenres.size == 1 -> "类别：${selectedGenres.first()}"
            selectedGenres.size > 1 -> "类别：${selectedGenres.size} 项"
            else -> null
        }
}

private data class SavedLibraryState(
    val sortOption: SortOption,
    val sortOrder: String,
    val favoriteFilter: FavoriteFilterMode,
    val viewMode: ViewMode,
    val limit: Int,
    val selectedActress: String?,
)

class LibraryViewModel(
    application: Application,
) : AndroidViewModel(application) {
    private val repository = LibraryRepository(application)
    private val prefs = application.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _uiState = MutableStateFlow(
        LibraryUiState().applySavedState(readSavedState())
    )
    val uiState: StateFlow<LibraryUiState> = _uiState.asStateFlow()
    private val _toastMessages = Channel<String>(Channel.BUFFERED)
    val toastMessages: Flow<String> = _toastMessages.receiveAsFlow()
    private val _scrollToTopEvents = Channel<Unit>(Channel.CONFLATED)
    val scrollToTopEvents: Flow<Unit> = _scrollToTopEvents.receiveAsFlow()

    private var hasInitialized = false
    private var genresLoaded = false
    private var requestGeneration = 0
    private var loadJob: Job? = null
    private var searchJob: Job? = null
    private var genresJob: Job? = null

    init {
        observeRepositoryEvents()
    }

    fun ensureLoaded() {
        if (hasInitialized) return
        hasInitialized = true
        loadInitial()
    }

    fun reset() {
        loadJob?.cancel()
        searchJob?.cancel()
        genresJob?.cancel()
        loadJob = null
        searchJob = null
        genresJob = null
        hasInitialized = false
        genresLoaded = false
        requestGeneration += 1
        _uiState.value = LibraryUiState()
    }

    fun onSearchInputChanged(value: String) {
        _uiState.update { it.copy(searchInput = value) }
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            delay(SEARCH_DEBOUNCE_MS)
            searchJob = null
            loadLibrary(page = 1, isRefreshing = false, append = false)
        }
    }

    fun submitSearch() {
        searchJob?.cancel()
        searchJob = null
        loadLibrary(page = 1, isRefreshing = false, append = false)
    }

    fun setSortOption(option: SortOption) {
        _uiState.update { it.copy(sortOption = option) }
        persistCurrentControls()
        loadLibrary(page = 1, isRefreshing = false, append = false)
    }

    fun cyclePageSize() {
        _uiState.update {
            it.copy(limit = nextPageSize(it.limit))
        }
        persistCurrentControls()
        loadLibrary(page = 1, isRefreshing = false, append = false)
    }

    fun toggleSortOrder() {
        _uiState.update {
            it.copy(sortOrder = if (it.sortOrder == "desc") "asc" else "desc")
        }
        persistCurrentControls()
        loadLibrary(page = 1, isRefreshing = false, append = false)
    }

    fun cycleFavoriteFilter() {
        _uiState.update {
            val next = when (it.favoriteFilter) {
                FavoriteFilterMode.All -> FavoriteFilterMode.Favorite
                FavoriteFilterMode.Favorite -> FavoriteFilterMode.Unfavorite
                FavoriteFilterMode.Unfavorite -> FavoriteFilterMode.All
            }
            it.copy(favoriteFilter = next)
        }
        persistCurrentControls()
        loadLibrary(page = 1, isRefreshing = false, append = false)
    }

    fun toggleViewMode() {
        _uiState.update {
            it.copy(
                viewMode = if (it.viewMode == ViewMode.Normal) ViewMode.Compact else ViewMode.Normal
            )
        }
        persistCurrentControls()
    }

    fun toggleYear(year: String) {
        _uiState.update {
            it.copy(selectedYear = if (it.selectedYear == year) null else year)
        }
        loadLibrary(page = 1, isRefreshing = false, append = false)
    }

    fun toggleMonth(month: String) {
        _uiState.update {
            it.copy(selectedMonth = if (it.selectedMonth == month) null else month)
        }
        loadLibrary(page = 1, isRefreshing = false, append = false)
    }

    fun toggleGenre(name: String) {
        _uiState.update { current ->
            val next = current.selectedGenres.toMutableSet()
            if (!next.add(name)) next.remove(name)
            current.copy(selectedGenres = next)
        }
        loadLibrary(page = 1, isRefreshing = false, append = false)
    }

    fun filterByActress(name: String) {
        filterByDetailTag(LibraryDetailFilterType.Actress, name)
    }

    fun filterByDetailTag(type: LibraryDetailFilterType, value: String) {
        val tag = value.trim()
        if (tag.isBlank()) return

        searchJob?.cancel()
        _uiState.update {
            it.copy(
                searchInput = if (type == LibraryDetailFilterType.FanhaoSeries) tag else "",
                selectedYear = null,
                selectedMonth = null,
                selectedGenres = if (type == LibraryDetailFilterType.Genre) setOf(tag) else emptySet(),
                selectedActress = if (type == LibraryDetailFilterType.Actress) tag else null,
                selectedStudio = if (type == LibraryDetailFilterType.Studio) tag else null,
                selectedPublisher = if (type == LibraryDetailFilterType.Publisher) tag else null,
                selectedSeries = if (type == LibraryDetailFilterType.Series) tag else null,
                selectedFanhaoSeries = if (type == LibraryDetailFilterType.FanhaoSeries) tag else null,
            )
        }
        persistCurrentControls()
        loadLibrary(page = 1, isRefreshing = false, append = false)
    }

    fun clearDetailFilter() {
        _uiState.update {
            it.copy(
                selectedActress = null,
                selectedGenres = emptySet(),
                selectedStudio = null,
                selectedPublisher = null,
                selectedSeries = null,
                selectedFanhaoSeries = null,
                searchInput = if (it.selectedFanhaoSeries != null) "" else it.searchInput,
            )
        }
        persistCurrentControls()
        loadLibrary(page = 1, isRefreshing = false, append = false)
    }

    fun clearFilters() {
        _uiState.update {
            it.copy(
                selectedYear = null,
                selectedMonth = null,
                selectedGenres = emptySet(),
                selectedActress = null,
                selectedStudio = null,
                selectedPublisher = null,
                selectedSeries = null,
                selectedFanhaoSeries = null,
                favoriteFilter = FavoriteFilterMode.All,
            )
        }
        persistCurrentControls()
        loadLibrary(page = 1, isRefreshing = false, append = false)
    }

    fun refresh() {
        loadGenresIfNeeded(forceRefresh = true)
        loadLibrary(page = 1, isRefreshing = true, append = false)
    }

    fun loadMore() {
        val current = _uiState.value
        if (current.isLoading || current.isRefreshing || current.isLoadingMore || !current.hasMore) return
        loadLibrary(page = current.page + 1, isRefreshing = false, append = true)
    }

    fun toggleFavorite(movieId: Int) {
        val current = _uiState.value
        if (movieId in current.favoriteUpdatingIds) return

        val movie = current.movies.firstOrNull { it.id == movieId } ?: return
        val targetFavorite = movie.isFavorite != 1

        _uiState.update {
            it.copy(favoriteUpdatingIds = it.favoriteUpdatingIds + movieId, errorMessage = null)
        }

        viewModelScope.launch {
            suspendRunCatching {
                repository.updateFavorite(movieId = movieId, favorite = targetFavorite)
            }.onSuccess { favorite ->
                applyFavoriteLocally(movieId = movieId, favorite = favorite, updatingCompleted = true)
            }.onFailure { error ->
                _uiState.update {
                    it.copy(
                        favoriteUpdatingIds = it.favoriteUpdatingIds - movieId,
                        errorMessage = error.message ?: "收藏操作失败。",
                    )
                }
            }
        }
    }

    fun deleteMovie(movieId: Int) {
        val current = _uiState.value
        if (movieId in current.deletingIds) return

        _uiState.update {
            it.copy(deletingIds = it.deletingIds + movieId, errorMessage = null)
        }

        viewModelScope.launch {
            suspendRunCatching {
                repository.deleteMovie(movieId)
            }.onSuccess { message ->
                removeMovieLocally(movieId, deletingCompleted = true)
                _toastMessages.trySend(message)
            }.onFailure { error ->
                _uiState.update {
                    it.copy(
                        deletingIds = it.deletingIds - movieId,
                        errorMessage = error.message ?: "删除失败。",
                    )
                }
                _toastMessages.trySend(error.message ?: "删除失败。")
            }
        }
    }

    private fun observeRepositoryEvents() {
        viewModelScope.launch {
            LibraryRepository.deletedMovieEvents.collect { movieId ->
                removeMovieLocally(movieId, deletingCompleted = true)
            }
        }
        viewModelScope.launch {
            LibraryRepository.favoriteMovieEvents.collect { event ->
                applyFavoriteLocally(
                    movieId = event.movieId,
                    favorite = event.favorite,
                    updatingCompleted = false,
                )
            }
        }
        viewModelScope.launch {
            ActressRepository.videosFavoriteEvents.collect { event ->
                applyActressVideosFavoriteLocally(
                    actressId = event.actressId,
                    favorite = event.favorite,
                )
            }
        }
    }

    private fun applyActressVideosFavoriteLocally(
        actressId: Int,
        favorite: Boolean,
    ) {
        val targetFlag = if (favorite) 1 else 0
        _uiState.update { state ->
            var removedCount = 0
            var changed = false
            val shouldRemoveMismatch =
                (state.favoriteFilter == FavoriteFilterMode.Favorite && !favorite) ||
                    (state.favoriteFilter == FavoriteFilterMode.Unfavorite && favorite)
            val updatedMovies = buildList(state.movies.size) {
                for (movie in state.movies) {
                    if (!movieHasActressId(movie.actressIds, actressId)) {
                        add(movie)
                        continue
                    }
                    if (shouldRemoveMismatch) {
                        removedCount += 1
                        changed = true
                    } else if (movie.isFavorite != targetFlag) {
                        add(movie.copy(isFavorite = targetFlag))
                        changed = true
                    } else {
                        add(movie)
                    }
                }
            }
            if (!changed) return@update state
            state.copy(
                movies = updatedMovies,
                total = (state.total - removedCount).coerceAtLeast(0),
            )
        }
    }

    private fun applyFavoriteLocally(
        movieId: Int,
        favorite: Boolean,
        updatingCompleted: Boolean,
    ) {
        _uiState.update { state ->
            val existing = state.movies.firstOrNull { it.id == movieId }
            val targetFlag = if (favorite) 1 else 0
            val shouldRemove = existing != null && (
                (state.favoriteFilter == FavoriteFilterMode.Favorite && !favorite) ||
                    (state.favoriteFilter == FavoriteFilterMode.Unfavorite && favorite)
            )
            val updatedMovies = when {
                existing == null -> state.movies
                shouldRemove -> state.movies.filterNot { it.id == movieId }
                existing.isFavorite == targetFlag -> state.movies
                else -> state.movies.map { row ->
                    if (row.id == movieId) row.copy(isFavorite = targetFlag) else row
                }
            }
            state.copy(
                movies = updatedMovies,
                total = if (shouldRemove) (state.total - 1).coerceAtLeast(0) else state.total,
                favoriteUpdatingIds = if (updatingCompleted) {
                    state.favoriteUpdatingIds - movieId
                } else {
                    state.favoriteUpdatingIds
                },
            )
        }
    }

    private fun removeMovieLocally(movieId: Int, deletingCompleted: Boolean) {
        _uiState.update { state ->
            val existed = state.movies.any { it.id == movieId }
            state.copy(
                movies = if (existed) state.movies.filterNot { it.id == movieId } else state.movies,
                total = if (existed) (state.total - 1).coerceAtLeast(0) else state.total,
                deletingIds = if (deletingCompleted) state.deletingIds - movieId else state.deletingIds,
            )
        }
    }

    private fun loadInitial() {
        loadGenresIfNeeded()
        loadLibrary(page = 1, isRefreshing = false, append = false)
    }

    private fun loadGenresIfNeeded(forceRefresh: Boolean = false) {
        if (!forceRefresh && genresLoaded) return
        val baseUrl = AppSettings.getApiBaseUrl(getApplication())
        val cacheKey = genresCachePrefsKey(baseUrl)
        if (!forceRefresh) {
            val cached = decodeGenresCachePayload(
                raw = prefs.getString(cacheKey, null),
                nowMs = System.currentTimeMillis(),
            )
            if (cached != null) {
                genresLoaded = true
                _uiState.update { it.copy(genres = cached) }
                return
            }
        }
        genresLoaded = true
        genresJob?.cancel()
        genresJob = viewModelScope.launch {
            suspendRunCatching { repository.fetchGenres() }
                .onSuccess { rows ->
                    if (rows.isNotEmpty()) {
                        prefs.edit()
                            .putString(cacheKey, encodeGenresCachePayload(rows, System.currentTimeMillis()))
                            .apply()
                    }
                    if (AppSettings.getApiBaseUrl(getApplication()) == baseUrl) {
                        _uiState.update { it.copy(genres = rows) }
                    }
                }
                .onFailure {
                    if (_uiState.value.genres.isEmpty()) {
                        genresLoaded = false
                    }
                }
        }
    }

    private fun loadLibrary(page: Int, isRefreshing: Boolean, append: Boolean) {
        hasInitialized = true
        loadGenresIfNeeded()
        if (!append) {
            searchJob?.cancel()
            searchJob = null
            loadJob?.cancel()
        }
        val generation = ++requestGeneration
        loadJob = viewModelScope.launch {
            val current = _uiState.value
            _uiState.update {
                it.copy(
                    isLoading = !isRefreshing && !append,
                    isRefreshing = isRefreshing,
                    isLoadingMore = append,
                    errorMessage = null,
                )
            }

            suspendRunCatching {
                repository.fetchLibrary(
                    LibraryQuery(
                        page = page,
                        limit = current.limit,
                        search = current.searchInput.trim(),
                        sortBy = current.sortOption.queryValue,
                        sortOrder = current.sortOrder,
                        favorite = current.favoriteFilter.toQueryValue(),
                        year = current.selectedYear,
                        month = current.selectedMonth,
                        genres = current.selectedGenres.takeIf { it.isNotEmpty() }?.joinToString(","),
                        actress = current.selectedActress,
                        studio = current.selectedStudio,
                        publisher = current.selectedPublisher,
                        series = current.selectedSeries,
                        fanhaoSeries = current.selectedFanhaoSeries,
                        skipCount = append,
                    )
                )
            }.onSuccess { response ->
                if (generation != requestGeneration) return@launch
                _uiState.update {
                    val merged = mergeLibraryPage(
                        currentMovies = it.movies,
                        currentTotal = it.total,
                        currentLimit = it.limit,
                        response = response,
                        append = append,
                    )
                    it.copy(
                        isLoading = false,
                        isRefreshing = false,
                        isLoadingMore = false,
                        errorMessage = null,
                        movies = merged.movies,
                        total = merged.total,
                        page = merged.page,
                        hasMore = merged.hasMore,
                    )
                }
                if (!append && !isRefreshing) {
                    _scrollToTopEvents.trySend(Unit)
                }
            }.onFailure { error ->
                if (generation != requestGeneration) return@launch
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isRefreshing = false,
                        isLoadingMore = false,
                        errorMessage = error.message?.takeIf { it.isNotBlank() } ?: "加载影片库失败，请稍后重试。",
                    )
                }
            }
        }
    }

    private fun readSavedState(): SavedLibraryState {
        return SavedLibraryState(
            sortOption = SortOption.entries.firstOrNull {
                it.queryValue == prefs.getString(KEY_SORT_OPTION, SortOption.ReleaseDate.queryValue)
            } ?: SortOption.ReleaseDate,
            sortOrder = prefs.getString(KEY_SORT_ORDER, "desc") ?: "desc",
            favoriteFilter = FavoriteFilterMode.entries.firstOrNull {
                it.name == prefs.getString(KEY_FAVORITE_FILTER, FavoriteFilterMode.All.name)
            } ?: FavoriteFilterMode.All,
            viewMode = ViewMode.entries.firstOrNull {
                it.name == prefs.getString(KEY_VIEW_MODE, ViewMode.Normal.name)
            } ?: ViewMode.Normal,
            limit = prefs.getInt(KEY_PAGE_SIZE, DEFAULT_PAGE_SIZE).takeIf {
                it in PAGE_SIZE_OPTIONS
            } ?: DEFAULT_PAGE_SIZE,
            selectedActress = prefs.getString(KEY_SELECTED_ACTRESS, null)?.takeIf { it.isNotBlank() },
        )
    }

    private fun persistCurrentControls() {
        val current = _uiState.value
        prefs.edit()
            .putString(KEY_SORT_OPTION, current.sortOption.queryValue)
            .putString(KEY_SORT_ORDER, current.sortOrder)
            .putString(KEY_FAVORITE_FILTER, current.favoriteFilter.name)
            .putString(KEY_VIEW_MODE, current.viewMode.name)
            .putInt(KEY_PAGE_SIZE, current.limit)
            .putString(KEY_SELECTED_ACTRESS, current.selectedActress.orEmpty())
            .apply()
    }

    private fun LibraryUiState.applySavedState(saved: SavedLibraryState): LibraryUiState {
        return copy(
            sortOption = saved.sortOption,
            sortOrder = saved.sortOrder,
            favoriteFilter = saved.favoriteFilter,
            viewMode = saved.viewMode,
            limit = saved.limit,
            selectedActress = saved.selectedActress,
        )
    }

    companion object {
        private const val PREFS_NAME = "library_prefs"
        private const val KEY_SORT_OPTION = "sort_option"
        private const val KEY_SORT_ORDER = "sort_order"
        private const val KEY_FAVORITE_FILTER = "favorite_filter"
        private const val KEY_VIEW_MODE = "view_mode"
        private const val KEY_PAGE_SIZE = "page_size"
        private const val KEY_SELECTED_ACTRESS = "selected_actress"
        private const val DEFAULT_PAGE_SIZE = LIBRARY_DEFAULT_PAGE_SIZE
        private val PAGE_SIZE_OPTIONS = LIBRARY_PAGE_SIZE_OPTIONS
        private const val SEARCH_DEBOUNCE_MS = 350L
    }
}

internal const val LIBRARY_DEFAULT_PAGE_SIZE = 60
internal val LIBRARY_PAGE_SIZE_OPTIONS = listOf(30, 60, 120)
internal const val GENRES_CACHE_TTL_MS = 24L * 60L * 60L * 1000L

internal data class LibraryPageMergeResult(
    val movies: List<LibraryMovie>,
    val total: Int,
    val page: Int,
    val hasMore: Boolean,
)

internal fun mergeLibraryPage(
    currentMovies: List<LibraryMovie>,
    currentTotal: Int,
    currentLimit: Int,
    response: LibraryResponse,
    append: Boolean,
): LibraryPageMergeResult {
    val mergedMovies = if (append) {
        (currentMovies + response.videos).distinctBy { movie -> movie.id }
    } else {
        response.videos
    }
    val preservedTotal = if (append && response.total <= 0) {
        currentTotal.coerceAtLeast(0)
    } else {
        response.total.coerceAtLeast(0)
    }
    val effectiveLimit = response.limit.takeIf { it > 0 } ?: currentLimit.coerceAtLeast(1)
    val hasMore = if (append && response.total <= 0) {
        response.videos.size >= effectiveLimit && (preservedTotal <= 0 || mergedMovies.size < preservedTotal)
    } else {
        mergedMovies.size < preservedTotal
    }
    return LibraryPageMergeResult(
        movies = mergedMovies,
        total = preservedTotal,
        page = response.page,
        hasMore = hasMore,
    )
}

internal fun genresCachePrefsKey(baseUrl: String): String {
    val normalized = baseUrl.trim().trimEnd('/').lowercase(Locale.ROOT)
    return "genres_cache_v1:$normalized"
}

internal fun encodeGenresCachePayload(genres: List<GenreOption>, cachedAtMs: Long): String {
    val array = JSONArray()
    for (genre in genres) {
        array.put(
            JSONObject()
                .put("id", genre.id)
                .put("name", genre.name)
                .put("videoCount", genre.videoCount)
        )
    }
    return JSONObject()
        .put("cachedAt", cachedAtMs)
        .put("genres", array)
        .toString()
}

internal fun decodeGenresCachePayload(
    raw: String?,
    nowMs: Long,
    ttlMs: Long = GENRES_CACHE_TTL_MS,
): List<GenreOption>? {
    if (raw.isNullOrBlank()) return null
    val json = runCatching { JSONObject(raw) }.getOrNull() ?: return null
    val cachedAt = json.optLong("cachedAt", -1L)
    if (cachedAt <= 0L) return null
    val age = nowMs - cachedAt
    if (age < 0L || age >= ttlMs) return null
    return parseLibraryGenres(json.optJSONArray("genres")).takeIf { it.isNotEmpty() }
}

enum class LibraryDetailFilterType(val queryKey: String) {
    Studio("studio"),
    Publisher("publisher"),
    Series("series"),
    Genre("genres"),
    Actress("actress"),
    FanhaoSeries("fanhaoSeries");

    companion object {
        fun fromQueryKey(value: String): LibraryDetailFilterType? {
            return entries.firstOrNull { it.queryKey == value }
        }
    }
}

internal fun nextPageSize(current: Int): Int {
    val options = LIBRARY_PAGE_SIZE_OPTIONS
    val index = options.indexOf(current)
    return if (index == -1 || index == options.lastIndex) options.first() else options[index + 1]
}

internal fun movieHasActressId(actressIds: String?, actressId: Int): Boolean {
    if (actressIds.isNullOrBlank() || actressId <= 0) return false
    val target = actressId.toString()
    return actressIds.split(',').any { it.trim() == target }
}

private fun FavoriteFilterMode.toQueryValue(): String? {
    return when (this) {
        FavoriteFilterMode.All -> null
        FavoriteFilterMode.Favorite -> "1"
        FavoriteFilterMode.Unfavorite -> "0"
    }
}
