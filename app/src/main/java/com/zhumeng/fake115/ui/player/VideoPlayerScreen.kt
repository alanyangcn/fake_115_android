package com.zhumeng.fake115.ui.player

import android.content.Context
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.media.AudioManager
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.zhumeng.fake115.data.AppSettings
import com.zhumeng.fake115.data.suspendRunCatching
import com.zhumeng.fake115.ui.common.DeleteConfirmDialog
import com.zhumeng.fake115.ui.theme.Palette
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

data class PlayerPlaylistItem(
    val itemId: String,
    val title: String,
    val deleteLabel: String,
    val pc: String,
    val isFavorite: Boolean,
)

@Composable
fun VideoPlayerScreen(
    itemId: String,
    title: String,
    deleteLabel: String = "",
    initialUrl: String,
    pc: String = "",
    initialFavorite: Boolean = false,
    requestHeaders: Map<String, String> = emptyMap(),
    resolveUrl: (suspend (String) -> String)? = null,
    updateFavorite: (suspend (String, Boolean) -> Boolean)? = null,
    deleteVideo: (suspend (String) -> String)? = null,
    classifyVideo: (suspend (String) -> String)? = null,
    autoPlayNextAfterFavorite: Boolean = false,
    playlist: List<PlayerPlaylistItem> = emptyList(),
    currentPlaylistIndex: Int = -1,
    onPlaylistItemSelected: (Int) -> Unit = {},
    onPlaybackEnded: () -> Unit = {},
    onBack: () -> Unit,
    onDeleteCompleted: () -> Unit = onBack,
) {
    val context = LocalContext.current
    var resolvedUrl by rememberSaveable(itemId, pc) { mutableStateOf(initialUrl) }
    var isResolving by rememberSaveable(itemId, pc) { mutableStateOf(initialUrl.isBlank() && pc.isNotBlank()) }
    var errorMessage by rememberSaveable(itemId, pc) { mutableStateOf<String?>(null) }
    var reResolveNonce by remember(itemId, pc) { mutableIntStateOf(0) }
    var reResolveCount by remember(itemId, pc) { mutableIntStateOf(0) }
    var pendingResumePositionMs by remember(itemId, pc) { mutableLongStateOf(0L) }
    var isFavorite by rememberSaveable(itemId) { mutableStateOf(initialFavorite) }
    var isFavoriteUpdating by remember { mutableStateOf(false) }
    var isDeleting by remember { mutableStateOf(false) }
    var isClassifying by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val currentItemId by rememberUpdatedState(itemId)
    val exoPlayer = rememberManagedExoPlayer(
        url = resolvedUrl,
        requestHeaders = requestHeaders,
        reloadNonce = reResolveNonce,
        pendingResumePositionMs = pendingResumePositionMs,
        onResumePositionConsumed = { pendingResumePositionMs = 0L },
    )
    val activity = context.findActivity()

    LaunchedEffect(itemId) {
        isDeleting = false
        isClassifying = false
        isFavoriteUpdating = false
        errorMessage = null
    }

    DisposableEffect(activity) {
        val window = activity?.window
        if (window != null) {
            val controller = WindowInsetsControllerCompat(window, window.decorView)
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.navigationBars())
        }
        onDispose {
            if (window != null) {
                WindowInsetsControllerCompat(window, window.decorView)
                    .show(WindowInsetsCompat.Type.navigationBars())
            }
        }
    }

    LaunchedEffect(itemId, initialUrl, pc, reResolveNonce) {
        if (reResolveNonce == 0 && initialUrl.isNotBlank()) {
            resolvedUrl = initialUrl
            isResolving = false
            errorMessage = null
            return@LaunchedEffect
        }
        if (pc.isBlank() || resolveUrl == null) return@LaunchedEffect

        isResolving = true
        errorMessage = null
        suspendRunCatching { resolveUrl(pc) }
            .onSuccess { url ->
                resolvedUrl = url
                isResolving = false
            }
            .onFailure { error ->
                resolvedUrl = ""
                isResolving = false
                errorMessage = error.message?.takeIf { it.isNotBlank() } ?: "播放地址解析失败，请重试。"
            }
    }

    val handleRequestReResolve: (() -> Boolean)? = if (pc.isNotBlank() && resolveUrl != null) {
        {
            if (isResolving) {
                true
            } else if (reResolveCount < MAX_AUTO_RE_RESOLVE_COUNT) {
                val currentPos = exoPlayer?.currentPosition ?: 0L
                if (currentPos > 0L) {
                    pendingResumePositionMs = currentPos
                }
                reResolveCount += 1
                reResolveNonce += 1
                true
            } else {
                false
            }
        }
    } else {
        null
    }

    val handleManualRetry: () -> Unit = {
        errorMessage = null
        val currentPos = exoPlayer?.currentPosition ?: 0L
        if (currentPos > 0L) {
            pendingResumePositionMs = currentPos
        }
        if (pc.isNotBlank() && resolveUrl != null) {
            reResolveCount = 0
            reResolveNonce += 1
        } else if (exoPlayer != null) {
            exoPlayer.prepare()
            exoPlayer.play()
        }
    }

    val handleToggleFavorite: () -> Unit = {
        if (updateFavorite != null && itemId.isNotBlank() && !isFavoriteUpdating) {
            val targetItemId = itemId
            val nextFavorite = !isFavorite
            scope.launch {
                isFavoriteUpdating = true
                suspendRunCatching { updateFavorite(targetItemId, nextFavorite) }
                    .onSuccess { favorite ->
                        if (targetItemId == currentItemId) {
                            isFavorite = favorite
                            if (
                                autoPlayNextAfterFavorite &&
                                currentPlaylistIndex in playlist.indices &&
                                currentPlaylistIndex < playlist.lastIndex
                            ) {
                                onPlaylistItemSelected(currentPlaylistIndex + 1)
                            }
                        }
                    }
                    .onFailure { error ->
                        if (targetItemId == currentItemId) {
                            errorMessage = error.message?.takeIf { it.isNotBlank() } ?: "更新收藏状态失败，请重试。"
                        }
                    }
                if (targetItemId == currentItemId) {
                    isFavoriteUpdating = false
                }
            }
        }
    }

    fun favoritePlaylistItemAndPlayNext(index: Int) {
        val item = playlist.getOrNull(index) ?: return
        if (updateFavorite == null || item.itemId.isBlank()) return
        scope.launch {
            suspendRunCatching { updateFavorite(item.itemId, !item.isFavorite) }
                .onSuccess { favorite ->
                    if (item.itemId == currentItemId) {
                        isFavorite = favorite
                    }
                    if (autoPlayNextAfterFavorite && index < playlist.lastIndex) {
                        onPlaylistItemSelected(index + 1)
                    }
                }
                .onFailure { error ->
                    errorMessage = error.message?.takeIf { it.isNotBlank() } ?: "更新收藏状态失败，请重试。"
                }
        }
    }

    val handleDelete: () -> Unit = {
        if (deleteVideo != null && itemId.isNotBlank() && !isDeleting) {
            val targetItemId = itemId
            scope.launch {
                isDeleting = true
                suspendRunCatching { deleteVideo(targetItemId) }
                    .onSuccess {
                        if (targetItemId == currentItemId) {
                            isDeleting = false
                            onDeleteCompleted()
                        }
                    }
                    .onFailure { error ->
                        if (targetItemId == currentItemId) {
                            errorMessage = error.message?.takeIf { it.isNotBlank() } ?: "删除视频失败，请重试。"
                            isDeleting = false
                        }
                    }
            }
        }
    }

    val handleClassify: () -> Unit = {
        if (classifyVideo != null && itemId.isNotBlank() && !isClassifying) {
            val targetItemId = itemId
            scope.launch {
                isClassifying = true
                suspendRunCatching { classifyVideo(targetItemId) }
                    .onSuccess {
                        if (targetItemId == currentItemId) {
                            isClassifying = false
                            onDeleteCompleted()
                        }
                    }
                    .onFailure { error ->
                        if (targetItemId == currentItemId) {
                            errorMessage = error.message?.takeIf { it.isNotBlank() } ?: "分类移动失败，请重试。"
                            isClassifying = false
                        }
                    }
            }
        }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = Color.Black
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            when {
                exoPlayer != null -> {
                    EmbeddedVideoPlayer(
                        exoPlayer = exoPlayer,
                        modifier = Modifier.fillMaxSize(),
                        isFullScreen = true,
                        onToggleFullScreen = {},
                        isFavorite = isFavorite,
                        favoriteEnabled = !isFavoriteUpdating && updateFavorite != null && itemId.isNotBlank(),
                        deleteEnabled = !isDeleting && deleteVideo != null && itemId.isNotBlank(),
                        classifyEnabled = !isClassifying && classifyVideo != null && itemId.isNotBlank(),
                        deleteInProgress = isDeleting,
                        onToggleFavorite = handleToggleFavorite,
                        onDelete = handleDelete,
                        onClassify = handleClassify,
                        playlist = playlist,
                        currentPlaylistIndex = currentPlaylistIndex,
                        onPlaylistItemSelected = onPlaylistItemSelected,
                        onPlaylistFavoriteSelected = ::favoritePlaylistItemAndPlayNext,
                        onPlaybackEnded = onPlaybackEnded,
                        onRequestReResolve = handleRequestReResolve,
                        onPlaybackReady = {
                            reResolveCount = 0
                            errorMessage = null
                        },
                        onPlaybackError = { message ->
                            errorMessage = message
                        },
                        deleteLabel = deleteLabel,
                        title = title.ifBlank { "Video" },
                        onBack = onBack,
                        progressKey = itemId.ifBlank { pc.ifBlank { resolvedUrl } },
                        showTopChrome = true,
                        showFullScreenButton = false,
                        forceFullScreen = true,
                    )
                }

                else -> {
                    PlayerUnavailableShell(
                        title = title.ifBlank { "Video" },
                        isFavorite = isFavorite,
                        favoriteEnabled = !isFavoriteUpdating && updateFavorite != null && itemId.isNotBlank(),
                        deleteEnabled = !isDeleting && deleteVideo != null && itemId.isNotBlank(),
                        classifyEnabled = !isClassifying && classifyVideo != null && itemId.isNotBlank(),
                        deleteInProgress = isDeleting,
                        onToggleFavorite = handleToggleFavorite,
                        onDelete = handleDelete,
                        onClassify = handleClassify,
                        playlist = playlist,
                        currentPlaylistIndex = currentPlaylistIndex,
                        onPlaylistItemSelected = onPlaylistItemSelected,
                        onPlaylistFavoriteSelected = ::favoritePlaylistItemAndPlayNext,
                        deleteLabel = deleteLabel,
                        onBack = onBack,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }

            if (isResolving) {
                Box(
                    modifier = Modifier.align(Alignment.Center),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
            }

            errorMessage?.let { message ->
                PlaybackErrorMessage(
                    message = message,
                    onRetry = if (!isResolving && ((pc.isNotBlank() && resolveUrl != null) || exoPlayer != null)) {
                        handleManualRetry
                    } else {
                        null
                    },
                    modifier = Modifier.align(Alignment.Center),
                )
            }
        }
    }
}

@Composable
fun EmbeddedVideoPlayer(
    exoPlayer: ExoPlayer,
    modifier: Modifier = Modifier,
    isFullScreen: Boolean,
    onToggleFullScreen: () -> Unit,
    isFavorite: Boolean = false,
    favoriteEnabled: Boolean = false,
    deleteEnabled: Boolean = false,
    classifyEnabled: Boolean = false,
    deleteInProgress: Boolean = false,
    onToggleFavorite: () -> Unit = {},
    onDelete: () -> Unit = {},
    onClassify: () -> Unit = {},
    playlist: List<PlayerPlaylistItem> = emptyList(),
    currentPlaylistIndex: Int = -1,
    onPlaylistItemSelected: (Int) -> Unit = {},
    onPlaylistFavoriteSelected: (Int) -> Unit = {},
    onPlaybackEnded: () -> Unit = {},
    onRequestReResolve: (() -> Boolean)? = null,
    onPlaybackReady: () -> Unit = {},
    onPlaybackError: ((String) -> Unit)? = null,
    title: String = "",
    deleteLabel: String = "",
    onBack: () -> Unit = {},
    progressKey: String = "",
    showTopChrome: Boolean = false,
    showFullScreenButton: Boolean = true,
    forceFullScreen: Boolean = false,
) {
    if (isFullScreen || forceFullScreen) {
        if (!forceFullScreen) {
            BackHandler(onBack = onToggleFullScreen)
        }
        if (forceFullScreen) {
            Surface(modifier = modifier.fillMaxSize(), color = Color.Black) {
                PlayerContainer(
                    exoPlayer = exoPlayer,
                    isFavorite = isFavorite,
                    favoriteEnabled = favoriteEnabled,
                    deleteEnabled = deleteEnabled,
                    classifyEnabled = classifyEnabled,
                    deleteInProgress = deleteInProgress,
                    onToggleFavorite = onToggleFavorite,
                    onDelete = onDelete,
                    onClassify = onClassify,
                    playlist = playlist,
                    currentPlaylistIndex = currentPlaylistIndex,
                    onPlaylistItemSelected = onPlaylistItemSelected,
                    onPlaylistFavoriteSelected = onPlaylistFavoriteSelected,
                    onPlaybackEnded = onPlaybackEnded,
                    onRequestReResolve = onRequestReResolve,
                    onPlaybackReady = onPlaybackReady,
                    onPlaybackError = onPlaybackError,
                    title = title,
                    deleteLabel = deleteLabel,
                    onBack = onBack,
                    progressKey = progressKey,
                    showTopChrome = showTopChrome,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        } else {
            Dialog(
                onDismissRequest = onToggleFullScreen,
                properties = DialogProperties(
                    usePlatformDefaultWidth = false,
                    decorFitsSystemWindows = false
                )
            ) {
                Surface(modifier = Modifier.fillMaxSize(), color = Color.Black) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        PlayerContainer(
                            exoPlayer = exoPlayer,
                            isFavorite = isFavorite,
                            favoriteEnabled = favoriteEnabled,
                            deleteEnabled = deleteEnabled,
                            classifyEnabled = classifyEnabled,
                            deleteInProgress = deleteInProgress,
                            onToggleFavorite = onToggleFavorite,
                            onDelete = onDelete,
                            onClassify = onClassify,
                            playlist = playlist,
                            currentPlaylistIndex = currentPlaylistIndex,
                            onPlaylistItemSelected = onPlaylistItemSelected,
                            onPlaylistFavoriteSelected = onPlaylistFavoriteSelected,
                            onPlaybackEnded = onPlaybackEnded,
                            onRequestReResolve = onRequestReResolve,
                            onPlaybackReady = onPlaybackReady,
                            onPlaybackError = onPlaybackError,
                            title = title,
                            deleteLabel = deleteLabel,
                            onBack = onBack,
                            progressKey = progressKey,
                            showTopChrome = showTopChrome,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
        }
    } else {
        Card(
            modifier = modifier,
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = Color.Black),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .background(Color.Black)
            ) {
                PlayerContainer(
                    exoPlayer = exoPlayer,
                    isFavorite = isFavorite,
                    favoriteEnabled = favoriteEnabled,
                    deleteEnabled = deleteEnabled,
                    classifyEnabled = classifyEnabled,
                    deleteInProgress = deleteInProgress,
                    onToggleFavorite = onToggleFavorite,
                    onDelete = onDelete,
                    onClassify = onClassify,
                    playlist = playlist,
                    currentPlaylistIndex = currentPlaylistIndex,
                    onPlaylistItemSelected = onPlaylistItemSelected,
                    onPlaylistFavoriteSelected = onPlaylistFavoriteSelected,
                    onPlaybackEnded = onPlaybackEnded,
                    onRequestReResolve = onRequestReResolve,
                    onPlaybackReady = onPlaybackReady,
                    onPlaybackError = onPlaybackError,
                    title = title,
                    deleteLabel = deleteLabel,
                    onBack = onBack,
                    progressKey = progressKey,
                    showTopChrome = showTopChrome,
                    modifier = Modifier.matchParentSize()
                )

                if (showFullScreenButton) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(onClick = onToggleFullScreen) {
                            Text("Full Screen")
                        }
                    }
                }
            }
        }
    }
}

private class ManagedExoPlayerHolder(
    val exoPlayer: ExoPlayer,
    val httpDataSourceFactory: DefaultHttpDataSource.Factory,
)

@OptIn(UnstableApi::class)
@Composable
fun rememberManagedExoPlayer(
    url: String,
    requestHeaders: Map<String, String>,
    reloadNonce: Int = 0,
    pendingResumePositionMs: Long = 0L,
    onResumePositionConsumed: () -> Unit = {},
): ExoPlayer? {
    val appContext = LocalContext.current.applicationContext
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentOnResumePositionConsumed by rememberUpdatedState(onResumePositionConsumed)
    val holder = remember(appContext) {
        val httpDataSourceFactory = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setDefaultRequestProperties(requestHeaders)
        val dataSourceFactory = DefaultDataSource.Factory(appContext, httpDataSourceFactory)
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()
        val player = ExoPlayer.Builder(appContext)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .build()
            .apply {
                repeatMode = Player.REPEAT_MODE_OFF
            }
        ManagedExoPlayerHolder(player, httpDataSourceFactory)
    }

    LaunchedEffect(holder, url, requestHeaders, reloadNonce) {
        holder.httpDataSourceFactory.setDefaultRequestProperties(requestHeaders)
        if (url.isBlank()) {
            holder.exoPlayer.stop()
            holder.exoPlayer.clearMediaItems()
        } else {
            val resumePos = pendingResumePositionMs
            if (resumePos > 0L) {
                holder.exoPlayer.setMediaItem(MediaItem.fromUri(url), resumePos)
                currentOnResumePositionConsumed()
            } else {
                holder.exoPlayer.setMediaItem(MediaItem.fromUri(url))
            }
            holder.exoPlayer.playWhenReady = true
            holder.exoPlayer.prepare()
        }
    }

    DisposableEffect(lifecycleOwner, holder) {
        val player = holder.exoPlayer
        var wasPlayingBeforeBackground = false
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> {
                    wasPlayingBeforeBackground = player.isPlaying || player.playWhenReady
                    player.pause()
                }
                Lifecycle.Event.ON_START -> {
                    if (wasPlayingBeforeBackground && player.mediaItemCount > 0) {
                        player.play()
                    }
                    wasPlayingBeforeBackground = false
                }
                else -> Unit
            }
        }

        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            player.release()
        }
    }

    return if (url.isBlank()) null else holder.exoPlayer
}

