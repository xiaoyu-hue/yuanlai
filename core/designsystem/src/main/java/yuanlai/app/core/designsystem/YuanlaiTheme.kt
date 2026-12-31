package yuanlai.app.core.designsystem

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf

/** 外观三档：浅色、深色、跟随系统。 */
enum class ThemeMode {
    LIGHT,
    DARK,
    SYSTEM,
    ;

    fun resolveDark(systemDark: Boolean): Boolean =
        when (this) {
            LIGHT -> false
            DARK -> true
            SYSTEM -> systemDark
        }

    companion object {
        fun fromStored(value: String?): ThemeMode = entries.firstOrNull { it.name == value } ?: SYSTEM
    }
}

val LocalExtendedColors = staticCompositionLocalOf { LightExtendedColors }

@Composable
fun YuanlaiTheme(
    mode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit,
) {
    val dark = mode.resolveDark(isSystemInDarkTheme())
    CompositionLocalProvider(
        LocalExtendedColors provides if (dark) DarkExtendedColors else LightExtendedColors,
    ) {
        MaterialTheme(
            colorScheme = if (dark) YuanlaiDarkColorScheme else YuanlaiLightColorScheme,
            typography = YuanlaiTypography,
            shapes = YuanlaiShapes.material,
            content = content,
        )
    }
}
