package com.zhumeng.fake115.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.zhumeng.fake115.ui.theme.AppTheme

// 票根形状：两侧中点各挖一个半圆缺口，对应 Web 端 theme.css 的 .ticket。
private class TicketShape(
    private val notch: Dp,
    private val corner: Dp,
) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val notchPx = with(density) { notch.toPx() }
        val cornerPx = with(density) { corner.toPx() }
        val body = Path().apply {
            addRoundRect(RoundRect(Rect(Offset.Zero, size), CornerRadius(cornerPx)))
        }
        val notches = Path().apply {
            addOval(Rect(Offset(0f, size.height / 2), notchPx))
            addOval(Rect(Offset(size.width, size.height / 2), notchPx))
        }
        return Outline.Generic(Path.combine(PathOperation.Difference, body, notches))
    }
}

// 番号标签：钨丝灯琥珀底、深色字，是 Web 与 App 共同的标志性元素。
@Composable
fun TicketTag(
    text: String,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val colors = AppTheme.colors
    val fontSize: TextUnit = if (compact) 10.sp else 12.sp
    Text(
        text = text,
        modifier = modifier
            .background(colors.accent, TicketShape(notch = if (compact) 3.dp else 4.dp, corner = 3.dp))
            .padding(horizontal = if (compact) 7.dp else 9.dp, vertical = if (compact) 3.dp else 4.dp),
        color = colors.accentInk,
        fontSize = fontSize,
        lineHeight = fontSize,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.02.em,
        maxLines = 1,
    )
}