@Composable
private fun PlayerContainer(
    exoPlayer: ExoPlayer,
    isFavorite: Boolean,
    favoriteEnabled: Boolean,
    deleteEnabled: Boolean,
    classifyEnabled: Boolean,
    deleteInProgress: Boolean,
    onToggleFavorite: () -> Unit,
    onDelete: () -> Unit,
    onClassify: () -> Unit,
    playlist: List<PlayerPlaylistItem>,
    currentPlaylistIndex: Int,
    onPlaylistItemSelected: (Int) -> Unit,
    onPlaylistFavoriteSelected: (Int) -> Unit,
    onPlaybackEnded: () -> Unit,
    onRequestReResolve: (() -> Boolean)?,
    onPlaybackReady: () -> Unit,
    onPlaybackError: ((String) -> Unit)?,
    title: String,
    deleteLabel: String,
    onBack: () -> Unit,
    progressKey: String,
    showTopChrome: Boolean,
    modifier: Modifier = Modifier,
) {
    val configuration = LocalConfiguration.current
    val context = LocalContext.current
    val quickManagementEnabled by AppSettings.quickManagementEnabledFlow(context).collectAsState()
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val activity = context.findActivity()
    val audioManager = remember(context) {
        context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    }
    val currentOnPlaybackEnded by rememberUpdatedState(onPlaybackEnded)
    val currentOnRequestReResolve by rememberUpdatedState(onRequestReResolve)
    val currentOnPlaybackReady by rememberUpdatedState(onPlaybackReady)
    val currentOnPlaybackError by rememberUpdatedState(onPlaybackError)
    var positionMs by remember(exoPlayer, progressKey) { mutableLongStateOf(0L) }
    var durationMs by remember(exoPlayer, progressKey) { mutableLongStateOf(0L) }
    var isPlaying by remember(exoPlayer) { mutableStateOf(exoPlayer.isPlaying) }
    var isSeeking by remember(exoPlayer, progressKey) { mutableStateOf(false) }
    var sliderPositionMs by remember(exoPlayer, progressKey) { mutableFloatStateOf(0f) }
    var playbackSpeed by remember(exoPlayer) { mutableFloatStateOf(exoPlayer.playbackParameters.speed) }
    var resizeMode by rememberSaveable { mutableStateOf(VideoResizeMode.Fit) }
    var controlsVisible by rememberSaveable { mutableStateOf(true) }
    var controlsAutoHideNonce by remember { mutableLongStateOf(0L) }
    var isControlsLocked by rememberSaveable { mutableStateOf(false) }
    var showDeleteDialog by remember(exoPlayer, progressKey) { mutableStateOf(false) }
    var showPlaylistDialog by remember { mutableStateOf(false) }
    var isFastModeActive by remember(exoPlayer, progressKey) { mutableStateOf(false) }
    var isRetryingPlayback by remember(exoPlayer, progressKey) { mutableStateOf(false) }
    var retryAttempt by remember(exoPlayer, progressKey) { mutableIntStateOf(0) }
    var localErrorMessage by remember(exoPlayer, progressKey) { mutableStateOf<String?>(null) }
    var previousControlsVisible by remember { mutableStateOf(true) }
    var skipNextTap by remember { mutableStateOf(false) }
    var showSeekPreview by remember(exoPlayer, progressKey) { mutableStateOf(false) }
    var seekPreviewTargetMs by remember(exoPlayer, progressKey) { mutableLongStateOf(0L) }
    var seekGestureStartPositionMs by remember(exoPlayer, progressKey) { mutableLongStateOf(0L) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    var showBrightnessIndicator by remember { mutableStateOf(false) }
    var brightnessIndicatorJob by remember { mutableStateOf<Job?>(null) }
    var showVolumeIndicator by remember { mutableStateOf(false) }
    var volumeIndicatorJob by remember { mutableStateOf<Job?>(null) }
    var brightnessLevel by remember {
        mutableFloatStateOf(activity?.window?.attributes?.screenBrightness?.takeIf { it >= 0f } ?: 0.5f)
    }
    var volumeLevel by remember {
        mutableFloatStateOf(audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat())
    }
    var batteryLevel by remember { mutableIntStateOf(readBatteryLevel(context)) }
    var currentTime by remember { mutableStateOf(currentTimeText()) }
    val progressPrefs = remember(context) {
        context.getSharedPreferences(PLAYER_PROGRESS_PREFS, Context.MODE_PRIVATE)
    }
    var lastPersistedPositionMs by remember(progressKey) { mutableLongStateOf(-1L) }
    val markControlsInteraction: () -> Unit = {
        controlsAutoHideNonce += 1L
    }
    val savePlaybackProgress: (Boolean) -> Unit = { force ->
        val duration = exoPlayer.duration
        val position = exoPlayer.currentPosition.coerceAtLeast(0L)
        if (progressKey.isNotBlank() && duration > RESUME_MIN_DURATION_MS) {
            if (position < RESUME_MIN_POSITION_MS || duration - position < RESUME_END_CLEAR_WINDOW_MS) {
                if (force || lastPersistedPositionMs != 0L) {
                    PlaybackProgressStore.clear(progressPrefs, progressKey)
                    lastPersistedPositionMs = 0L
                }
            } else if (force || kotlin.math.abs(position - lastPersistedPositionMs) >= 1_000L) {
                PlaybackProgressStore.save(progressPrefs, progressKey, position)
                lastPersistedPositionMs = position
            }
        }
    }

    LaunchedEffect(controlsVisible) {
        if (!controlsVisible) return@LaunchedEffect
        while (true) {
            currentTime = currentTimeText()
            batteryLevel = readBatteryLevel(context)
            delay(CLOCK_POLL_INTERVAL_MS)
        }
    }

    LaunchedEffect(exoPlayer, progressKey) {
        val savedPosition = PlaybackProgressStore.read(progressPrefs, progressKey)
        if (savedPosition >= RESUME_MIN_POSITION_MS) {
            exoPlayer.seekTo(savedPosition)
            positionMs = savedPosition
            lastPersistedPositionMs = savedPosition
        } else if (progressKey.isNotBlank()) {
            exoPlayer.seekTo(0L)
            positionMs = 0L
            lastPersistedPositionMs = 0L
        }
    }

    DisposableEffect(exoPlayer, progressKey) {
        var retryJob: Job? = null
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
                if (!playing) {
                    savePlaybackProgress(true)
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                durationMs = exoPlayer.duration.coerceAtLeast(0L)
                if (!isSeeking) {
                    positionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
                }
                if (playbackState == Player.STATE_READY) {
                    isRetryingPlayback = false
                    retryAttempt = 0
                    localErrorMessage = null
                    currentOnPlaybackReady()
                } else if (playbackState == Player.STATE_ENDED) {
                    PlaybackProgressStore.clear(progressPrefs, progressKey)
                    lastPersistedPositionMs = 0L
                    currentOnPlaybackEnded()
                }
            }

            override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
                playbackSpeed = playbackParameters.speed
            }

            override fun onPlayerError(error: PlaybackException) {
                retryJob?.cancel()
                if (isLikelyExpiredSignatureError(error) || retryAttempt >= PLAYBACK_RETRY_LIMIT) {
                    isRetryingPlayback = false
                    val reResolving = currentOnRequestReResolve?.invoke() == true
                    if (!reResolving) {
                        val message = formatPlaybackErrorMessage(error)
                        if (currentOnPlaybackError != null) {
                            currentOnPlaybackError?.invoke(message)
                        } else {
                            localErrorMessage = message
                        }
                    }
                    return
                }

                retryAttempt += 1
                isRetryingPlayback = true
                val delayMs = PLAYBACK_RETRY_DELAY_MS * retryAttempt
                retryJob = scope.launch {
                    delay(delayMs)
                    exoPlayer.prepare()
                    exoPlayer.play()
                }
            }
        }

        exoPlayer.addListener(listener)
        durationMs = exoPlayer.duration.coerceAtLeast(0L)
        positionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
        isPlaying = exoPlayer.isPlaying
        playbackSpeed = exoPlayer.playbackParameters.speed
        onDispose {
            retryJob?.cancel()
            savePlaybackProgress(true)
            exoPlayer.removeListener(listener)
        }
    }

    LaunchedEffect(exoPlayer, progressKey) {
        while (true) {
            delay(PROGRESS_SAVE_INTERVAL_MS)
            if (exoPlayer.isPlaying) {
                savePlaybackProgress(false)
            }
        }
    }

    LaunchedEffect(exoPlayer, isSeeking) {
        while (true) {
            if (!isSeeking) {
                positionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
                durationMs = exoPlayer.duration.coerceAtLeast(0L)
                isPlaying = exoPlayer.isPlaying
                playbackSpeed = exoPlayer.playbackParameters.speed
            }
            delay(500)
        }
    }

    DisposableEffect(activity, isPlaying) {
        val window = activity?.window
        if (window != null && isPlaying) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    LaunchedEffect(
        controlsVisible,
        controlsAutoHideNonce,
        isFastModeActive,
        isSeeking,
        showDeleteDialog,
        showSeekPreview,
    ) {
        if (
            controlsVisible &&
            !isFastModeActive &&
            !isSeeking &&
            !showDeleteDialog &&
            !showSeekPreview
        ) {
            delay(5_000L)
            controlsVisible = false
        }
    }

    Box(
        modifier = modifier
            .onSizeChanged { containerSize = it }
            .pointerInput(exoPlayer, containerSize, isControlsLocked) {
                detectTapGestures(
                    onPress = {
                        if (isControlsLocked || containerSize.width <= 0) {
                            return@detectTapGestures
                        }

                        val speedBeforeFastMode = playbackSpeed
                        val controlsBeforeFastMode = controlsVisible
                        var enteredFastMode = false

                        try {
                            coroutineScope {
                                val activationJob = launch {
                                    delay(280L)
                                    enteredFastMode = true
                                    skipNextTap = true
                                    previousControlsVisible = controlsBeforeFastMode
                                    controlsVisible = false
                                    markControlsInteraction()
                                    isFastModeActive = true
                                    exoPlayer.setPlaybackParameters(PlaybackParameters(3f))
                                    playbackSpeed = 3f
                                }

                                tryAwaitRelease()
                                activationJob.cancel()
                            }
                        } finally {
                            if (enteredFastMode) {
                                exoPlayer.setPlaybackParameters(PlaybackParameters(speedBeforeFastMode))
                                playbackSpeed = speedBeforeFastMode
                                isFastModeActive = false
                                controlsVisible = previousControlsVisible
                                markControlsInteraction()
                            }
                        }
                    },
                    onTap = { _ ->
                        if (isControlsLocked) {
                            controlsVisible = true
                            markControlsInteraction()
                            return@detectTapGestures
                        }
                        if (skipNextTap) {
                            skipNextTap = false
                            return@detectTapGestures
                        }
                        controlsVisible = !controlsVisible
                        markControlsInteraction()
                    },
                    onDoubleTap = { _ ->
                        if (isControlsLocked) return@detectTapGestures
                        markControlsInteraction()
                        if (exoPlayer.isPlaying) {
                            exoPlayer.pause()
                        } else {
                            exoPlayer.play()
                        }
                    }
                )
            }
            .pointerInput(audioManager, exoPlayer, isControlsLocked) {
                var initialTouchX = 0f
                var accumulatedX = 0f
                var accumulatedY = 0f
                var lockedTarget: PlayerGestureTarget? = null

                detectDragGestures(
                    onDragStart = { offset ->
                        if (!isControlsLocked) {
                            initialTouchX = offset.x
                            accumulatedX = 0f
                            accumulatedY = 0f
                            lockedTarget = null
                            seekGestureStartPositionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
                            volumeLevel = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat()
                            activity?.window?.attributes?.screenBrightness
                                ?.takeIf { it in 0f..1f }
                                ?.let { brightnessLevel = it }
                            markControlsInteraction()
                        }
                    },
                    onDrag = { change, dragAmount ->
                        if (isControlsLocked) return@detectDragGestures
                        if (size.height <= 0 || size.width <= 0) return@detectDragGestures

                        accumulatedX += dragAmount.x
                        accumulatedY += dragAmount.y

                        if (lockedTarget == null) {
                            val absX = kotlin.math.abs(accumulatedX)
                            val absY = kotlin.math.abs(accumulatedY)

                            if (maxOf(absX, absY) < 12f) {
                                return@detectDragGestures
                            }

                            if (absX > absY) {
                                lockedTarget = PlayerGestureTarget.Seek
                                controlsVisible = false
                            } else {
                                lockedTarget = if (initialTouchX <= size.width / 2f) {
                                    PlayerGestureTarget.Brightness
                                } else {
                                    PlayerGestureTarget.Volume
                                }
                            }
                        }

                        change.consume()
                        val dragRatio = (-dragAmount.y / size.height.toFloat()).coerceIn(-1f, 1f)
                        when (lockedTarget) {
                            PlayerGestureTarget.Seek -> {
                                val safeDuration = exoPlayer.duration.takeIf { it > 0 } ?: return@detectDragGestures
                                val maxSeekMs = minOf(safeDuration / 2L, 10 * 60 * 1000L).coerceAtLeast(30_000L)
                                val deltaMs = (accumulatedX / size.width.toFloat() * maxSeekMs).toLong()
                                seekPreviewTargetMs = (seekGestureStartPositionMs + deltaMs)
                                    .coerceIn(0L, safeDuration)
                                showSeekPreview = true
                            }

                            PlayerGestureTarget.Brightness -> {
                                brightnessLevel = (brightnessLevel + dragRatio).coerceIn(0.05f, 1f)
                                activity?.window?.attributes = activity?.window?.attributes?.apply {
                                    screenBrightness = brightnessLevel
                                }
                                showBrightnessIndicator = true
                                brightnessIndicatorJob?.cancel()
                                brightnessIndicatorJob = scope.launch {
                                    delay(900L)
                                    showBrightnessIndicator = false
                                }
                            }

                            PlayerGestureTarget.Volume -> {
                                val maxVolume = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                                val nextVolume = (
                                    volumeLevel + dragRatio * maxVolume * 2f
                                ).coerceIn(0f, maxVolume.toFloat())
                                volumeLevel = nextVolume
                                audioManager.setStreamVolume(
                                    AudioManager.STREAM_MUSIC,
                                    kotlin.math.round(nextVolume).toInt().coerceIn(0, maxVolume),
                                    0
                                )
                                showVolumeIndicator = true
                                volumeIndicatorJob?.cancel()
                                volumeIndicatorJob = scope.launch {
                                    delay(900L)
                                    showVolumeIndicator = false
                                }
                            }

                            null -> Unit
                        }
                    },
                    onDragEnd = {
                        if (lockedTarget == PlayerGestureTarget.Seek && showSeekPreview) {
                            exoPlayer.seekTo(seekPreviewTargetMs)
                            positionMs = seekPreviewTargetMs
                            showSeekPreview = false
                            controlsVisible = true
                            markControlsInteraction()
                        }
                        initialTouchX = 0f
                        accumulatedX = 0f
                        accumulatedY = 0f
                        lockedTarget = null
                    },
                    onDragCancel = {
                        showSeekPreview = false
                        initialTouchX = 0f
                        accumulatedX = 0f
                        accumulatedY = 0f
                        lockedTarget = null
                    }
                )
            }
    ) {
        PlayerSurface(
            exoPlayer = exoPlayer,
            resizeMode = resizeMode.playerViewMode,
            modifier = Modifier.matchParentSize()
        )

        AnimatedVisibility(
            visible = controlsVisible && !isFastModeActive && !isControlsLocked,
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            PlayerChromeScrims(modifier = Modifier.fillMaxSize())
        }

        AnimatedVisibility(
            visible = showTopChrome && controlsVisible && !isFastModeActive && !isControlsLocked,
            modifier = Modifier.align(Alignment.TopCenter),
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            PlayerTopOverlay(
                title = title,
                currentTime = currentTime,
                batteryLevel = batteryLevel,
                resizeMode = resizeMode,
                isFavorite = isFavorite,
                favoriteEnabled = favoriteEnabled,
                deleteEnabled = deleteEnabled,
                classifyEnabled = classifyEnabled,
                showPlaylistButton = playlist.isNotEmpty(),
                onBack = onBack,
                onOpenPlaylist = {
                    markControlsInteraction()
                    showPlaylistDialog = true
                },
                onCycleResizeMode = {
                    markControlsInteraction()
                    resizeMode = resizeMode.next()
                },
                onToggleFavorite = {
                    markControlsInteraction()
                    onToggleFavorite()
                },
                onClassify = {
                    markControlsInteraction()
                    onClassify()
                },
                onDelete = {
                    markControlsInteraction()
                    if (quickManagementEnabled) {
                        onDelete()
                    } else {
                        showDeleteDialog = true
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(horizontal = 8.dp, vertical = 8.dp)
            )
        }

        AnimatedVisibility(
            visible = controlsVisible && !isFastModeActive && !isControlsLocked,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            VideoControlsOverlay(
                isPlaying = isPlaying,
                positionMs = if (isSeeking) sliderPositionMs.toLong() else positionMs,
                durationMs = durationMs,
                onPlayPause = {
                    markControlsInteraction()
                    if (exoPlayer.isPlaying) {
                        exoPlayer.pause()
                    } else {
                        exoPlayer.play()
                    }
                },
                canPlayPrevious = currentPlaylistIndex > 0 && playlist.isNotEmpty(),
                onPlayPrevious = {
                    markControlsInteraction()
                    onPlaylistItemSelected(currentPlaylistIndex - 1)
                },
                canPlayNext = currentPlaylistIndex >= 0 &&
                    currentPlaylistIndex < playlist.lastIndex &&
                    playlist.isNotEmpty(),
                onPlayNext = {
                    markControlsInteraction()
                    onPlaylistItemSelected(currentPlaylistIndex + 1)
                },
                onSeekChange = { value ->
                    markControlsInteraction()
                    if (!isSeeking) {
                        isSeeking = true
                    }
                    sliderPositionMs = value
                },
                onSeekEnd = {
                    exoPlayer.seekTo(sliderPositionMs.toLong())
                    positionMs = sliderPositionMs.toLong()
                    isSeeking = false
                    markControlsInteraction()
                },
                playbackSpeed = playbackSpeed,
                onPlaybackSpeedSelected = { nextSpeed ->
                    markControlsInteraction()
                    exoPlayer.setPlaybackParameters(PlaybackParameters(nextSpeed))
                    playbackSpeed = nextSpeed
                },
                onToggleOrientation = {
                    markControlsInteraction()
                    activity?.requestedOrientation =
                        if (configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) {
                            ActivityInfo.SCREEN_ORIENTATION_USER_PORTRAIT
                        } else {
                            ActivityInfo.SCREEN_ORIENTATION_USER_LANDSCAPE
                        }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            )
        }

        AnimatedVisibility(
            visible = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE &&
                !isFastModeActive &&
                (controlsVisible || isControlsLocked),
            modifier = Modifier.align(Alignment.CenterStart),
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            PlayerLockButton(
                locked = isControlsLocked,
                onClick = {
                    isControlsLocked = !isControlsLocked
                    controlsVisible = true
                    markControlsInteraction()
                },
                modifier = Modifier
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(start = 14.dp)
            )
        }

        if (isRetryingPlayback) {
            PlaybackRetryIndicator(
                retryAttempt = retryAttempt,
                modifier = Modifier.align(Alignment.Center)
            )
        }

        localErrorMessage?.let { message ->
            PlaybackErrorMessage(
                message = message,
                onRetry = {
                    localErrorMessage = null
                    retryAttempt = 0
                    exoPlayer.prepare()
                    exoPlayer.play()
                },
                modifier = Modifier.align(Alignment.Center),
            )
        }

        if (showSeekPreview) {
            SeekPreviewIndicator(
                targetPositionMs = seekPreviewTargetMs,
                durationMs = durationMs,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 84.dp)
            )
        }

        if (isFastModeActive) {
            FastModeIndicator(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = with(density) { 56.dp })
            )
        }

        if (showBrightnessIndicator) {
            SideLevelIndicator(
                icon = Icons.Rounded.LightMode,
                levelFraction = brightnessLevel.coerceIn(0f, 1f),
                levelPercent = (brightnessLevel * 100).toInt().coerceIn(0, 100),
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(
                        start = if (configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) {
                            68.dp
                        } else {
                            12.dp
                        }
                    )
            )
        }

        if (showVolumeIndicator) {
            SideLevelIndicator(
                icon = Icons.Rounded.VolumeUp,
                levelFraction = (
                    volumeLevel /
                        audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1).toFloat()
                    ).coerceIn(0f, 1f),
                levelPercent = (
                    volumeLevel * 100 /
                        audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1).toFloat()
                    ).toInt().coerceIn(0, 100),
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(end = 16.dp)
            )
        }
    }

    if (showPlaylistDialog) {
        PlaylistDialog(
            playlist = playlist,
            currentIndex = currentPlaylistIndex,
            onDismiss = { showPlaylistDialog = false },
            onItemSelected = { index ->
                showPlaylistDialog = false
                onPlaylistItemSelected(index)
            },
            onFavoriteSelected = { index ->
                showPlaylistDialog = false
                onPlaylistFavoriteSelected(index)
            },
        )
    }

    if (showDeleteDialog) {
        DeleteConfirmDialog(
            message = "确定要删除《${title.ifBlank { "当前影片" }}》吗？",
            deleting = deleteInProgress,
            onDismiss = {
                if (!deleteInProgress) showDeleteDialog = false
            },
            onConfirm = {
                showDeleteDialog = false
                onDelete()
            },
            confirmEnabled = deleteEnabled,
        )
    }
}
