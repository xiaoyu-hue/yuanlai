package yuanlai.app.core.designsystem

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

/** 正文对比度不低于 4.5:1，大字与图标不低于 3:1（设计系统文档 2.4）。 */
class ContrastTest {
    private fun luminance(color: Color): Double {
        fun channel(value: Float): Double {
            val v = value.toDouble()
            return if (v <= 0.03928) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(color.red) +
            0.7152 * channel(color.green) +
            0.0722 * channel(color.blue)
    }

    private fun ratio(
        foreground: Color,
        background: Color,
    ): Double {
        val lighter = maxOf(luminance(foreground), luminance(background))
        val darker = minOf(luminance(foreground), luminance(background))
        return (lighter + 0.05) / (darker + 0.05)
    }

    private fun assertBody(
        name: String,
        fg: Color,
        bg: Color,
    ) {
        val value = ratio(fg, bg)
        assertTrue("$name 对比度 $value 低于 4.5", value >= 4.5)
    }

    @Test
    fun lightThemeBodyContrast() {
        val scheme = YuanlaiLightColorScheme
        assertBody("onBackground/background", scheme.onBackground, scheme.background)
        assertBody("onSurface/surface", scheme.onSurface, scheme.surface)
        assertBody("onSurfaceVariant/surface", scheme.onSurfaceVariant, scheme.surface)
        assertBody("onSurfaceVariant/background", scheme.onSurfaceVariant, scheme.background)
        assertBody("onPrimary/primary", scheme.onPrimary, scheme.primary)
        assertBody("onPrimaryContainer/primaryContainer", scheme.onPrimaryContainer, scheme.primaryContainer)
        assertBody("onSecondary/secondary", scheme.onSecondary, scheme.secondary)
        assertBody("primary/background", scheme.primary, scheme.background)
        assertBody("error/background", scheme.error, scheme.background)
        assertBody("success/background", LightExtendedColors.success, scheme.background)
        assertBody("warning/background", LightExtendedColors.warning, scheme.background)
    }

    @Test
    fun darkThemeBodyContrast() {
        val scheme = YuanlaiDarkColorScheme
        assertBody("onBackground/background", scheme.onBackground, scheme.background)
        assertBody("onSurface/surface", scheme.onSurface, scheme.surface)
        assertBody("onSurfaceVariant/surface", scheme.onSurfaceVariant, scheme.surface)
        assertBody("onSurfaceVariant/background", scheme.onSurfaceVariant, scheme.background)
        assertBody("onPrimary/primary", scheme.onPrimary, scheme.primary)
        assertBody("onPrimaryContainer/primaryContainer", scheme.onPrimaryContainer, scheme.primaryContainer)
        assertBody("onSecondary/secondary", scheme.onSecondary, scheme.secondary)
        assertBody("primary/background", scheme.primary, scheme.background)
        assertBody("error/background", scheme.error, scheme.background)
        assertBody("success/background", DarkExtendedColors.success, scheme.background)
        assertBody("warning/background", DarkExtendedColors.warning, scheme.background)
    }

    @Test
    fun spacingAndShapeLadders() {
        assertTrue(YuanlaiSpacing.minTouchTarget.value >= 48f)
        assertTrue(YuanlaiMotion.MICRO_MS < YuanlaiMotion.SMALL_MS)
        assertTrue(YuanlaiMotion.EXIT_MS < YuanlaiMotion.PAGE_MS)
    }

    @Test
    fun themeModeResolution() {
        assertTrue(ThemeMode.LIGHT.resolveDark(systemDark = true) == false)
        assertTrue(ThemeMode.DARK.resolveDark(systemDark = false))
        assertTrue(ThemeMode.SYSTEM.resolveDark(systemDark = true))
        assertTrue(ThemeMode.fromStored(null) == ThemeMode.SYSTEM)
        assertTrue(ThemeMode.fromStored("DARK") == ThemeMode.DARK)
        assertTrue(ThemeMode.fromStored("未知值") == ThemeMode.SYSTEM)
    }
}
