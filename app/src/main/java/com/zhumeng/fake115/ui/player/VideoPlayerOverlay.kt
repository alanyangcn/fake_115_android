package com.zhumeng.fake115.ui.player

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.rounded.List
import androidx.compose.material.icons.rounded.LocalFlorist
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.ScreenRotationAlt
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zhumeng.fake115.data.AppSettings
import com.zhumeng.fake115.ui.common.DeleteConfirmDialog
import com.zhumeng.fake115.ui.theme.Palette
import kotlinx.coroutines.delay

@Composable
internal fun PlayerUnavailableShell(
    title: String,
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
    deleteLabel: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val configuration = LocalConfiguration.current
    val context = LocalContext.current
    val quickManagementEnabled by AppSettings.quickManagementEnabledFlow(context).collectAsState()
    val activity = context.findActivity()
    var showDeleteDialog by remember { mutableStateOf(false) }
    var showPlaylistDialog by remember { mutableStateOf(false) }
    var resizeMode by rememberSaveable { mutableStateOf(VideoResizeMode.Fit) }
    var playbackSpeed by rememberSaveable { mutableFloatStateOf(1f) }
    var batteryLevel by remember { mutableIntStateOf(readBatteryLevel(context)) }
    var currentTime by remember { mutableStateOf(currentTimeText()) }

    LaunchedEffect(Unit) {
        while (true) {
            currentTime = currentTimeText()
            batteryLevel = readBatteryLevel(context)
            delay(1000)
        }
    }

    Box(
        modifier = modifier.background(Color.Black)
    ) {
        PlayerChromeScrims(modifier = Modifier.fillMaxSize())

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
            onOpenPlaylist = { showPlaylistDialog = true },
            onCycleResizeMode = { resizeMode = resizeMode.next() },
            onToggleFavorite = onToggleFavorite,
            onClassify = onClassify,
            onDelete = {
                if (quickManagementEnabled) {
                    onDelete()
                } else {
                    showDeleteDialog = true
                }
            },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 8.dp, vertical = 8.dp)
        )

        VideoControlsOverlay(
            isPlaying = false,
            positionMs = 0L,
            durationMs = 0L,
            onPlayPause = {},
            canPlayPrevious = currentPlaylistIndex > 0 && playlist.isNotEmpty(),
            onPlayPrevious = { onPlaylistItemSelected(currentPlaylistIndex - 1) },
            canPlayNext = currentPlaylistIndex >= 0 &&
                currentPlaylistIndex < playlist.lastIndex &&
                playlist.isNotEmpty(),
            onPlayNext = { onPlaylistItemSelected(currentPlaylistIndex + 1) },
            onSeekChange = {},
            onSeekEnd = {},
            playbackSpeed = playbackSpeed,
            onPlaybackSpeedSelected = { playbackSpeed = it },
            onToggleOrientation = {
                activity?.requestedOrientation =
                    if (configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) {
                        ActivityInfo.SCREEN_ORIENTATION_USER_PORTRAIT
                    } else {
                        ActivityInfo.SCREEN_ORIENTATION_USER_LANDSCAPE
                    }
            },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp)
        )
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
            message = "确定要删除《${title.ifBlank { deleteLabel.ifBlank { "当前影片" } }}》吗？",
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

@Composable
internal fun PlaybackErrorMessage(
    message: String,
    modifier: Modifier = Modifier,
    onRetry: (() -> Unit)? = null,
) {
    Surface(
        modifier = modifier.padding(horizontal = 24.dp),
        shape = RoundedCornerShape(12.dp),
        color = Color(0xB3000000),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = message.ifBlank { "播放地址解析失败" },
                color = Color.White,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
            )
            if (onRetry != null) {
                Button(onClick = onRetry) {
                    Text("重试")
                }
            }
        }
    }
}

