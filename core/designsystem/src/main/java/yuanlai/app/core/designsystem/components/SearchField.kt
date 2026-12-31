package yuanlai.app.core.designsystem.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.tooling.preview.Preview
import yuanlai.app.core.designsystem.ThemeMode
import yuanlai.app.core.designsystem.YuanlaiIconSize
import yuanlai.app.core.designsystem.YuanlaiShapes
import yuanlai.app.core.designsystem.YuanlaiSpacing
import yuanlai.app.core.designsystem.YuanlaiTheme
import yuanlai.app.core.designsystem.icon.YuanlaiIcons

/**
 * 搜索框两形态：发现页的入口条（点击进搜索页）与搜索页的输入框。
 * 入口条整行可点且热区不小于 48dp；输入框含清空动作与键盘搜索键。
 */

@Composable
fun SearchEntryBar(
    placeholder: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = YuanlaiSpacing.minTouchTarget)
                .semantics { contentDescription = placeholder },
        shape = YuanlaiShapes.full,
        color = MaterialTheme.colorScheme.surfaceVariant,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = YuanlaiSpacing.page),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                YuanlaiIcons.Search,
                contentDescription = null,
                modifier = Modifier.size(YuanlaiIconSize.row),
            )
            Text(
                placeholder,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(start = YuanlaiSpacing.s),
            )
        }
    }
}

@Composable
fun SearchInputField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    onSearch: () -> Unit,
    modifier: Modifier = Modifier,
    clearContentDescription: String = "清空",
) {
    TextField(
        value = value,
        onValueChange = onValueChange,
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = YuanlaiSpacing.minTouchTarget),
        placeholder = { Text(placeholder, style = MaterialTheme.typography.bodyMedium) },
        leadingIcon = {
            Icon(
                YuanlaiIcons.Search,
                contentDescription = null,
                modifier = Modifier.size(YuanlaiIconSize.row),
            )
        },
        trailingIcon =
            if (value.isEmpty()) {
                null
            } else {
                {
                    IconButton(onClick = { onValueChange("") }) {
                        Text(
                            "×",
                            style = MaterialTheme.typography.titleMedium,
                            modifier =
                                Modifier.semantics {
                                    contentDescription = clearContentDescription
                                },
                        )
                    }
                }
            },
        singleLine = true,
        shape = YuanlaiShapes.full,
        colors =
            TextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                disabledIndicatorColor = Color.Transparent,
            ),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onSearch() }),
    )
}

@Preview(showBackground = true)
@Composable
private fun SearchFieldPreview() {
    YuanlaiTheme(ThemeMode.LIGHT) {
        Column {
            SearchEntryBar("搜索开源项目", onClick = {})
            SearchInputField(
                value = "compose",
                onValueChange = {},
                placeholder = "搜索开源项目",
                onSearch = {},
            )
        }
    }
}
