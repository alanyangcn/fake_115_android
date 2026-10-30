package com.zhumeng.fake115.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

// 对应 Web 端：正文 14px，标题粗体并收紧字距（letter-spacing: -0.02em）。
private val Default = Typography()

val Typography = Typography(
    headlineSmall = Default.headlineSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.02).em),
    titleLarge = Default.titleLarge.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.02).em),
    titleMedium = Default.titleMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp),
    titleSmall = Default.titleSmall.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 24.sp, letterSpacing = 0.sp),
    bodyMedium = Default.bodyMedium.copy(fontSize = 14.sp, lineHeight = 21.sp, letterSpacing = 0.sp),
    labelLarge = Default.labelLarge.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp),
)
