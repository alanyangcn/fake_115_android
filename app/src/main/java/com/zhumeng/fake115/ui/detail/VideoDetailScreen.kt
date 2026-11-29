package com.zhumeng.fake115.ui.detail

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import coil.compose.AsyncImage
import com.zhumeng.fake115.data.LibraryRepository
import com.zhumeng.fake115.data.suspendRunCatching
import com.zhumeng.fake115.data.model.VideoDetail
import com.zhumeng.fake115.ui.common.DeleteConfirmDialog
import com.zhumeng.fake115.ui.player.EmbeddedVideoPlayer
import com.zhumeng.fake115.ui.player.rememberManagedExoPlayer
import com.zhumeng.fake115.ui.theme.AppTheme
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.text.DecimalFormat

@Composable
fun VideoDetailScreen(
    videoId: Int,
    repository: LibraryRepository,
    onBack: () -> Unit,
    onFilterTag: (String, String) -> Unit,
) {
    val colors = AppTheme.colors
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val scope = rememberCoroutineScope()
    var detail by remember(videoId) { mutableStateOf<VideoDetail?>(null) }
    var isLoading by remember(videoId) { mutableStateOf(true) }
    var errorMessage by remember(videoId) { mutableStateOf<String?>(null) }
    var reloadNonce by remember(videoId) { mutableIntStateOf(0) }
    var playRequested by rememberSaveable(videoId) { mutableStateOf(false) }
    var resolvedUrl by rememberSaveable(videoId) { mutableStateOf("") }
    var isResolving by remember(videoId) { mutableStateOf(false) }
    var resolveErrorMessage by remember(videoId) { mutableStateOf<String?>(null) }
    var resolveJob by remember(videoId) { mutableStateOf<Job?>(null) }
    var isFavoriteUpdating by remember(videoId) { mutableStateOf(false) }
    var isDeleting by remember(videoId) { mutableStateOf(false) }
    var showDeleteDialog by remember(videoId) { mutableStateOf(false) }
    var titleExpanded by rememberSaveable(videoId) { mutableStateOf(false) }
    val requestHeaders = remember(repository, resolvedUrl) { repository.build115RequestHeaders() }
    val exoPlayer = rememberManagedExoPlayer(
        url = resolvedUrl,
        requestHeaders = requestHeaders,
    )
    val isFullScreenPlayer = isLandscape && playRequested

    fun resolvePlayableUrl(pc: String, force: Boolean = false) {
        if (pc.isBlank()) {
            Toast.makeText(context, "缺少播放地址", Toast.LENGTH_SHORT).show()
            return
        }
        playRequested = true
        if (!force && (resolvedUrl.isNotBlank() || isResolving)) return

        resolveJob?.cancel()
        if (force) {
            resolvedUrl = ""
        }
        isResolving = true
        resolveErrorMessage = null
        resolveJob = scope.launch {
            try {
                suspendRunCatching { repository.resolve115PlayableUrl(pc) }
                    .onSuccess { url ->
                        resolvedUrl = url
                        resolveErrorMessage = null
                    }
                    .onFailure { error ->
                        val message = error.message?.takeIf { it.isNotBlank() } ?: "播放地址解析失败"
                        resolveErrorMessage = message
                        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                    }
            } finally {
                isResolving = false
            }
        }
    }

    DisposableEffect(activity, isFullScreenPlayer) {
        val window = activity?.window
        if (window != null && isFullScreenPlayer) {
            val controller = WindowInsetsControllerCompat(window, window.decorView)
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        }
        onDispose {
            if (window != null && isFullScreenPlayer) {
                WindowInsetsControllerCompat(window, window.decorView)
                    .show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    LaunchedEffect(videoId, reloadNonce) {
        if (videoId <= 0) {
            isLoading = false
            errorMessage = "影片不存在。"
            return@LaunchedEffect
        }

        isLoading = true
        errorMessage = null
        suspendRunCatching { repository.fetchVideoDetail(videoId) }
            .onSuccess {
                detail = it
                isLoading = false
            }
            .onFailure { error ->
                errorMessage = error.message?.takeIf { it.isNotBlank() } ?: "加载详情失败。"
                isLoading = false
            }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = colors.appBackground,
    ) {
        if (isFullScreenPlayer) {
            when {
                isResolving -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                }

                resolvedUrl.isNotBlank() -> {
                    exoPlayer?.let {
                        EmbeddedVideoPlayer(
                            exoPlayer = it,
                            modifier = Modifier.fillMaxSize(),
                            isFullScreen = true,
                            onToggleFullScreen = {},
                            onPlaybackError = { message ->
                                resolveErrorMessage = message
                                resolvedUrl = ""
                            },
                            progressKey = detail?.id?.takeIf { id -> id > 0 }?.toString()
                                ?: videoId.takeIf { id -> id > 0 }?.toString().orEmpty(),
                            showFullScreenButton = false,
                            forceFullScreen = true,
                        )
                    }
                }

                else -> {
                    PlaybackErrorState(
                        message = resolveErrorMessage ?: "播放地址解析失败",
                        onRetry = detail?.pc?.takeIf { it.isNotBlank() }?.let { pc ->
                            { resolvePlayableUrl(pc, force = true) }
                        },
                        onBack = onBack,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            return@Surface
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
            .windowInsetsPadding(WindowInsets.navigationBars),
        ) {
            DetailTopBar(
                title = detail?.fanhao ?: "影片详情",
                onBack = onBack,
                onTitleClick = detail
                    ?.fanhao
                    ?.toFanhaoSeriesQuery()
                    ?.takeIf { it.isNotBlank() }
                    ?.let { fanhaoSeries ->
                        { onFilterTag("fanhaoSeries", fanhaoSeries) }
                    },
            )

            when {
                isLoading -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                }

                detail == null -> {
                    ErrorState(
                        message = errorMessage ?: "加载详情失败。",
                        onRetry = if (videoId > 0) {
                            { reloadNonce += 1 }
                        } else {
                            null
                        },
                        onBack = onBack,
                    )
                }

                else -> {
                    val video = detail!!

                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp)
                            .padding(bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Text(
                            text = video.name,
                            modifier = Modifier.clickable { titleExpanded = !titleExpanded },
                            color = colors.textPrimary,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = if (titleExpanded) Int.MAX_VALUE else 2,
                            overflow = TextOverflow.Ellipsis,
                        )

                        if (playRequested) {
                            when {
                                isResolving -> {
                                    Card(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(20.dp),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .aspectRatio(16f / 9f),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            CircularProgressIndicator()
                                        }
                                    }
                                }

                                resolvedUrl.isNotBlank() -> {
                                    exoPlayer?.let {
                                        EmbeddedVideoPlayer(
                                            exoPlayer = it,
                                            modifier = Modifier.fillMaxWidth(),
                                            isFullScreen = false,
                                            onToggleFullScreen = {},
                                            onPlaybackError = { message ->
                                                resolveErrorMessage = message
                                                resolvedUrl = ""
                                            },
                                            progressKey = video.id.takeIf { id -> id > 0 }?.toString()
                                                ?: videoId.takeIf { id -> id > 0 }?.toString().orEmpty(),
                                            showFullScreenButton = false,
                                        )
                                    }
                                }

                                else -> {
                                    Card(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(20.dp),
                                        colors = CardDefaults.cardColors(containerColor = colors.elevatedSurface),
                                    ) {
                                        PlaybackErrorState(
                                            message = resolveErrorMessage ?: "播放地址解析失败",
                                            onRetry = video.pc.takeIf { it.isNotBlank() }?.let { pc ->
                                                { resolvePlayableUrl(pc, force = true) }
                                            },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .aspectRatio(16f / 9f),
                                        )
                                    }
                                }
                            }
                        } else {
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(20.dp),
                                colors = CardDefaults.cardColors(containerColor = colors.elevatedSurface),
                            ) {
                                if (!video.cover.isNullOrBlank()) {
                                    AsyncImage(
                                        model = video.cover,
                                        contentDescription = video.name,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .aspectRatio(16f / 9f),
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .aspectRatio(16f / 9f)
                                            .background(colors.topBar),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text("暂无封面", color = colors.textTertiary)
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            DetailActionButton(
                                modifier = Modifier.weight(1f),
                                icon = Icons.Rounded.PlayArrow,
                                text = "播放",
                                enabled = !isResolving,
                                onClick = { resolvePlayableUrl(video.pc) },
                            )
                            DetailActionButton(
                                modifier = Modifier.weight(1f),
                                icon = if (video.isFavorite == 1) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                text = "收藏",
                                enabled = !isFavoriteUpdating,
                                onClick = {
                                    if (isFavoriteUpdating) return@DetailActionButton
                                    isFavoriteUpdating = true
                                    val nextFavorite = video.isFavorite != 1
                                    scope.launch {
                                        try {
                                            suspendRunCatching {
                                                repository.updateFavorite(video.id, nextFavorite)
                                            }.onSuccess { favorite ->
                                                detail = detail?.copy(isFavorite = if (favorite) 1 else 0)
                                                Toast.makeText(
                                                    context,
                                                    if (favorite) "已收藏" else "已取消收藏",
                                                    Toast.LENGTH_SHORT,
                                                ).show()
                                            }.onFailure { error ->
                                                Toast.makeText(
                                                    context,
                                                    error.message ?: "收藏操作失败",
                                                    Toast.LENGTH_SHORT,
                                                ).show()
                                            }
                                        } finally {
                                            isFavoriteUpdating = false
                                        }
                                    }
                                },
                            )
                            DetailActionButton(
                                modifier = Modifier.weight(1f),
                                icon = Icons.Rounded.Delete,
                                text = "删除",
                                enabled = !isDeleting,
                                containerColor = colors.dangerSoft,
                                onClick = {
                                    if (!isDeleting) showDeleteDialog = true
                                },
                            )
                        }

                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            shape = RoundedCornerShape(20.dp),
                            colors = CardDefaults.cardColors(containerColor = colors.surface),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState())
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(16.dp),
                            ) {
                                DetailFileNameCard(fileName = video.fileName)

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    MetaStatCard(
                                        modifier = Modifier.weight(1f),
                                        title = "文件大小",
                                        value = formatFileSize(video.size),
                                    )
                                    MetaStatCard(
                                        modifier = Modifier.weight(1f),
                                        title = "发行日期",
                                        value = video.releaseDate ?: "-",
                                    )
                                    MetaStatCard(
                                        modifier = Modifier.weight(1f),
                                        title = "影片时长",
                                        value = formatDuration(video.duration),
                                    )
                                }

                                DetailTagSection(
                                    title = "制作商",
                                    tags = listOfNotNull(video.studio).ifEmpty { listOf("-") },
                                    containerColor = colors.accentSoft,
                                    queryKey = "studio",
                                    onFilterTag = onFilterTag,
                                )
                                DetailTagSection(
                                    title = "发行商",
                                    tags = listOfNotNull(video.publisher).ifEmpty { listOf("-") },
                                    containerColor = colors.surfaceVariant,
                                    queryKey = "publisher",
                                    onFilterTag = onFilterTag,
                                )
                                DetailTagSection(
                                    title = "系列",
                                    tags = listOfNotNull(video.series).ifEmpty { listOf("-") },
                                    containerColor = colors.surfaceVariant,
                                    queryKey = "series",
                                    onFilterTag = onFilterTag,
                                )
                                DetailTagSection(
                                    title = "影片类别",
                                    tags = video.genres.ifEmpty { listOf("-") },
                                    containerColor = colors.surfaceVariant,
                                    queryKey = "genres",
                                    onFilterTag = onFilterTag,
                                )
                                DetailTagSection(
                                    title = "演出人员",
                                    tags = video.actresses.ifEmpty { listOf("-") },
                                    containerColor = colors.dangerSoft,
                                    queryKey = "actress",
                                    onFilterTag = onFilterTag,
                                )
                            }
                        }
                    }

                    if (showDeleteDialog) {
                        DeleteConfirmDialog(
                            message = "确定要删除 ${video.fanhao.ifBlank { video.name }} 吗？",
                            deleting = isDeleting,
                            onDismiss = {
                                if (!isDeleting) showDeleteDialog = false
                            },
                            onConfirm = {
                                if (isDeleting) return@DeleteConfirmDialog
                                isDeleting = true
                                scope.launch {
                                    try {
                                        suspendRunCatching { repository.deleteMovie(video.id) }
                                            .onSuccess { message ->
                                                Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                                                showDeleteDialog = false
                                                onBack()
                                            }
                                            .onFailure { error ->
                                                Toast.makeText(
                                                    context,
                                                    error.message ?: "删除失败",
                                                    Toast.LENGTH_SHORT,
                                                ).show()
                                            }
                                    } finally {
                                        isDeleting = false
                                    }
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DetailTopBar(
    title: String,
    onBack: () -> Unit,
    onTitleClick: (() -> Unit)?,
) {
    val colors = AppTheme.colors
    CenterAlignedTopAppBar(
        title = {
            Text(
                text = title,
                modifier = if (onTitleClick != null) Modifier.clickable(onClick = onTitleClick) else Modifier,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleMedium,
            )
        },
        navigationIcon = {
            TextButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "返回",
                    modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text("返回")
            }
        },
        actions = {
            Spacer(modifier = Modifier.width(72.dp))
        },
        colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
            containerColor = colors.topBar,
            titleContentColor = colors.textPrimary,
            navigationIconContentColor = colors.textPrimary,
            actionIconContentColor = colors.textPrimary,
        ),
        modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing),
    )
}

@Composable
private fun DetailActionButton(
    modifier: Modifier = Modifier,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String,
    enabled: Boolean = true,
    containerColor: Color = Color.Unspecified,
    onClick: () -> Unit,
) {
    val colors = AppTheme.colors
    val resolvedContainerColor = if (containerColor == Color.Unspecified) colors.surfaceVariant else containerColor
    FilledTonalButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(40.dp),
        shape = RoundedCornerShape(12.dp),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
        colors = ButtonDefaults.filledTonalButtonColors(
            containerColor = resolvedContainerColor,
            contentColor = colors.textPrimary,
        ),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = text,
            modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(text)
    }
}

@Composable
private fun DetailFileNameCard(fileName: String) {
    val colors = AppTheme.colors
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = colors.surfaceVariant),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = "文件名",
                color = colors.textTertiary,
                style = MaterialTheme.typography.labelMedium,
            )
            Text(
                text = fileName,
                color = colors.textPrimary,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
private fun MetaStatCard(
    modifier: Modifier = Modifier,
    title: String,
    value: String,
) {
    val colors = AppTheme.colors
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = colors.surfaceVariant),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = title,
                color = colors.textTertiary,
                style = MaterialTheme.typography.labelMedium,
            )
            Text(
                text = value,
                color = colors.textPrimary,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailTagSection(
    title: String,
    tags: List<String>,
    containerColor: Color,
    queryKey: String,
    onFilterTag: (String, String) -> Unit,
) {
    val colors = AppTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            color = colors.textTertiary,
            style = MaterialTheme.typography.labelLarge,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            tags.forEach { tag ->
                DetailTag(
                    text = tag,
                    containerColor = containerColor,
                    onClick = if (tag == "-") null else {
                        { onFilterTag(queryKey, tag) }
                    },
                )
            }
        }
    }
}

@Composable
private fun DetailTag(
    text: String,
    containerColor: Color,
    onClick: (() -> Unit)?,
) {
    val colors = AppTheme.colors
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = containerColor,
        tonalElevation = 0.dp,
        onClick = onClick ?: {},
        enabled = onClick != null,
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            color = colors.textPrimary,
            style = MaterialTheme.typography.labelMedium,
        )
    }
}

@Composable
private fun PlaybackErrorState(
    message: String,
    onRetry: (() -> Unit)?,
    onBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val colors = AppTheme.colors
    Column(
        modifier = modifier.padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = message,
            color = colors.textPrimary,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
        if (onRetry != null || onBack != null) {
            Spacer(modifier = Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (onRetry != null) {
                    Button(onClick = onRetry) {
                        Text("重试")
                    }
                }
                if (onBack != null) {
                    FilledTonalButton(onClick = onBack) {
                        Text("返回")
                    }
                }
            }
        }
    }
}

@Composable
private fun ErrorState(
    message: String,
    onRetry: (() -> Unit)? = null,
    onBack: () -> Unit,
) {
    val colors = AppTheme.colors
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(text = message, color = colors.textPrimary)
        Spacer(modifier = Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (onRetry != null) {
                Button(onClick = onRetry) {
                    Text("重试")
                }
            }
            FilledTonalButton(onClick = onBack) {
                Text("返回")
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun formatFileSize(size: Long): String {
    if (size <= 0L) return "-"
    val units = listOf("B", "KB", "MB", "GB", "TB")
    var value = size.toDouble()
    var index = 0
    while (value >= 1024 && index < units.lastIndex) {
        value /= 1024
        index++
    }
    return "${DecimalFormat("0.##").format(value)} ${units[index]}"
}

private fun formatDuration(seconds: Int): String {
    if (seconds <= 0) return "-"
    val hours = seconds / 3600
    val minutes = (seconds % 3600) / 60
    val remainSeconds = seconds % 60
    return buildString {
        if (hours > 0) append("${hours}小时")
        if (minutes > 0) append("${minutes}分钟")
        if (hours == 0 && remainSeconds > 0) append("${remainSeconds}秒")
    }
}

private fun String.toFanhaoSeriesQuery(): String {
    val normalized = trim()
        .replace('－', '-')
        .replace('—', '-')
        .replace('_', '-')
    val prefix = normalized.substringBefore('-').trim()
    return prefix.ifBlank {
        normalized.takeWhile { it.isLetter() }
    }.lowercase()
}
