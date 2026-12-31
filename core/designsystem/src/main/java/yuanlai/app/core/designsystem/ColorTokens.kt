package yuanlai.app.core.designsystem

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

/**
 * 颜色令牌单一数据源，数值与 docs/04-UI-UX-DESIGN-SYSTEM.md 第 2.1-2.3 节一致。
 * 业务代码禁止散落裸色值，只能引用语义令牌或 MaterialTheme.colorScheme。
 */
object YuanlaiPalette {
    // 基础色板
    val Paper50 = Color(0xFFFAF7F0)
    val Paper100 = Color(0xFFF4EEE2)
    val Paper200 = Color(0xFFE9E0CF)
    val Ink900 = Color(0xFF1E1B16)
    val Ink600 = Color(0xFF5C554A)
    val Cinnabar600 = Color(0xFFB73724)
    val Cinnabar100 = Color(0xFFF9E2DC)
    val Cinnabar300 = Color(0xFFE07A63)
    val Teal700 = Color(0xFF315C5B)
    val Teal300 = Color(0xFF8FC1BC)
    val Gold700 = Color(0xFF8A6414)
    val Gold400 = Color(0xFFE3B341)
    val Gold100 = Color(0xFFF6E8C3)
    val Night900 = Color(0xFF0D1420)
    val Night800 = Color(0xFF141D2C)
    val Night700 = Color(0xFF1C2839)
    val Night600 = Color(0xFF2E3B4F)
    val Bone100 = Color(0xFFE9E4D8)
    val Bone300 = Color(0xFFA9B0BC)
}

/** 语义颜色中 Material 3 色彩方案未覆盖的扩展令牌。 */
data class YuanlaiExtendedColors(
    val success: Color,
    val warning: Color,
    val skeleton: Color,
)

val LightExtendedColors =
    YuanlaiExtendedColors(
        success = Color(0xFF2E6B34),
        warning = Color(0xFF8A5A00),
        skeleton = Color(0xFFF4EEE2),
    )

val DarkExtendedColors =
    YuanlaiExtendedColors(
        success = Color(0xFF9BD3A4),
        warning = Color(0xFFE8C47A),
        skeleton = Color(0xFF182435),
    )

val YuanlaiLightColorScheme =
    lightColorScheme(
        primary = YuanlaiPalette.Cinnabar600,
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = YuanlaiPalette.Cinnabar100,
        onPrimaryContainer = Color(0xFF6E1D10),
        secondary = YuanlaiPalette.Teal700,
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFDCE9E6),
        onSecondaryContainer = Color(0xFF17302F),
        tertiary = YuanlaiPalette.Gold700,
        onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = YuanlaiPalette.Gold100,
        onTertiaryContainer = Color(0xFF4A3603),
        background = YuanlaiPalette.Paper50,
        onBackground = YuanlaiPalette.Ink900,
        surface = Color(0xFFFFFDF8),
        onSurface = YuanlaiPalette.Ink900,
        surfaceVariant = Color(0xFFF1EADF),
        onSurfaceVariant = YuanlaiPalette.Ink600,
        surfaceContainer = YuanlaiPalette.Paper100,
        outline = Color(0xFFD8D0C2),
        outlineVariant = YuanlaiPalette.Paper200,
        error = Color(0xFFB3261E),
        onError = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFF9DEDC),
        onErrorContainer = Color(0xFF5C1410),
        scrim = YuanlaiPalette.Ink900.copy(alpha = 0.40f),
    )

val YuanlaiDarkColorScheme =
    darkColorScheme(
        primary = YuanlaiPalette.Gold400,
        onPrimary = Color(0xFF241A02),
        primaryContainer = Color(0xFF4A3A10),
        onPrimaryContainer = YuanlaiPalette.Gold100,
        secondary = YuanlaiPalette.Teal300,
        onSecondary = Color(0xFF0B2422),
        secondaryContainer = Color(0xFF1E3A38),
        onSecondaryContainer = Color(0xFFC9E6E2),
        tertiary = YuanlaiPalette.Cinnabar300,
        onTertiary = Color(0xFF3A1409),
        tertiaryContainer = Color(0xFF4A241C),
        onTertiaryContainer = Color(0xFFF9E2DC),
        background = YuanlaiPalette.Night900,
        onBackground = YuanlaiPalette.Bone100,
        surface = YuanlaiPalette.Night800,
        onSurface = YuanlaiPalette.Bone100,
        surfaceVariant = YuanlaiPalette.Night700,
        onSurfaceVariant = YuanlaiPalette.Bone300,
        surfaceContainer = Color(0xFF182435),
        outline = YuanlaiPalette.Night600,
        outlineVariant = Color(0xFF223048),
        error = Color(0xFFF2B8B5),
        onError = Color(0xFF5C1410),
        errorContainer = Color(0xFF5C1D18),
        onErrorContainer = Color(0xFFF9DEDC),
        scrim = Color(0xFF000000).copy(alpha = 0.55f),
    )
