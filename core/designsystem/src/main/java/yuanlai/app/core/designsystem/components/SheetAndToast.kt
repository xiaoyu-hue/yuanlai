package yuanlai.app.core.designsystem.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import yuanlai.app.core.designsystem.ThemeMode
import yuanlai.app.core.designsystem.YuanlaiShapes
import yuanlai.app.core.designsystem.YuanlaiSpacing
import yuanlai.app.core.designsystem.YuanlaiTheme

/**
 * 底部弹层与轻提示。弹层顶部圆角引用令牌，内容区留安全边距；
 * 轻提示支持撤销动作，文案由调用方传入大白话文本。
 */

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun YuanlaiBottomSheet(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = modifier,
        sheetState = rememberModalBottomSheetState(),
        shape = YuanlaiShapes.xl,
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = YuanlaiSpacing.page,
                    vertical = YuanlaiSpacing.s,
                ),
        ) {
            content()
        }
    }
}

@Composable
fun YuanlaiSnackbarHost(
    hostState: SnackbarHostState,
    modifier: Modifier = Modifier,
) {
    SnackbarHost(hostState = hostState, modifier = modifier) { data ->
        YuanlaiSnackbar(data)
    }
}

@Composable
fun YuanlaiSnackbar(data: SnackbarData) {
    Snackbar(
        modifier =
            Modifier
                .padding(horizontal = YuanlaiSpacing.page, vertical = YuanlaiSpacing.s)
                .heightIn(min = YuanlaiSpacing.minTouchTarget),
        shape = YuanlaiShapes.m,
        containerColor = MaterialTheme.colorScheme.inverseSurface,
        contentColor = MaterialTheme.colorScheme.inverseOnSurface,
        actionContentColor = MaterialTheme.colorScheme.inversePrimary,
        dismissActionContentColor = MaterialTheme.colorScheme.inverseOnSurface,
        action =
            data.visuals.actionLabel?.let { label ->
                {
                    QuietButton(text = label, onClick = { data.performAction() })
                }
            },
        dismissAction =
            if (data.visuals.withDismissAction) {
                {
                    QuietButton(text = "关闭", onClick = { data.dismiss() })
                }
            } else {
                null
            },
    ) {
        Text(data.visuals.message, style = MaterialTheme.typography.bodyMedium)
    }
}

/**
 * 展示轻提示并返回是否点了动作（如撤销）。
 * 调用方在协程中调用，时长默认短时，不打断阅读。
 */
suspend fun SnackbarHostState.showYuanlaiToast(
    message: String,
    actionLabel: String? = null,
): Boolean {
    val result =
        showSnackbar(
            message = message,
            actionLabel = actionLabel,
            withDismissAction = actionLabel == null,
            duration = SnackbarDuration.Short,
        )
    return result == SnackbarResult.ActionPerformed
}

@Preview(showBackground = true)
@Composable
private fun SheetContentPreview() {
    YuanlaiTheme(ThemeMode.LIGHT) {
        Column(Modifier.padding(YuanlaiSpacing.page)) {
            Text("弹层标题", style = MaterialTheme.typography.titleMedium)
            Text(
                "弹层内容区，操作项热区不小于 48dp。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
