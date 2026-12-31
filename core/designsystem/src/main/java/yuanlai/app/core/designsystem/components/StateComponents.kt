package yuanlai.app.core.designsystem.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import yuanlai.app.core.designsystem.LocalExtendedColors
import yuanlai.app.core.designsystem.YuanlaiIconSize
import yuanlai.app.core.designsystem.YuanlaiShapes
import yuanlai.app.core.designsystem.YuanlaiSpacing

/**
 * 四状态组件：骨架、空、错误、离线。规范见设计系统文档第 7 节。
 * 文案由调用方传入大白话文本，组件不拼装错误提示。
 */

@Composable
fun SkeletonBlock(
    modifier: Modifier = Modifier,
    heightDp: Int = 16,
) {
    val transition = rememberInfiniteTransition(label = "skeleton")
    val alpha by transition.animateFloat(
        initialValue = 0.45f,
        targetValue = 0.9f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "skeletonAlpha",
    )
    Box(
        modifier =
            modifier
                .height(heightDp.dp)
                .alpha(alpha)
                .background(LocalExtendedColors.current.skeleton, YuanlaiShapes.s),
    )
}

/** 与双列卡片同构的骨架占位。 */
@Composable
fun CardSkeleton(modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = YuanlaiShapes.l,
        color = MaterialTheme.colorScheme.surface,
        border =
            androidx.compose.foundation.BorderStroke(
                1.dp,
                MaterialTheme.colorScheme.outlineVariant,
            ),
    ) {
        Column(Modifier.padding(YuanlaiSpacing.cardPadding)) {
            SkeletonBlock(Modifier.fillMaxWidth(), heightDp = 96)
            Spacer(Modifier.height(YuanlaiSpacing.m))
            SkeletonBlock(Modifier.fillMaxWidth(0.8f), heightDp = 15)
            Spacer(Modifier.height(YuanlaiSpacing.s))
            SkeletonBlock(Modifier.fillMaxWidth(0.55f), heightDp = 13)
        }
    }
}

@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    description: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = YuanlaiSpacing.xl, vertical = YuanlaiSpacing.xxl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(YuanlaiSpacing.m),
    ) {
        Box(
            Modifier
                .size(YuanlaiSpacing.xxl * 2)
                .background(MaterialTheme.colorScheme.surfaceVariant, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                icon,
                contentDescription = null,
                modifier = Modifier.size(YuanlaiIconSize.emptyMain),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(
            description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (actionLabel != null && onAction != null) {
            Button(
                onClick = onAction,
                modifier = Modifier.heightIn(min = YuanlaiSpacing.minTouchTarget),
            ) { Text(actionLabel) }
        }
    }
}

@Composable
fun ErrorState(
    title: String,
    description: String,
    retryLabel: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = YuanlaiSpacing.xl, vertical = YuanlaiSpacing.xxl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(YuanlaiSpacing.m),
    ) {
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.error,
        )
        Text(
            description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button(
            onClick = onRetry,
            modifier = Modifier.heightIn(min = YuanlaiSpacing.minTouchTarget),
        ) { Text(retryLabel) }
    }
}

/** 离线横幅：明示正在看缓存内容，不静默失败。 */
@Composable
fun OfflineBanner(
    text: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Row(
            Modifier.padding(
                horizontal = YuanlaiSpacing.page,
                vertical = YuanlaiSpacing.s,
            ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(YuanlaiSpacing.s)
                    .background(LocalExtendedColors.current.warning, CircleShape),
            )
            Spacer(Modifier.size(YuanlaiSpacing.s))
            Text(
                text,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
