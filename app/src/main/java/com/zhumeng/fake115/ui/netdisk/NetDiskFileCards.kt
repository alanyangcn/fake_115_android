package com.zhumeng.fake115.ui.netdisk

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.LocalFlorist
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.zhumeng.fake115.data.model.NetDiskFile
import com.zhumeng.fake115.ui.theme.AppTheme
import com.zhumeng.fake115.ui.theme.Palette
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

internal const val LABEL_UNNAMED = "未命名文件"
private const val LABEL_EMPTY = "当前目录没有文件"
private const val LABEL_EMPTY_HINT = "下拉刷新，或者进入其他目录再试试。"
private const val LABEL_FOLDER = "文件夹"
private const val LABEL_VIDEO = "视频"
private const val LABEL_FILE = "文件"
private val TIME_ONLY_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
private val MONTH_DAY_TIME_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("MM-dd HH:mm")
private val FULL_DATE_TIME_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
private val FILE_SIZE_UNITS = arrayOf("B", "KB", "MB", "GB", "TB")

@Composable
internal fun NetDiskFileCard(
    file: NetDiskFile,
    selected: Boolean,
    selectionMode: Boolean,
    onSelect: () -> Unit,
    onLongSelect: () -> Unit,
    onOpen: () -> Unit,
    onOpenDetail: () -> Unit,
) {
    val colors = AppTheme.colors
    val uploadTimeText = remember(file.uploadTime) { file.uploadTime?.let(::formatListTime) ?: "-" }
    val durationText = remember(file.isVideo, file.durationSeconds) {
        if (file.isVideo) formatVideoDuration(file.durationSeconds) else null
    }
    val fileSizeText = remember(file.isDirectory, file.size) {
        if (!file.isDirectory) formatFileSize(file.size) else null
    }
    Card(
        modifier = Modifier.combinedClickable(onClick = onOpen, onLongClick = onLongSelect),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = colors.elevatedSurface),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (selectionMode) Checkbox(checked = selected, onCheckedChange = { onSelect() })
            NetDiskFileLeadingVisual(file = file)

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = (if (file.isPinned) "置顶 · " else "") + file.n.ifBlank { LABEL_UNNAMED },
                    color = colors.textPrimary,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = uploadTimeText,
                        modifier = Modifier.weight(1f),
                        color = colors.textTertiary,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (durationText != null) {
                        Text(
                            text = durationText,
                            color = colors.textTertiary,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (fileSizeText != null) {
                        Text(
                            text = fileSizeText,
                            color = colors.textTertiary,
                            style = MaterialTheme.typography.bodySmall,
                            textAlign = TextAlign.End,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            if (file.isStarred) {
                Icon(
                    imageVector = Icons.Rounded.Star,
                    contentDescription = "已收藏",
                    tint = Palette.tungsten,
                    modifier = Modifier.size(20.dp),
                )
            }

            IconButton(
                onClick = onOpenDetail,
                modifier = Modifier.size(34.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Info,
                    contentDescription = "详情",
                    tint = colors.textTertiary,
                )
            }
        }
    }
}

@Composable
internal fun NetDiskWaterfallFileCard(
    file: NetDiskFile,
    selected: Boolean,
    selectionMode: Boolean,
    onSelect: () -> Unit,
    onLongSelect: () -> Unit,
    favoriteUpdating: Boolean,
    deleting: Boolean,
    classifying: Boolean,
    onOpen: () -> Unit,
    onToggleFavorite: () -> Unit,
    onDelete: () -> Unit,
    onClassify: () -> Unit,
    onOpenDetail: () -> Unit,
) {
    val colors = AppTheme.colors
    Card(
        modifier = Modifier.combinedClickable(onClick = onOpen, onLongClick = onLongSelect),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = colors.elevatedSurface),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (selectionMode) Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(checked = selected, onCheckedChange = { onSelect() }); Text("选择", color = colors.textSecondary) }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 10f)
                    .background(Color.Black),
            ) {
                val thumbnail = file.thumbnail?.cleanThumbnailUrl()?.takeIf { file.isVideo && it.isUrlLike() }
                if (thumbnail != null) {
                    AsyncImage(
                        model = thumbnail,
                        contentDescription = file.typeLabel(),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(colors.surfaceVariant),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = file.typeIcon(),
                            contentDescription = file.typeLabel(),
                            tint = file.typeTint(),
                            modifier = Modifier.size(34.dp),
                        )
                    }
                }

                if (file.isVideo) {
                    NetDiskMediaOverlayLabel(
                        text = formatVideoDuration(file.durationSeconds),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(6.dp),
                    )
                }
            }

            Column(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Text(
                    text = (if (file.isPinned) "置顶 · " else "") + file.n.ifBlank { LABEL_UNNAMED },
                    color = colors.textPrimary,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = file.uploadTime?.let(::formatListTime) ?: "-",
                        modifier = Modifier.weight(1f),
                        color = colors.textTertiary,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!file.isDirectory) {
                        Text(
                            text = formatFileSize(file.size),
                            color = colors.textTertiary,
                            style = MaterialTheme.typography.bodySmall,
                            textAlign = TextAlign.End,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    NetDiskCardIconButton(
                        modifier = Modifier.weight(1f),
                        icon = if (file.isStarred) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        contentDescription = if (file.isStarred) "取消收藏" else "收藏",
                        onClick = onToggleFavorite,
                        enabled = !favoriteUpdating,
                        containerColor = if (file.isStarred) colors.dangerSoft else colors.surfaceVariant,
                        contentColor = if (file.isStarred) colors.danger else colors.textPrimary,
                    )
                    NetDiskCardIconButton(
                        modifier = Modifier.weight(1f),
                        icon = Icons.Rounded.LocalFlorist,
                        contentDescription = "分类",
                        onClick = onClassify,
                        enabled = !classifying,
                        containerColor = colors.accentSoft,
                        contentColor = colors.accentText,
                    )
                    NetDiskCardIconButton(
                        modifier = Modifier.weight(1f),
                        icon = Icons.Rounded.Delete,
                        contentDescription = "删除",
                        onClick = onDelete,
                        enabled = !deleting,
                        containerColor = colors.dangerSoft,
                        contentColor = colors.textPrimary,
                    )
                    NetDiskCardIconButton(
                        modifier = Modifier.weight(1f),
                        icon = Icons.Outlined.Info,
                        contentDescription = "详情",
                        onClick = onOpenDetail,
                        containerColor = colors.surfaceVariant,
                        contentColor = colors.textPrimary,
                    )
                }
            }
        }
    }
}

