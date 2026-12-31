package yuanlai.app.core.designsystem.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import yuanlai.app.core.designsystem.ThemeMode
import yuanlai.app.core.designsystem.YuanlaiIconSize
import yuanlai.app.core.designsystem.YuanlaiShapes
import yuanlai.app.core.designsystem.YuanlaiSpacing
import yuanlai.app.core.designsystem.YuanlaiTheme

/**
 * 胶囊标签两类：可选择的筛选胶囊（频道、榜单、主题），
 * 与只读信息标签（语言、许可证、来源标注）。
 * 筛选胶囊热区高度不小于 48dp，选中态颜色加语义双重编码。
 */

@Composable
fun SelectChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        modifier =
            modifier
                .heightIn(min = YuanlaiSpacing.minTouchTarget)
                .semantics {
                    role = Role.Tab
                    this.selected = selected
                },
        enabled = enabled,
        label = { Text(text, style = MaterialTheme.typography.labelLarge) },
        leadingIcon =
            icon?.let {
                {
                    Icon(
                        it,
                        contentDescription = null,
                        modifier = Modifier.size(YuanlaiIconSize.inline),
                    )
                }
            },
        shape = YuanlaiShapes.full,
        colors =
            FilterChipDefaults.filterChipColors(
                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
            ),
    )
}

/** 只读标签：不可点，不占热区，用于元数据与来源标注。 */
@Composable
fun InfoTag(
    text: String,
    modifier: Modifier = Modifier,
    emphasized: Boolean = false,
) {
    Surface(
        modifier = modifier,
        shape = YuanlaiShapes.s,
        color =
            if (emphasized) {
                MaterialTheme.colorScheme.tertiaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceVariant
            },
        contentColor =
            if (emphasized) {
                MaterialTheme.colorScheme.onTertiaryContainer
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelSmall,
            modifier =
                Modifier.padding(
                    horizontal = YuanlaiSpacing.s,
                    vertical = YuanlaiSpacing.xs,
                ),
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun ChipsPreview() {
    YuanlaiTheme(ThemeMode.LIGHT) {
        Row(horizontalArrangement = Arrangement.spacedBy(YuanlaiSpacing.s)) {
            SelectChip("精选", selected = true, onClick = {})
            SelectChip("安卓", selected = false, onClick = {})
            SelectChip("禁用", selected = false, onClick = {}, enabled = false)
            InfoTag("Kotlin")
            InfoTag("人工导读", emphasized = true)
        }
    }
}
