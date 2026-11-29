package com.zhumeng.fake115.ui.player

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.os.BatteryManager
import androidx.annotation.OptIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CropFree
import androidx.compose.material.icons.rounded.FitScreen
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.zhumeng.fake115.ui.theme.Palette
import java.time.LocalTime
import java.time.format.DateTimeFormatter

internal const val PLAYER_PROGRESS_PREFS = "player_progress"
internal const val PROGRESS_POSITION_PREFIX = "position:"
internal const val PROGRESS_UPDATED_AT_PREFIX = "updated_at:"
internal const val MAX_PROGRESS_ENTRIES = 200
internal const val RESUME_MIN_DURATION_MS = 60_000L
internal const val RESUME_MIN_POSITION_MS = 10_000L
internal const val RESUME_END_CLEAR_WINDOW_MS = 15_000L
internal const val PROGRESS_SAVE_INTERVAL_MS = 5_000L
internal const val PLAYBACK_RETRY_LIMIT = 2
internal const val PLAYBACK_RETRY_DELAY_MS = 1_200L
internal const val MAX_AUTO_RE_RESOLVE_COUNT = 2
internal const val CLOCK_POLL_INTERVAL_MS = 15_000L

internal fun progressPositionKey(progressKey: String): String = "$PROGRESS_POSITION_PREFIX$progressKey"

internal fun progressUpdatedAtKey(progressKey: String): String = "$PROGRESS_UPDATED_AT_PREFIX$progressKey"

internal fun selectStaleProgressKeysToRemove(
    allEntries: Map<String, *>,
    maxEntries: Int = MAX_PROGRESS_ENTRIES,
    protectedProgressKey: String? = null,
): Set<String> {
    val limit = maxEntries.coerceAtLeast(1)
    val activeKeys = mutableListOf<Pair<String, Long>>()
    val positionProgressKeys = HashSet<String>()
    val orphanUpdatedKeys = mutableSetOf<String>()

    for ((key, _) in allEntries) {
        if (key.startsWith(PROGRESS_POSITION_PREFIX)) {
            val progressKey = key.removePrefix(PROGRESS_POSITION_PREFIX)
            positionProgressKeys.add(progressKey)
            val updatedAt = (allEntries[progressUpdatedAtKey(progressKey)] as? Number)?.toLong() ?: 0L
            activeKeys.add(progressKey to updatedAt)
        }
    }

    for (key in allEntries.keys) {
        if (key.startsWith(PROGRESS_UPDATED_AT_PREFIX)) {
            val progressKey = key.removePrefix(PROGRESS_UPDATED_AT_PREFIX)
            if (progressKey !in positionProgressKeys) {
                orphanUpdatedKeys.add(key)
            }
        }
    }

    val excess = activeKeys.size - limit
    if (excess <= 0) return orphanUpdatedKeys

    val toEvict = activeKeys
        .asSequence()
        .filter { (progressKey, _) -> progressKey != protectedProgressKey }
        .sortedWith(compareBy<Pair<String, Long>>({ it.second }, { it.first }))
        .take(excess)

    val keysToRemove = orphanUpdatedKeys.toMutableSet()
    for ((progressKey, _) in toEvict) {
        keysToRemove.add(progressPositionKey(progressKey))
        keysToRemove.add(progressUpdatedAtKey(progressKey))
    }
    return keysToRemove
}

internal object PlaybackProgressStore {
    fun read(prefs: SharedPreferences, progressKey: String): Long {
        if (progressKey.isBlank()) return 0L
        return prefs.getLong(progressPositionKey(progressKey), 0L).coerceAtLeast(0L)
    }

    fun clear(prefs: SharedPreferences, progressKey: String) {
        if (progressKey.isBlank()) return
        val positionKey = progressPositionKey(progressKey)
        val updatedAtKey = progressUpdatedAtKey(progressKey)
        if (!prefs.contains(positionKey) && !prefs.contains(updatedAtKey)) return
        prefs.edit()
            .remove(positionKey)
            .remove(updatedAtKey)
            .apply()
    }