@Composable
private fun NetDiskMediaOverlayLabel(
    text: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        color = Color.Black.copy(alpha = 0.58f),
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
            color = Color.White,
            style = MaterialTheme.typography.labelSmall,
            fontSize = 10.sp,
            maxLines = 1,
        )
    }
}

@Composable
private fun NetDiskCardIconButton(
    modifier: Modifier = Modifier,
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    containerColor: Color = Color.Unspecified,
    contentColor: Color = Color.Unspecified,
) {
    val colors = AppTheme.colors
    val resolvedContainerColor = if (containerColor == Color.Unspecified) colors.surfaceVariant else containerColor
    val resolvedContentColor = if (contentColor == Color.Unspecified) colors.textPrimary else contentColor
    FilledTonalButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(34.dp),
        shape = RoundedCornerShape(10.dp),
        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
        colors = ButtonDefaults.filledTonalButtonColors(
            containerColor = resolvedContainerColor,
            contentColor = resolvedContentColor,
            disabledContainerColor = resolvedContainerColor.copy(alpha = 0.45f),
            disabledContentColor = resolvedContentColor.copy(alpha = 0.45f),
        ),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            modifier = Modifier.size(16.dp),
        )
    }
}

@Composable
private fun NetDiskFileLeadingVisual(
    file: NetDiskFile,
) {
    val thumbnail = file.thumbnail?.cleanThumbnailUrl()?.takeIf { file.isVideo && it.isUrlLike() }
    if (thumbnail != null) {
        AsyncImage(
            model = thumbnail,
            contentDescription = file.typeLabel(),
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(width = 42.dp, height = 28.dp)
                .background(Color.Black, RoundedCornerShape(6.dp))
                .clip(RoundedCornerShape(6.dp)),
        )
    } else {
        Icon(
            imageVector = file.typeIcon(),
            contentDescription = file.typeLabel(),
            tint = file.typeTint(),
            modifier = Modifier.size(28.dp),
        )
    }
}

@Composable
internal fun NetDiskLoadingCard() {
    val colors = AppTheme.colors
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = colors.borderSubtle),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.45f)
                    .height(16.dp)
                    .background(colors.placeholderSurface, RoundedCornerShape(999.dp)),
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.32f)
                    .height(12.dp)
                    .background(colors.surfaceVariant, RoundedCornerShape(999.dp)),
            )
        }
    }
}

@Composable
internal fun NetDiskWaterfallLoadingCard() {
    val colors = AppTheme.colors
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = colors.borderSubtle),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 10f)
                    .background(colors.placeholderSurface),
            )
            Column(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.86f)
                        .height(14.dp)
                        .background(colors.placeholderSurface, RoundedCornerShape(999.dp)),
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.56f)
                        .height(12.dp)
                        .background(colors.surfaceVariant, RoundedCornerShape(999.dp)),
                )
                Box(
                    modifier = Modifier
                        .width(78.dp)
                        .height(24.dp)
                        .background(colors.surfaceVariant, RoundedCornerShape(999.dp)),
                )
            }
        }
    }
}

