package yuanlai.app.core.designsystem.components

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.tooling.preview.Preview
import yuanlai.app.core.designsystem.ThemeMode
import yuanlai.app.core.designsystem.YuanlaiIconSize
import yuanlai.app.core.designsystem.YuanlaiShapes
import yuanlai.app.core.designsystem.YuanlaiSpacing
import yuanlai.app.core.designsystem.YuanlaiTheme
import yuanlai.app.core.designsystem.icon.YuanlaiIcons

/**
 * 按钮三档：主按钮（强调色实心）、次按钮（描边）、文字按钮。
 * 热区高度不小于 48dp，圆角与内边距全部引用令牌。
 * 按压、禁用状态由 Material 3 状态层呈现，颜色来自语义令牌。
 */

private val ButtonPadding =
    PaddingValues(
        horizontal = YuanlaiSpacing.l,
        vertical = YuanlaiSpacing.m,
    )

@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
) {
    Button(
        onClick = onClick,
        modifier = modifier.heightIn(min = YuanlaiSpacing.minTouchTarget),
        enabled = enabled,
        shape = YuanlaiShapes.full,
        colors =
            ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ),
        contentPadding = ButtonPadding,
    ) {
        ButtonContent(text, icon)
    }
}

@Composable
fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.heightIn(min = YuanlaiSpacing.minTouchTarget),
        enabled = enabled,
        shape = YuanlaiShapes.full,
        contentPadding = ButtonPadding,
    ) {
        ButtonContent(text, icon)
    }
}

@Composable
fun QuietButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    TextButton(
        onClick = onClick,
        modifier = modifier.heightIn(min = YuanlaiSpacing.minTouchTarget),
        enabled = enabled,
        shape = YuanlaiShapes.full,
        contentPadding = ButtonPadding,
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun ButtonContent(
    text: String,
    icon: ImageVector?,
) {
    if (icon != null) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(YuanlaiIconSize.row))
        Spacer(Modifier.width(YuanlaiSpacing.s))
    }
    Text(text, style = MaterialTheme.typography.labelLarge)
}

@Preview(showBackground = true)
@Composable
private fun ButtonsPreview() {
    YuanlaiTheme(ThemeMode.LIGHT) {
        Row {
            PrimaryButton("收藏", onClick = {}, icon = YuanlaiIcons.Star)
            SecondaryButton("分享", onClick = {})
            PrimaryButton("禁用", onClick = {}, enabled = false)
            QuietButton("取消", onClick = {})
        }
    }
}