    fun save(
        prefs: SharedPreferences,
        progressKey: String,
        positionMs: Long,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        if (progressKey.isBlank()) return
        val positionKey = progressPositionKey(progressKey)
        val updatedAtKey = progressUpdatedAtKey(progressKey)
        val editor = prefs.edit()
            .putLong(positionKey, positionMs)
            .putLong(updatedAtKey, nowMs)

        val snapshot = HashMap<String, Any?>(prefs.all).apply {
            put(positionKey, positionMs)
            put(updatedAtKey, nowMs)
        }
        val staleKeys = selectStaleProgressKeysToRemove(
            allEntries = snapshot,
            maxEntries = MAX_PROGRESS_ENTRIES,
            protectedProgressKey = progressKey,
        )
        staleKeys.forEach { editor.remove(it) }
        editor.apply()
    }
}

internal val playbackSpeeds = listOf(0.5f, 0.75f, 1f, 1.5f, 2f, 3f, 4f, 5f)
private val clockTimeFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

internal fun formatPlayerTime(timeMs: Long): String {
    val totalSeconds = (timeMs.coerceAtLeast(0L) / 1000).toInt()
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%02d:%02d".format(minutes, seconds)
    }
}

internal fun formatPlaybackSpeed(speed: Float): String {
    return if (speed % 1f == 0f) {
        "${speed.toInt()}x"
    } else {
        "${speed}x"
    }
}

internal fun currentTimeText(): String {
    return LocalTime.now().format(clockTimeFormatter)
}

internal fun readBatteryLevel(context: Context): Int {
    val batteryManager = context.getSystemService(BatteryManager::class.java)
    val level = batteryManager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
    if (level >= 0) return level
    val status = context.registerReceiver(
        null,
        IntentFilter(Intent.ACTION_BATTERY_CHANGED)
    )
    val currentLevel = status?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
    val scale = status?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
    return if (currentLevel >= 0 && scale > 0) ((currentLevel * 100f) / scale).toInt() else 100
}

internal fun batteryTint(level: Int): Color {
    return when {
        level <= 15 -> Palette.ember
        level <= 35 -> Palette.tungsten
        else -> Color.White
    }
}

internal fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}

internal fun isLikelyExpiredSignatureError(error: PlaybackException): Boolean {
    if (error.errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS) {
        val cause = error.cause
        if (cause is HttpDataSource.InvalidResponseCodeException) {
            return cause.responseCode in setOf(401, 403, 410)
        }
        return true
    }
    return false
}

internal fun formatPlaybackErrorMessage(error: PlaybackException): String {
    val cause = error.cause
    return when {
        isLikelyExpiredSignatureError(error) -> "播放链接已失效，请点击重试重新解析。"
        cause is HttpDataSource.InvalidResponseCodeException ->
            "视频流请求失败（HTTP ${cause.responseCode}），请重试。"
        error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
            error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
            "网络连接异常，请检查网络后重试。"
        else -> error.localizedMessage?.takeIf { it.isNotBlank() }?.let { "播放失败：$it" }
            ?: "播放失败，请重试。"
    }
}

internal enum class PlayerGestureTarget {
    Seek,
    Brightness,
    Volume,
}

@OptIn(UnstableApi::class)
internal enum class VideoResizeMode(
    val label: String,
    val playerViewMode: Int,
    val icon: ImageVector,
) {
    Fit(
        label = "Normal",
        playerViewMode = AspectRatioFrameLayout.RESIZE_MODE_FIT,
        icon = Icons.Rounded.FitScreen,
    ),
    Crop(
        label = "Tile",
        playerViewMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM,
        icon = Icons.Rounded.CropFree,
    ),
    Fill(
        label = "Stretch",
        playerViewMode = AspectRatioFrameLayout.RESIZE_MODE_FILL,
        icon = Icons.Rounded.OpenInFull,
    );

    fun next(): VideoResizeMode {
        val all = entries
        return all[(ordinal + 1) % all.size]
    }
}

@OptIn(UnstableApi::class)
@Composable
internal fun PlayerSurface(
    exoPlayer: ExoPlayer,
    resizeMode: Int,
    modifier: Modifier = Modifier,
) {
    AndroidView(
        factory = { viewContext ->
            PlayerView(viewContext).apply {
                player = exoPlayer
                useController = false
                this.resizeMode = resizeMode
                setShutterBackgroundColor(android.graphics.Color.BLACK)
                setBackgroundColor(android.graphics.Color.BLACK)
                setShowPreviousButton(false)
                setShowNextButton(false)
                setShowRewindButton(false)
                setShowFastForwardButton(false)
                setShowSubtitleButton(false)
            }
        },
        modifier = modifier,
        update = { playerView ->
            playerView.player = exoPlayer
            playerView.resizeMode = resizeMode
        }
    )
}
