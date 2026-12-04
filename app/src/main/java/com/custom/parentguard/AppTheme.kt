package com.custom.parentguard

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 统一原生适老设计令牌（v9.0.1 去 AI 味视觉体系）：
 * - 对标微信关怀模式、HyperOS/OriginOS 系统工具与工信部《APP 适老化通用设计规范》；
 * - 完整覆盖 Material 3 全部表面与容器色槽，彻底消除默认淡紫（#ECE6F0 / #E8DEF8）泄漏。
 */
object UiTokens {
    val PageBg = Color(0xFFF5F6F8)
    val CardBg = Color(0xFFFFFFFF)
    val CardBorder = Color(0xFFE6E8EC)
    val Divider = Color(0xFFEEEFF2)
    val NeutralWell = Color(0xFFF2F3F5)

    val TextPrimary = Color(0xFF181A1F)
    val TextSecondary = Color(0xFF5A606A)
    val TextMuted = Color(0xFF8A919C)

    val Brand = Color(0xFF07A353)
    val BrandDark = Color(0xFF067A3E)
    val BrandSoft = Color(0xFFEDF8F2)

    val AccentBlue = Color(0xFF1A66E5)

    val Warn = Color(0xFFC25E00)
    val WarnSoft = Color(0xFFFFF5EB)
    val WarnBorder = Color(0xFFF5D0A9)

    val Danger = Color(0xFFD12929)
    val DangerDark = Color(0xFF9F1D1D)
    val DangerSoft = Color(0xFFFDF2F2)
    val DangerBorder = Color(0xFFF5C2C2)

    val CardRadius = 16.dp
    val ButtonRadius = 14.dp
    val PillRadius = 12.dp

    val ColorScheme = lightColorScheme(
        primary = Brand,
        onPrimary = Color.White,
        primaryContainer = BrandSoft,
        onPrimaryContainer = BrandDark,
        secondary = BrandDark,
        onSecondary = Color.White,
        secondaryContainer = BrandSoft,
        onSecondaryContainer = BrandDark,
        tertiary = AccentBlue,
        onTertiary = Color.White,
        tertiaryContainer = Color(0xFFEBF2FE),
        onTertiaryContainer = AccentBlue,
        background = PageBg,
        onBackground = TextPrimary,
        surface = CardBg,
        onSurface = TextPrimary,
        surfaceVariant = NeutralWell,
        onSurfaceVariant = TextSecondary,
        surfaceTint = Color.Transparent,
        surfaceContainerLowest = CardBg,
        surfaceContainerLow = PageBg,
        surfaceContainer = CardBg,
        surfaceContainerHigh = CardBg,
        surfaceContainerHighest = NeutralWell,
        outline = CardBorder,
        outlineVariant = Divider,
        error = Danger,
        onError = Color.White,
        errorContainer = DangerSoft,
        onErrorContainer = DangerDark
    )
}

@Composable
fun NativeCard(
    modifier: Modifier = Modifier,
    containerColor: Color = UiTokens.CardBg,
    borderColor: Color = UiTokens.CardBorder,
    borderWidth: Dp = 1.dp,
    cornerRadius: Dp = UiTokens.CardRadius,
    contentPadding: Dp = 16.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(cornerRadius),
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = BorderStroke(borderWidth, borderColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(modifier = Modifier.padding(contentPadding), content = content)
    }
}
