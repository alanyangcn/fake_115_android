package com.zhumeng.fake115.ui.player

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.zhumeng.fake115.ui.theme.Palette

@Composable
internal fun PlaylistDialog(
    playlist: List<PlayerPlaylistItem>,
    currentIndex: Int,
    onDismiss: () -> Unit,
    onItemSelected: (Int) -> Unit,
    onFavoriteSelected: (Int) -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        val configuration = LocalConfiguration.current
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .clickable { onDismiss() },
            contentAlignment = Alignment.Center,
        ) {
            val horizontalPadding = if (configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) {
                maxWidth * 0.15f
            } else {
                maxWidth * 0.10f
            }
            val verticalPadding = if (configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) {
                maxHeight * 0.10f
            } else {
                maxHeight * 0.15f
            }

            Surface(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = horizontalPadding, vertical = verticalPadding)
                    .clickable { },
                shape = RoundedCornerShape(18.dp),
                color = Color(0xCC3A3A3A),
            ) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(vertical = 8.dp),
                ) {
                    itemsIndexed(playlist) { index, item ->
                        val selected = index == currentIndex
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onItemSelected(index) }
                                .background(
                                    if (selected) Color.White.copy(alpha = 0.14f) else Color.Transparent
                                )
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = item.title.ifBlank { item.deleteLabel },
                                modifier = Modifier.weight(1f),
                                color = Color.White,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            IconButton(
                                onClick = { onFavoriteSelected(index) },
                                modifier = Modifier.size(34.dp),
                            ) {
                                Icon(
                                    imageVector = if (item.isFavorite) {
                                        Icons.Rounded.Favorite
                                    } else {
                                        Icons.Rounded.FavoriteBorder
                                    },
                                    contentDescription = if (item.isFavorite) "取消收藏" else "收藏",
                                    tint = if (item.isFavorite) Palette.ember else Color.White,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun SpeedSelector(
    playbackSpeed: Float,
    showInlineSpeeds: Boolean,
    compact: Boolean,
    onPlaybackSpeedSelected: (Float) -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }

    if (showInlineSpeeds) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            playbackSpeeds.forEach { speed ->
                val selected = kotlin.math.abs(speed - playbackSpeed) < 0.01f
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (selected) Color.White.copy(alpha = 0.24f) else Color.White.copy(alpha = 0.08f),
                    modifier = Modifier
                        .size(width = 44.dp, height = 32.dp)
                        .clickable { onPlaybackSpeedSelected(speed) },
                ) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = formatPlaybackSpeed(speed),
                            color = Color.White,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        )
                    }
                }
            }
        }
    } else {
        Box {
            PlayerBottomControlButton(
                onClick = { menuExpanded = true },
                size = if (compact) 36.dp else 42.dp,
            ) {
                Text(
                    text = formatPlaybackSpeed(playbackSpeed),
                    color = Color.White,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Medium,
                    fontSize = if (compact) 12.sp else 14.sp,
                )
            }
            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false },
            ) {
                playbackSpeeds.forEach { speed ->
                    DropdownMenuItem(
                        text = { Text(formatPlaybackSpeed(speed)) },
                        onClick = {
                            menuExpanded = false
                            onPlaybackSpeedSelected(speed)
                        },
                    )
                }
            }
        }
    }
}
