package yuanlai.app.core.designsystem.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import yuanlai.app.core.designsystem.ThemeMode
import yuanlai.app.core.designsystem.YuanlaiIconSize
import yuanlai.app.core.designsystem.YuanlaiShapes
import yuanlai.app.core.designsystem.YuanlaiSpacing
import yuanlai.app.core.designsystem.YuanlaiTheme
import yuanlai.app.core.designsystem.icon.YuanlaiIcons

/**
 * 卡片容器与数据条。卡片为表面色加细描边，圆角引用令牌；
 * 数据条承载 Star、Fork、语言、更新时间等元数据，数字等宽呈现。
 */

@Composable
fun YuanlaiCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    if (onClick != null) {
        Surface(
            onClick = onClick,
            modifier = modifier,
            shape = YuanlaiShapes.l,
            color = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
            border = border,
        ) {
            content()
        }
    } else {
        Surface(
            modifier = modifier,
            shape = YuanlaiShapes.l,
            color = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
            border = border,
        ) {
            content()
        }
    }
}

/** 数据条单项：图标加数值，语义合并为一句读屏文本。 */
data class StatItem(
    val icon: ImageVector?,
    val value: String,
    val description: String,
)

@Composable
fun StatBar(
    items: List<StatItem>,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = YuanlaiSpacing.xl),
        horizontalArrangement = Arrangement.spacedBy(YuanlaiSpacing.page),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEach { item ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(YuanlaiSpacing.xs),
                modifier =
                    Modifier.semantics(mergeDescendants = true) {
                        contentDescription = item.description
                    },
            ) {
                if (item.icon != null) {
                    Icon(
                        item.icon,
                        contentDescription = null,
                        modifier = Modifier.size(YuanlaiIconSize.inline),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    item.value,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun CardsPreview() {
    YuanlaiTheme(ThemeMode.LIGHT) {
        YuanlaiCard(onClick = {}) {
            Column(Modifier.padding(YuanlaiSpacing.cardPadding)) {
                Text("示例项目", style = MaterialTheme.typography.titleSmall)
                Text(
                    "一句中文导读说明这个项目能干什么。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                StatBar(
                    listOf(
                        StatItem(YuanlaiIcons.Star, "12.3k", "Star 12300"),
                        StatItem(null, "Kotlin", "语言 Kotlin"),
                        StatItem(null, "3 天前更新", "3 天前更新"),
                    ),
                )
            }
        }
    }
}