@Composable
internal fun PlayerTopOverlay(
    title: String,
    currentTime: String,
    batteryLevel: Int,
    resizeMode: VideoResizeMode,
    isFavorite: Boolean,
    favoriteEnabled: Boolean,
    deleteEnabled: Boolean,
    classifyEnabled: Boolean,
    showPlaylistButton: Boolean,
    onBack: () -> Unit,
    onOpenPlaylist: () -> Unit,
    onCycleResizeMode: () -> Unit,
    onToggleFavorite: () -> Unit,
    onClassify: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        PlayerOverlayIconButton(
            onClick = onBack,
            modifier = Modifier.size(36.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.KeyboardArrowLeft,
                contentDescription = "Back",
                tint = Color.White,
                modifier = Modifier.size(24.dp),
            )
        }

        Text(
            text = title,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Clip,
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier
                .weight(1f)
                .basicMarquee(iterations = Int.MAX_VALUE)
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            if (showPlaylistButton) {
                PlayerOverlayIconButton(
                    onClick = onOpenPlaylist,
                    modifier = Modifier.size(36.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.List,
                        contentDescription = "Playlist",
                        tint = Color.White,
                    )
                }
            }
            PlayerOverlayIconButton(
                onClick = onCycleResizeMode,
                modifier = Modifier.size(36.dp),
            ) {
                Icon(
                    imageVector = resizeMode.icon,
                    contentDescription = "Resize mode ${resizeMode.label}",
                    tint = Color.White,
                )
            }
            PlayerOverlayIconButton(
                onClick = onToggleFavorite,
                modifier = Modifier.size(36.dp),
                enabled = favoriteEnabled,
                containerColor = if (isFavorite) Palette.ember.copy(alpha = 0.8f) else Color(0x66202020)
            ) {
                Icon(
                    imageVector = if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    contentDescription = if (isFavorite) "Unfavorite" else "Favorite",
                    tint = Color.White,
                )
            }
            PlayerOverlayIconButton(
                onClick = onClassify,
                modifier = Modifier.size(36.dp),
                enabled = classifyEnabled,
            ) {
                Icon(
                    imageVector = Icons.Rounded.LocalFlorist,
                    contentDescription = "Classify",
                    tint = Color.White,
                )
            }
            PlayerOverlayIconButton(
                onClick = onDelete,
                modifier = Modifier.size(36.dp),
                enabled = deleteEnabled,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Delete,
                    contentDescription = "Delete",
                    tint = Color.White,
                )
            }
            Column(
                verticalArrangement = Arrangement.spacedBy(2.dp),
                horizontalAlignment = Alignment.End
            ) {
                Text(
                    text = currentTime,
                    color = Color.White,
                    style = MaterialTheme.typography.labelSmall,
                )
                BatteryLevelBadge(level = batteryLevel)
            }
        }
    }
}

@Composable
internal fun PlayerOverlayIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    containerColor: Color = Color(0x66202020),
    content: @Composable () -> Unit,
) {
    Box(
        modifier = modifier
            .background(
                color = if (enabled) containerColor else containerColor.copy(alpha = 0.35f),
                shape = RoundedCornerShape(18.dp)
            )
    ) {
        IconButton(
            onClick = onClick,
            enabled = enabled,
            modifier = Modifier.fillMaxSize()
        ) {
            content()
        }
    }
}

@Composable
internal fun FastModeIndicator(
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = Color(0x99000000),
    ) {
        Text(
            text = "3x快进中",
            color = Color.White,
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
        )
    }
}

@Composable
internal fun PlayerChromeScrims(
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier) {
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(104.dp)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Black.copy(alpha = 0.42f),
                            Color.Transparent,
                        )
                    )
                )
        )
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(132.dp)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color.Black.copy(alpha = 0.46f),
                        )
                    )
                )
        )
    }
}

