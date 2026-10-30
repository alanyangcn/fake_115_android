package com.zhumeng.fake115.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/*
 * 与 Web 端（nuxthub-115driver/app/assets/css/theme.css）共用的“放映室”设计体系：
 * 暖调墨色背景，钨丝灯琥珀色作为唯一强调色，界面安静克制，让封面成为主角。
 */
object Palette {
    // Surfaces
    val ink = Color(0xFF15121A)
    val inkDeep = Color(0xFF0F0D13)
    val panel = Color(0xFF1C1922)
    val raised = Color(0xFF25212C)
    val raised2 = Color(0xFF2E2936)
    val line = Color(0x14F0E4D8)
    val lineStrong = Color(0x26F0E4D8)

    // Text
    val paper = Color(0xFFF1EBE4)
    val paper2 = Color(0xFFC9BFC4)
    val muted = Color(0xFF968C99)
    val faint = Color(0xFF6B6370)

    // Accent: tungsten
    val tungsten = Color(0xFFF2B153)
    val tungstenHover = Color(0xFFF7C172)
    val tungstenInk = Color(0xFF2A1A05)
    val tungstenSoft = Color(0x21F2B153)
    val tungstenLine = Color(0x6BF2B153)

    // Status
    val ember = Color(0xFFEE6A5A)
    val emberSoft = Color(0x21EE6A5A)
    val jade = Color(0xFF5AC79C)
    val jadeSoft = Color(0x215AC79C)
    val mist = Color(0xFF8FB6E6)
    val mistSoft = Color(0x218FB6E6)

    // File kinds (files.vue .k-*)
    val kindVideo = Color(0xFFE48AB0)
    val kindAudio = Color(0xFFB79CF0)
    val kindArchive = Color(0xFFD6A46E)
}

@Immutable
data class AppColors(
    val appBackground: Color,
    val topBar: Color,
    val elevatedSurface: Color,
    val surface: Color,
    val surfaceVariant: Color,
    val surfaceOverlay: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    val textFaint: Color,
    val accent: Color,
    val accentSoft: Color,
    val accentText: Color,
    val accentInk: Color,
    val accentLine: Color,
    val danger: Color,
    val dangerSoft: Color,
    val success: Color,
    val successSoft: Color,
    val info: Color,
    val infoSoft: Color,
    val borderSubtle: Color,
    val borderStrong: Color,
    val inputBackground: Color,
    val placeholderSurface: Color,
)

private val ScreeningRoomColors = AppColors(
    appBackground = Palette.ink,
    topBar = Palette.inkDeep,
    elevatedSurface = Palette.raised,
    surface = Palette.panel,
    surfaceVariant = Palette.raised,
    surfaceOverlay = Color(0xB315121A),
    textPrimary = Palette.paper,
    textSecondary = Palette.paper2,
    textTertiary = Palette.muted,
    textFaint = Palette.faint,
    accent = Palette.tungsten,
    accentSoft = Palette.tungstenSoft,
    accentText = Palette.tungsten,
    accentInk = Palette.tungstenInk,
    accentLine = Palette.tungstenLine,
    danger = Palette.ember,
    dangerSoft = Palette.emberSoft,
    success = Palette.jade,
    successSoft = Palette.jadeSoft,
    info = Palette.mist,
    infoSoft = Palette.mistSoft,
    borderSubtle = Palette.line,
    borderStrong = Palette.lineStrong,
    inputBackground = Palette.inkDeep,
    placeholderSurface = Palette.raised2,
)

// Web 端只有暗色主题，App 保持一致，不随系统切换。
internal val LocalAppColors = staticCompositionLocalOf { ScreeningRoomColors }

internal fun appColors(): AppColors = ScreeningRoomColors

object AppTheme {
    val colors: AppColors
        @Composable
        @ReadOnlyComposable
        get() = LocalAppColors.current
}
