package com.zhumeng.fake115.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.dp

// Material 组件（按钮、开关、输入框、导航栏）统一使用放映室配色，不再跟随壁纸动态取色。
private val ScreeningRoomColorScheme = darkColorScheme(
    primary = Palette.tungsten,
    onPrimary = Palette.tungstenInk,
    primaryContainer = Palette.tungstenSoft,
    onPrimaryContainer = Palette.tungsten,
    inversePrimary = Palette.tungstenInk,
    secondary = Palette.paper2,
    onSecondary = Palette.ink,
    secondaryContainer = Palette.raised2,
    onSecondaryContainer = Palette.paper,
    tertiary = Palette.mist,
    onTertiary = Palette.ink,
    tertiaryContainer = Palette.mistSoft,
    onTertiaryContainer = Palette.mist,
    background = Palette.ink,
    onBackground = Palette.paper,
    surface = Palette.panel,
    onSurface = Palette.paper,
    surfaceVariant = Palette.raised,
    onSurfaceVariant = Palette.muted,
    surfaceTint = Palette.panel,
    surfaceDim = Palette.inkDeep,
    surfaceBright = Palette.raised2,
    surfaceContainerLowest = Palette.inkDeep,
    surfaceContainerLow = Palette.ink,
    surfaceContainer = Palette.panel,
    surfaceContainerHigh = Palette.raised,
    surfaceContainerHighest = Palette.raised2,
    inverseSurface = Palette.paper,
    inverseOnSurface = Palette.ink,
    error = Palette.ember,
    onError = Palette.ink,
    errorContainer = Palette.emberSoft,
    onErrorContainer = Palette.ember,
    outline = Palette.lineStrong,
    outlineVariant = Palette.line,
    scrim = Palette.inkDeep,
)

// 对应 Web 端 --r-xs / --r-sm / --r-md / --r-lg / --r-xl。
private val ScreeningRoomShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(9.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(22.dp),
)

@Composable
fun Fake115Theme(
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(
        LocalAppColors provides appColors(),
    ) {
        MaterialTheme(
            colorScheme = ScreeningRoomColorScheme,
            shapes = ScreeningRoomShapes,
            typography = Typography,
            content = content,
        )
    }
}
