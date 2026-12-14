package com.zhumeng.fake115.ui.netdisk

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.zhumeng.fake115.data.AppSettings
import com.zhumeng.fake115.data.CookieStore
import com.zhumeng.fake115.data.NetDiskRepository
import com.zhumeng.fake115.data.suspendRunCatching
import com.zhumeng.fake115.data.model.FavoriteFilterMode
import com.zhumeng.fake115.data.model.NetDiskFile
import com.zhumeng.fake115.data.model.NetDiskPathNode
import com.zhumeng.fake115.data.model.NetDiskQuery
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
import kotlin.math.ceil

private const val LOAD_ERROR = "加载网盘文件失败。"
enum class NetDiskSortOption(
    val queryValue: String,
) {
    UpdateTime("user_utime"),
    FileName("file_name"),
    FileSize("file_size"),
    FileType("file_type"),
    CreatedTime("user_ptime"),
    OpenedTime("user_otime"),
    ;

    fun next(): NetDiskSortOption {
        val all = entries
        return all[(ordinal + 1) % all.size]
    }
}

enum class NetDiskViewMode {
    List,
    Waterfall,
}

enum class NetDiskDurationSortOrder {
    Asc,
    Desc,
}

data class NetDiskUiState(
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val isLoadingMore: Boolean = false,
    val isLoadingAll: Boolean = false,
    val errorMessage: String? = null,
    val rawFiles: List<NetDiskFile> = emptyList(),
    val files: List<NetDiskFile> = emptyList(),
    val searchInput: String = "",
    val searchAll: Boolean = false,
    val category: String = "",
    val labelFilter: String = "",
    val contentResetVersion: Int = 0,
    val count: Int = 0,
    val offset: Int = 0,
    val limit: Int = 50,
    val currentCid: String = "0",
    val path: List<NetDiskPathNode> = emptyList(),
    val onlyVideos: Boolean = false,
    val favoriteFilter: FavoriteFilterMode = FavoriteFilterMode.All,
    val sortOption: NetDiskSortOption = NetDiskSortOption.FileSize,
    val isAscending: Boolean = false,
    val durationSortOrder: NetDiskDurationSortOrder? = null,
    val viewMode: NetDiskViewMode = NetDiskViewMode.List,
    val starUpdatingIds: Set<String> = emptySet(),
    val deletingIds: Set<String> = emptySet(),
    val movingIds: Set<String> = emptySet(),
) {
    val hasMore: Boolean
        get() = rawFiles.size + offset < count

    val currentPage: Int
        get() = (offset / limit) + 1

    val totalPages: Int
        get() = maxOf(1, ceil(count / limit.toDouble()).toInt())

    val hasPreviousPage: Boolean
        get() = offset > 0

    val hasNextPage: Boolean
        get() = offset + limit < count
}

const val CATEGORY_VIDEO = "4"

// 115 文件类型筛选（type 参数），顺序参照 115 网页导航；空字符串表示全部。
val NET_DISK_CATEGORIES = linkedMapOf(
    "" to "全部",
    CATEGORY_VIDEO to "视频",
    "3" to "音频",
    "2" to "图片",
    "1" to "文档",
    "6" to "软件",
    "5" to "压缩包",
    "other" to "其他",
)