@Composable
internal fun PlayerLockButton(
    locked: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .size(42.dp)
            .clickable(onClick = onClick),
        shape = CircleShape,
        color = Color(0x66000000),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = if (locked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                contentDescription = if (locked) "Unlock controls" else "Lock controls",
                tint = Color.White,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Composable
internal fun PlaybackRetryIndicator(
    retryAttempt: Int,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = Color(0x99000000),
    ) {
        Text(
            text = "重新连接中 $retryAttempt/$PLAYBACK_RETRY_LIMIT",
            color = Color.White,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
        )
    }
}

@Composable
internal fun SeekPreviewIndicator(
    targetPositionMs: Long,
    durationMs: Long,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = Color(0x99000000),
    ) {
        Text(
            text = "${formatPlayerTime(targetPositionMs)}/${formatPlayerTime(durationMs)}",
            color = Color.White,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        )
    }
}

@Composable
internal fun BatteryLevelBadge(
    level: Int,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier,
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .padding(end = 3.dp)
                .size(width = 24.dp, height = 12.dp)
                .background(Color.Transparent, RoundedCornerShape(3.dp))
                .border(
                    width = 1.dp,
                    color = batteryTint(level),
                    shape = RoundedCornerShape(3.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = level.coerceIn(0, 100).toString(),
                color = Color.White,
                style = MaterialTheme.typography.labelSmall,
                fontSize = 8.sp,
                lineHeight = 8.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Box(
            modifier = Modifier
                .padding(start = 24.dp)
                .size(width = 2.dp, height = 5.dp)
                .background(batteryTint(level), RoundedCornerShape(1.dp))
        )
    }
}

@Composable
internal fun PlayerBottomControlButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 42.dp,
    content: @Composable RowScope.() -> Unit,
) {
    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        IconButton(
            onClick = onClick,
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Transparent, CircleShape)
        ) {
            Row(
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
                content = content
            )
        }
    }
}