@Composable
internal fun NetDiskLoadingMoreIndicator() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        CircularProgressIndicator()
    }
}

@Composable
internal fun NetDiskEmptyState(errorMessage: String?) {
    val colors = AppTheme.colors
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = colors.surface),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = LABEL_EMPTY,
                color = colors.textPrimary,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = errorMessage ?: LABEL_EMPTY_HINT,
                color = colors.textTertiary,
            )
        }
    }
}

private fun NetDiskFile.typeLabel(): String {
    if (isDirectory) return LABEL_FOLDER
    if (isVideo) return LABEL_VIDEO
    return suffix?.uppercase(Locale.getDefault()) ?: fileType?.uppercase(Locale.getDefault()) ?: LABEL_FILE
}

private fun NetDiskFile.typeIcon(): ImageVector {
    if (isDirectory) return Icons.Rounded.Folder
    return when {
        isVideo -> Icons.Rounded.VideoLibrary
        suffix.equals("jpg", ignoreCase = true) ||
            suffix.equals("jpeg", ignoreCase = true) ||
            suffix.equals("png", ignoreCase = true) ||
            suffix.equals("gif", ignoreCase = true) ||
            suffix.equals("webp", ignoreCase = true) -> Icons.Rounded.Image
        suffix.equals("mp3", ignoreCase = true) ||
            suffix.equals("flac", ignoreCase = true) ||
            suffix.equals("wav", ignoreCase = true) -> Icons.Rounded.MusicNote
        suffix.equals("pdf", ignoreCase = true) ||
            suffix.equals("doc", ignoreCase = true) ||
            suffix.equals("docx", ignoreCase = true) ||
            suffix.equals("txt", ignoreCase = true) -> Icons.Rounded.Description
        suffix.equals("mp4", ignoreCase = true) ||
            suffix.equals("mkv", ignoreCase = true) ||
            suffix.equals("avi", ignoreCase = true) -> Icons.Rounded.Movie
        else -> Icons.Rounded.InsertDriveFile
    }
}

private fun NetDiskFile.typeTint(): Color {
    return when {
        // 对应 Web 端 files.vue 的 .k-folder / .k-video / .k-image / .k-audio / .k-file。
        isDirectory -> Palette.tungsten
        isVideo -> Palette.kindVideo
        suffix.equals("jpg", ignoreCase = true) ||
            suffix.equals("jpeg", ignoreCase = true) ||
            suffix.equals("png", ignoreCase = true) ||
            suffix.equals("gif", ignoreCase = true) ||
            suffix.equals("webp", ignoreCase = true) -> Palette.jade
        suffix.equals("mp3", ignoreCase = true) ||
            suffix.equals("flac", ignoreCase = true) ||
            suffix.equals("wav", ignoreCase = true) -> Palette.kindAudio
        else -> Palette.muted
    }
}

private fun formatTimestamp(timestamp: Long): String {
    return runCatching {
        val millis = if (timestamp < 10_000_000_000L) timestamp * 1000 else timestamp
        Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).format(FULL_DATE_TIME_FORMATTER)
    }.getOrDefault(timestamp.toString())
}

private fun formatListTime(timestamp: Long): String {
    return runCatching {
        val zoneId = ZoneId.systemDefault()
        val millis = if (timestamp < 10_000_000_000L) timestamp * 1000 else timestamp
        val dateTime = Instant.ofEpochMilli(millis).atZone(zoneId)
        val now = Instant.now().atZone(zoneId)
        val formatter = when {
            dateTime.toLocalDate() == now.toLocalDate() -> TIME_ONLY_FORMATTER
            dateTime.year == now.year -> MONTH_DAY_TIME_FORMATTER
            else -> FULL_DATE_TIME_FORMATTER
        }
        dateTime.format(formatter)
    }.getOrDefault(formatTimestamp(timestamp))
}

private fun formatFileSize(size: Long): String {
    if (size <= 0L) return "-"
    var value = size.toDouble()
    var unitIndex = 0
    while (value >= 1024 && unitIndex < FILE_SIZE_UNITS.lastIndex) {
        value /= 1024
        unitIndex++
    }
    return if (unitIndex == 0) {
        "${value.toLong()} ${FILE_SIZE_UNITS[unitIndex]}"
    } else {
        String.format(Locale.getDefault(), "%.2f %s", value, FILE_SIZE_UNITS[unitIndex])
    }
}

private fun formatVideoDuration(durationSeconds: Long?): String {
    val totalSeconds = durationSeconds?.coerceAtLeast(0L) ?: 0L
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return String.format(Locale.getDefault(), "%02d:%02d:%02d", hours, minutes, seconds)
}

private fun String.isUrlLike(): Boolean {
    return startsWith("http://", ignoreCase = true) || startsWith("https://", ignoreCase = true)
}

private fun String.cleanThumbnailUrl(): String {
    return substringBefore("?")
}