class NetDiskViewModel(
    application: Application,
) : AndroidViewModel(application) {
    private val repository = NetDiskRepository(application)
    private var hasInitialized = false
    private var loadedCookieVersion = CookieStore.changes.value
    private var requestGeneration = 0
    private var loadJob: Job? = null
    private var searchJob: Job? = null
    private val prefs = application.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _uiState = MutableStateFlow(loadSavedFilters())
    val uiState: StateFlow<NetDiskUiState> = _uiState.asStateFlow()
    private val _toastMessages = Channel<String>(Channel.BUFFERED)
    val toastMessages: Flow<String> = _toastMessages.receiveAsFlow()

    init {
        observeRepositoryEvents()
    }

    fun ensureLoaded() {
        if (hasInitialized) return
        hasInitialized = true
        val current = _uiState.value
        loadFiles(
            cid = current.currentCid,
            offset = 0,
            isRefreshing = false,
            append = false,
            onlyVideos = current.onlyVideos,
        )
    }

    fun reset() {
        loadJob?.cancel()
        searchJob?.cancel()
        loadJob = null
        searchJob = null
        hasInitialized = false
        requestGeneration += 1
        _uiState.value = NetDiskUiState()
    }

    private fun observeRepositoryEvents() {
        viewModelScope.launch {
            CookieStore.changes.collect { version ->
                if (hasInitialized && version != loadedCookieVersion) {
                    hasInitialized = false
                    ensureLoaded()
                }
            }
        }
        viewModelScope.launch {
            NetDiskRepository.starredFileEvents.collect { event ->
                updateFileStarLocally(event.fileId, event.isStarred)
            }
        }
        viewModelScope.launch {
            NetDiskRepository.deletedFileEvents.collect { fileId ->
                removeFileLocally(fileId)
            }
        }
    }

    private fun updateFileStarLocally(fileId: String, isStarred: Boolean) {
        _uiState.update { state ->
            val rawFiles = state.rawFiles.map { file ->
                if (file.id == fileId) file.copy(isStarred = isStarred) else file
            }
            state.copy(
                rawFiles = rawFiles,
                files = rawFiles.toDisplayedFiles(state.favoriteFilter, state.durationSortOrder),
            )
        }
    }

    private fun removeFileLocally(fileId: String) {
        _uiState.update { state ->
            val existed = state.rawFiles.any { it.id == fileId }
            val rawFiles = state.rawFiles.filterNot { it.id == fileId }
            state.copy(
                rawFiles = rawFiles,
                files = rawFiles.toDisplayedFiles(state.favoriteFilter, state.durationSortOrder),
                count = if (existed) (state.count - 1).coerceAtLeast(0) else state.count,
            )
        }
    }

    fun refresh() {
        val current = _uiState.value
        loadFiles(
            cid = current.currentCid,
            offset = current.offset,
            isRefreshing = true,
            append = false,
            onlyVideos = current.onlyVideos,
        )
    }

    fun loadMore() {
        val current = _uiState.value
        if (current.isLoading || current.isRefreshing || current.isLoadingMore || current.isLoadingAll || !current.hasMore) return
        loadFiles(
            cid = current.currentCid,
            offset = current.offset + current.rawFiles.size,
            isRefreshing = false,
            append = true,
            onlyVideos = current.onlyVideos,
        )
    }

    fun openDirectory(file: NetDiskFile) {
        if (!file.isDirectory) return
        clearQueryForNavigation()
        loadFiles(
            cid = file.id,
            offset = 0,
            isRefreshing = false,
            append = false,
            onlyVideos = _uiState.value.onlyVideos,
        )
    }

    private fun clearQueryForNavigation() {
        searchJob?.cancel()
        _uiState.update { it.copy(searchInput = "", labelFilter = "", favoriteFilter = FavoriteFilterMode.All) }
    }

    fun openPath(cid: String) {
        clearQueryForNavigation()
        loadFiles(
            cid = cid.ifBlank { "0" },
            offset = 0,
            isRefreshing = false,
            append = false,
            onlyVideos = _uiState.value.onlyVideos,
        )
    }

    fun navigateUp() {
        clearQueryForNavigation()
        val path = _uiState.value.path
        val parentCid = if (path.size >= 2) path[path.lastIndex - 1].cid else "0"
        loadFiles(
            cid = parentCid.ifBlank { "0" },
            offset = 0,
            isRefreshing = false,
            append = false,
            onlyVideos = _uiState.value.onlyVideos,
        )
    }

    fun cycleFavoriteFilter() {
        _uiState.update { state ->
            val next = when (state.favoriteFilter) {
                FavoriteFilterMode.All -> FavoriteFilterMode.Favorite
                FavoriteFilterMode.Favorite -> FavoriteFilterMode.Unfavorite
                FavoriteFilterMode.Unfavorite -> FavoriteFilterMode.All
            }
            state.copy(
                favoriteFilter = next,
                files = state.rawFiles.toDisplayedFiles(next, state.durationSortOrder),
            )
        }
        saveFilters()
        if (_uiState.value.favoriteFilter == FavoriteFilterMode.Favorite) {
            _uiState.update { it.copy(currentCid = "0") }
        }
        reloadFromFirstPage(_uiState.value.onlyVideos)
    }

    fun onSearchInputChanged(value: String) {
        searchJob?.cancel()
        loadJob?.cancel()
        requestGeneration++
        _uiState.update {
            it.copy(
                searchInput = value,
                rawFiles = emptyList(),
                files = emptyList(),
                count = 0,
                offset = 0,
                isLoading = true,
                isRefreshing = false,
                isLoadingMore = false,
                isLoadingAll = false,
                errorMessage = null,
                contentResetVersion = it.contentResetVersion + 1,
            )
        }
        searchJob = viewModelScope.launch {
            delay(350)
            searchJob = null
            reloadFromFirstPage(_uiState.value.onlyVideos)
        }
    }

    fun submitSearch() {
        searchJob?.cancel()
        searchJob = null
        reloadFromFirstPage(_uiState.value.onlyVideos)
    }

    fun setSearchAll(all: Boolean) {
        _uiState.update { it.copy(searchAll = all) }
        reloadFromFirstPage(_uiState.value.onlyVideos)
    }

    fun setCategory(category: String) {
        if (category !in NET_DISK_CATEGORIES) return
        val onlyVideos = category == CATEGORY_VIDEO
        _uiState.update {
            it.copy(
                category = category,
                onlyVideos = onlyVideos,
                durationSortOrder = if (onlyVideos) it.durationSortOrder else null,
            )
        }
        saveFilters()
        reloadFromFirstPage(onlyVideos)
    }

    fun setLabelFilter(id: String) {
        _uiState.update { it.copy(labelFilter = id, currentCid = "0", searchInput = "", favoriteFilter = FavoriteFilterMode.All) }
        reloadFromFirstPage(_uiState.value.onlyVideos)
    }

    fun cycleSortOption() {
        _uiState.update { it.copy(sortOption = it.sortOption.next()) }
        saveFilters()
        reloadFromFirstPage(onlyVideos = _uiState.value.onlyVideos)
    }

    fun setSortOption(option: NetDiskSortOption) {
        _uiState.update { it.copy(sortOption = option) }
        saveFilters()
        reloadFromFirstPage(onlyVideos = _uiState.value.onlyVideos)
    }

    fun toggleSortOrder() {
        _uiState.update { it.copy(isAscending = !it.isAscending) }
        saveFilters()
        reloadFromFirstPage(onlyVideos = _uiState.value.onlyVideos)
    }

    fun cyclePageSize() {
        _uiState.update {
            it.copy(
                limit = when (it.limit) {
                    20 -> 50
                    50 -> 100
                    100 -> 1150
                    else -> 20
                }
            )
        }
        saveFilters()
        reloadFromFirstPage(onlyVideos = _uiState.value.onlyVideos)
    }

    fun toggleViewMode() {
        _uiState.update {
            it.copy(
                viewMode = when (it.viewMode) {
                    NetDiskViewMode.List -> NetDiskViewMode.Waterfall
                    NetDiskViewMode.Waterfall -> NetDiskViewMode.List
                }
            )
        }
        saveFilters()
    }

    fun toggleDurationSort() {
        _uiState.update { state ->
            if (!state.onlyVideos) {
                state.copy(durationSortOrder = null)
            } else {
                val next = when (state.durationSortOrder) {
                    NetDiskDurationSortOrder.Asc -> NetDiskDurationSortOrder.Desc
                    NetDiskDurationSortOrder.Desc -> null
                    null -> NetDiskDurationSortOrder.Asc
                }
                state.copy(
                    durationSortOrder = next,
                    files = state.rawFiles.toDisplayedFiles(state.favoriteFilter, next),
                )
            }
        }
        saveFilters()
    }

    fun toggleFileStar(fileId: String) {
        val current = _uiState.value
        if (fileId in current.starUpdatingIds) return
        val file = current.rawFiles.firstOrNull { it.id == fileId } ?: return
        val nextStarred = !file.isStarred
        _uiState.update {
            it.copy(starUpdatingIds = it.starUpdatingIds + fileId)
        }
        viewModelScope.launch {
            suspendRunCatching {
                repository.updateStar(fileId = fileId, star = nextStarred)
            }.onFailure { error ->
                _toastMessages.trySend(error.message ?: "星标操作失败")
            }
            _uiState.update {
                it.copy(starUpdatingIds = it.starUpdatingIds - fileId)
            }
        }
    }

    fun deleteFile(fileId: String) {
        val current = _uiState.value
        if (fileId in current.deletingIds) return
        if (current.rawFiles.none { it.id == fileId }) return
        _uiState.update {
            it.copy(deletingIds = it.deletingIds + fileId)
        }
        viewModelScope.launch {
            suspendRunCatching {
                repository.deleteFile(fileId)
                NetDiskRepository.notifyFileDeleted(fileId)
            }.onFailure { error -> _toastMessages.trySend(error.message ?: "删除失败") }
            _uiState.update {
                it.copy(deletingIds = it.deletingIds - fileId)
            }
        }
    }

    fun moveFileToClassifiedFolder(fileId: String) {
        val current = _uiState.value
        if (fileId in current.movingIds) return
        val file = current.rawFiles.firstOrNull { it.id == fileId } ?: return
        if (file.isDirectory) return

        _uiState.update {
            it.copy(movingIds = it.movingIds + fileId)
        }
        viewModelScope.launch {
            suspendRunCatching {
                repository.moveFile(
                    fileId = fileId,
                    targetCid = AppSettings.getClassifiedTargetCid(getApplication()),
                )
            }.onSuccess { message ->
                removeFileLocally(fileId)
                _toastMessages.trySend(message.ifBlank { "已移动到分类目录" })
            }.onFailure { error ->
                _toastMessages.trySend(error.message ?: "移动失败。")
            }
            _uiState.update {
                it.copy(movingIds = it.movingIds - fileId)
            }
        }
    }

    private fun loadSavedFilters(): NetDiskUiState {
        val filteredState = NetDiskUiState(
            onlyVideos = prefs.getBoolean(KEY_ONLY_VIDEOS, false),
            favoriteFilter = FavoriteFilterMode.entries.firstOrNull {
                it.name == prefs.getString(KEY_FAVORITE_FILTER, FavoriteFilterMode.All.name)
            } ?: FavoriteFilterMode.All,
            sortOption = NetDiskSortOption.entries.firstOrNull {
                it.queryValue == prefs.getString(KEY_SORT_OPTION, NetDiskSortOption.FileSize.queryValue)
            } ?: NetDiskSortOption.FileSize,
            isAscending = prefs.getBoolean(KEY_IS_ASCENDING, false),
            durationSortOrder = NetDiskDurationSortOrder.entries.firstOrNull {
                it.name == prefs.getString(KEY_DURATION_SORT_ORDER, "")
            },
            limit = prefs.getInt(KEY_PAGE_SIZE, DEFAULT_PAGE_SIZE).takeIf {
                it in PAGE_SIZE_OPTIONS
            } ?: DEFAULT_PAGE_SIZE,
            currentCid = prefs.getString(KEY_CURRENT_CID, "0")?.ifBlank { "0" } ?: "0",
            viewMode = NetDiskViewMode.entries.firstOrNull {
                it.name == prefs.getString(KEY_VIEW_MODE, NetDiskViewMode.List.name)
            } ?: NetDiskViewMode.List,
        )
        // 旧版本只保存了“仅视频”开关，没有保存过类型时按它推断。
        val category = prefs.getString(KEY_CATEGORY, null)?.takeIf { it in NET_DISK_CATEGORIES }
            ?: if (filteredState.onlyVideos) CATEGORY_VIDEO else ""
        return filteredState.copy(category = category, onlyVideos = category == CATEGORY_VIDEO)
    }

    private fun saveFilters() {
        val current = _uiState.value
        prefs.edit()
            .putBoolean(KEY_ONLY_VIDEOS, current.onlyVideos)
            .putString(KEY_CATEGORY, current.category)
            .putString(KEY_FAVORITE_FILTER, current.favoriteFilter.name)
            .putString(KEY_SORT_OPTION, current.sortOption.queryValue)
            .putBoolean(KEY_IS_ASCENDING, current.isAscending)
            .putString(KEY_DURATION_SORT_ORDER, current.durationSortOrder?.name.orEmpty())
            .putInt(KEY_PAGE_SIZE, current.limit)
            .putString(KEY_VIEW_MODE, current.viewMode.name)
            .apply()
    }

    fun previousPage(): Int? {
        val current = _uiState.value
        if (
            current.isLoading ||
            current.isRefreshing ||
            current.isLoadingMore ||
            current.isLoadingAll ||
            !current.hasPreviousPage
        ) {
            return null
        }
        val targetOffset = (current.offset - current.limit).coerceAtLeast(0)
        loadFiles(
            cid = current.currentCid,
            offset = targetOffset,
            isRefreshing = false,
            append = false,
            onlyVideos = current.onlyVideos,
        )
        return (targetOffset / current.limit) + 1
    }

    fun nextPage(): Int? {
        val current = _uiState.value
        if (
            current.isLoading ||
            current.isRefreshing ||
            current.isLoadingMore ||
            current.isLoadingAll ||
            !current.hasNextPage
        ) {
            return null
        }
        val targetOffset = current.offset + current.limit
        loadFiles(
            cid = current.currentCid,
            offset = targetOffset,
            isRefreshing = false,
            append = false,
            onlyVideos = current.onlyVideos,
        )
        return (targetOffset / current.limit) + 1
    }

    fun goToPage(page: Int): Int? {
        val current = _uiState.value
        if (
            current.isLoading ||
            current.isRefreshing ||
            current.isLoadingMore ||
            current.isLoadingAll ||
            page !in 1..current.totalPages
        ) {
            return null
        }
        val targetOffset = ((page - 1) * current.limit).coerceAtLeast(0)
        loadFiles(
            cid = current.currentCid,
            offset = targetOffset,
            isRefreshing = false,
            append = false,
            onlyVideos = current.onlyVideos,
        )
        return page
    }

    fun loadAllFiles() {
        val current = _uiState.value
        if (current.isLoading || current.isRefreshing || current.isLoadingMore || current.isLoadingAll) return
        searchJob?.cancel()
        loadJob?.cancel()
        val generation = ++requestGeneration
        loadJob = viewModelScope.launch {
            val start = _uiState.value
            val pageLimit = LOAD_ALL_PAGE_SIZE
            _uiState.update {
                it.copy(
                    isLoadingAll = true,
                    errorMessage = null,
                    limit = pageLimit,
                    offset = 0,
                    contentResetVersion = it.contentResetVersion + 1,
                )
            }

            suspendRunCatching {
                val allFiles = mutableListOf<NetDiskFile>()
                var nextOffset = 0
                var totalCount = 0
                var responseCid = start.currentCid
                var responsePath = start.path

                do {
                    val response = repository.fetchFiles(
                        NetDiskQuery(
                            cid = start.currentCid,
                            search = start.searchInput.trim(), searchAll = start.searchAll, label = start.labelFilter,
                            star = if (start.favoriteFilter == FavoriteFilterMode.Favorite) "1" else "",
                            type = start.category,
                            limit = pageLimit,
                            offset = nextOffset,
                            asc = if (start.isAscending) 1 else 0,
                            orderBy = start.sortOption.queryValue,
                            showDir = 1,
                        )
                    )
                    if (generation != requestGeneration) return@launch
                    allFiles += response.files
                    totalCount = response.count
                    responseCid = start.currentCid
                    responsePath = response.path
                    nextOffset = response.offset + response.files.size
                } while (allFiles.size < totalCount && nextOffset < totalCount && response.files.isNotEmpty())

                LoadedNetDiskFiles(
                    files = allFiles,
                    count = totalCount,
                    cid = responseCid,
                    path = responsePath,
                )
            }.onSuccess { result ->
                if (generation != requestGeneration) return@launch
                _uiState.update {
                    it.copy(
                        isLoadingAll = false,
                        isLoading = false,
                        isRefreshing = false,
                        isLoadingMore = false,
                        rawFiles = result.files,
                        files = result.files.toDisplayedFiles(it.favoriteFilter, it.durationSortOrder),
                        count = result.count,
                        offset = 0,
                        limit = pageLimit,
                        currentCid = result.cid,
                        path = result.path,
                    )
                }
                prefs.edit()
                    .putInt(KEY_PAGE_SIZE, pageLimit)
                    .putString(KEY_CURRENT_CID, result.cid)
                    .apply()
            }.onFailure { error ->
                if (generation != requestGeneration) return@launch
                _uiState.update {
                    it.copy(
                        isLoadingAll = false,
                        isLoading = false,
                        isRefreshing = false,
                        isLoadingMore = false,
                        errorMessage = error.message ?: LOAD_ERROR,
                    )
                }
            }
        }
    }

    private fun reloadFromFirstPage(onlyVideos: Boolean) {
        loadFiles(
            cid = _uiState.value.currentCid,
            offset = 0,
            isRefreshing = false,
            append = false,
            onlyVideos = onlyVideos,
        )
    }

    private fun loadFiles(
        cid: String,
        offset: Int,
        isRefreshing: Boolean,
        append: Boolean,
        onlyVideos: Boolean,
    ) {
        hasInitialized = true
        loadedCookieVersion = CookieStore.changes.value
        searchJob?.cancel()
        searchJob = null
        loadJob?.cancel()
        val generation = ++requestGeneration
        loadJob = viewModelScope.launch {
            val current = _uiState.value
            _uiState.update {
                it.copy(
                    isLoading = !isRefreshing && !append,
                    isRefreshing = isRefreshing,
                    isLoadingMore = append,
                    rawFiles = if (!append && !isRefreshing) emptyList() else it.rawFiles,
                    files = if (!append && !isRefreshing) emptyList() else it.files,
                    isLoadingAll = false,
                    errorMessage = null,
                    currentCid = if (append) it.currentCid else cid,
                    offset = if (append) it.offset else offset,
                    contentResetVersion = if (append) it.contentResetVersion else it.contentResetVersion + 1,
                )
            }

            suspendRunCatching {
                repository.fetchFiles(
                    NetDiskQuery(
                        cid = cid,
                        search = current.searchInput.trim(), searchAll = current.searchAll, label = current.labelFilter,
                        star = if (current.favoriteFilter == FavoriteFilterMode.Favorite) "1" else "",
                        type = current.category,
                        limit = current.limit,
                        offset = offset,
                        asc = if (current.isAscending) 1 else 0,
                        orderBy = current.sortOption.queryValue,
                        showDir = 1,
                    )
                )
            }.onSuccess { response ->
                if (generation != requestGeneration) return@launch
                _uiState.update {
                    val rawFiles = (if (append) it.rawFiles + response.files else response.files).distinctBy { file -> file.id }
                    it.copy(
                        isLoading = false,
                        isRefreshing = false,
                        isLoadingMore = false,
                        errorMessage = null,
                        rawFiles = rawFiles,
                        files = rawFiles.toDisplayedFiles(it.favoriteFilter, it.durationSortOrder),
                        count = response.count,
                        offset = if (append) it.offset else response.offset,
                        limit = response.limit,
                        currentCid = cid,
                        path = response.path,
                    )
                }
                if (!append) {
                    prefs.edit()
                        .putString(KEY_CURRENT_CID, cid)
                        .apply()
                }
            }.onFailure { error ->
                if (generation != requestGeneration) return@launch
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isRefreshing = false,
                        isLoadingMore = false,
                        errorMessage = error.message ?: LOAD_ERROR,
                    )
                }
            }
        }
    }

    private companion object {
        const val PREFS_NAME = "netdisk_prefs"
        const val KEY_ONLY_VIDEOS = "only_videos"
        const val KEY_CATEGORY = "category"
        const val KEY_FAVORITE_FILTER = "favorite_filter"
        const val KEY_SORT_OPTION = "sort_option"
        const val KEY_IS_ASCENDING = "is_ascending"
        const val KEY_DURATION_SORT_ORDER = "duration_sort_order"
        const val KEY_PAGE_SIZE = "page_size"
        const val KEY_CURRENT_CID = "current_cid"
        const val KEY_VIEW_MODE = "view_mode"
        const val DEFAULT_PAGE_SIZE = 50
        const val LOAD_ALL_PAGE_SIZE = 1150
        val PAGE_SIZE_OPTIONS = setOf(20, 50, 100, 1150)
    }
}

private data class LoadedNetDiskFiles(
    val files: List<NetDiskFile>,
    val count: Int,
    val cid: String,
    val path: List<NetDiskPathNode>,
)

private fun List<NetDiskFile>.toDisplayedFiles(
    filter: FavoriteFilterMode,
    durationSortOrder: NetDiskDurationSortOrder?,
): List<NetDiskFile> {
    val filtered = when (filter) {
        FavoriteFilterMode.All -> this
        FavoriteFilterMode.Favorite -> filter { it.isStarred }
        FavoriteFilterMode.Unfavorite -> filterNot { it.isStarred }
    }
    return when (durationSortOrder) {
        NetDiskDurationSortOrder.Asc -> filtered.sortedWith(
            compareBy<NetDiskFile> { it.durationSeconds == null }
                .thenBy { it.durationSeconds ?: Long.MAX_VALUE }
        )
        NetDiskDurationSortOrder.Desc -> filtered.sortedWith(
            compareBy<NetDiskFile> { it.durationSeconds == null }
                .thenByDescending { it.durationSeconds ?: Long.MIN_VALUE }
        )
        null -> filtered
    }
}