@Composable
internal fun SideLevelIndicator(
    icon: ImageVector,
    levelFraction: Float,
    levelPercent: Int,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.padding(0.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(0.dp)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.92f),
                modifier = Modifier.size(16.dp)
            )
            Box(
                modifier = Modifier
                    .size(width = 8.dp, height = 92.dp)
                    .background(Color.White.copy(alpha = 0.1f), RoundedCornerShape(999.dp))
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .fillMaxHeight(levelFraction.coerceIn(0f, 1f))
                        .background(Color.White.copy(alpha = 0.82f), RoundedCornerShape(999.dp))
                )
            }
        }
        Box(
            modifier = Modifier.size(width = 24.dp, height = 20.dp),
            contentAlignment = Alignment.CenterEnd
        ) {
            Text(
                text = levelPercent.toString(),
                color = Color.White,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

@Composable
internal fun VideoControlsOverlay(
    isPlaying: Boolean,
    positionMs: Long,
    durationMs: Long,
    onPlayPause: () -> Unit,
    canPlayPrevious: Boolean,
    onPlayPrevious: () -> Unit,
    canPlayNext: Boolean,
    onPlayNext: () -> Unit,
    onSeekChange: (Float) -> Unit,
    onSeekEnd: () -> Unit,
    playbackSpeed: Float,
    onPlaybackSpeedSelected: (Float) -> Unit,
    onToggleOrientation: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val safeDurationMs = durationMs.takeIf { it > 0 } ?: 1L

    BoxWithConstraints(modifier = modifier) {
        val compactControls = maxWidth < 380.dp
        val showInlineSpeeds = maxWidth >= 520.dp
        val buttonSize = if (compactControls) 36.dp else 42.dp
        val timeTextStyle = if (compactControls) {
            MaterialTheme.typography.labelSmall
        } else {
            MaterialTheme.typography.labelMedium
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(if (compactControls) 0.dp else 1.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = formatPlayerTime(positionMs),
                    color = Color.White,
                    style = timeTextStyle,
                    fontWeight = FontWeight.Medium,
                )
                VideoSeekBar(
                    positionMs = positionMs,
                    durationMs = safeDurationMs,
                    onSeekChange = onSeekChange,
                    onSeekEnd = onSeekEnd,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = if (compactControls) 6.dp else 10.dp)
                )
                Text(
                    text = formatPlayerTime(durationMs),
                    color = Color.White,
                    style = timeTextStyle,
                    fontWeight = FontWeight.Medium,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PlayerBottomControlButton(
                    onClick = onPlayPause,
                    size = buttonSize,
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (isPlaying) "Pause" else "Play",
                        tint = Color.White,
                        modifier = Modifier.size(if (compactControls) 20.dp else 22.dp),
                    )
                }

                if (canPlayPrevious) {
                    PlayerBottomControlButton(
                        onClick = onPlayPrevious,
                        size = buttonSize,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SkipPrevious,
                            contentDescription = "Previous video",
                            tint = Color.White,
                            modifier = Modifier.size(if (compactControls) 20.dp else 22.dp),
                        )
                    }
                }

                if (canPlayNext) {
                    PlayerBottomControlButton(
                        onClick = onPlayNext,
                        size = buttonSize,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SkipNext,
                            contentDescription = "Next video",
                            tint = Color.White,
                            modifier = Modifier.size(if (compactControls) 20.dp else 22.dp),
                        )
                    }
                }

                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SpeedSelector(
                        playbackSpeed = playbackSpeed,
                        showInlineSpeeds = showInlineSpeeds,
                        compact = compactControls,
                        onPlaybackSpeedSelected = onPlaybackSpeedSelected,
                    )

                    PlayerBottomControlButton(
                        onClick = onToggleOrientation,
                        size = buttonSize,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ScreenRotationAlt,
                            contentDescription = "Rotate screen",
                            tint = Color.White,
                            modifier = Modifier.size(if (compactControls) 20.dp else 22.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun VideoSeekBar(
    positionMs: Long,
    durationMs: Long,
    onSeekChange: (Float) -> Unit,
    onSeekEnd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    var trackSize by remember { mutableStateOf(IntSize.Zero) }
    val fraction = if (durationMs > 0) {
        (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    val thumbRadius = 4.dp
    val thumbDiameter = thumbRadius * 2
    val trackWidth = with(density) { trackSize.width.toDp() }
    val thumbOffset = with(density) { (trackSize.width * fraction).toDp() - thumbRadius }
        .coerceIn(0.dp, (trackWidth - thumbDiameter).coerceAtLeast(0.dp))

    Box(
        modifier = modifier
            .height(16.dp)
            .onSizeChanged { trackSize = it }
            .pointerInput(durationMs, trackSize) {
                detectTapGestures { offset ->
                    if (trackSize.width <= 0) return@detectTapGestures
                    val target = (offset.x / trackSize.width.toFloat()).coerceIn(0f, 1f) * durationMs
                    onSeekChange(target)
                    onSeekEnd()
                }
            }
            .pointerInput(durationMs, trackSize) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        if (trackSize.width <= 0) return@detectHorizontalDragGestures
                        val target = (offset.x / trackSize.width.toFloat()).coerceIn(0f, 1f) * durationMs
                        onSeekChange(target)
                    },
                    onHorizontalDrag = { change, _ ->
                        if (trackSize.width <= 0) return@detectHorizontalDragGestures
                        val target = (change.position.x / trackSize.width.toFloat()).coerceIn(0f, 1f) * durationMs
                        onSeekChange(target)
                    },
                    onDragEnd = onSeekEnd,
                )
            }
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .fillMaxWidth()
                .height(2.dp)
                .background(Color.White.copy(alpha = 0.28f), RoundedCornerShape(50))
        )
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .fillMaxWidth(fraction)
                .height(2.dp)
                .background(Color.White, RoundedCornerShape(50))
        )
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = thumbOffset)
                .size(thumbDiameter)
                .background(Color.White, RoundedCornerShape(50))
        )
    }
}
