package yuanlai.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import coil3.compose.AsyncImage
import yuanlai.app.core.designsystem.YuanlaiSpacing
import yuanlai.app.core.designsystem.components.EmptyState
import yuanlai.app.core.designsystem.icon.YuanlaiIcons
import yuanlai.app.data.repository.AccountState

// 二期界面共用件：子页脚手架、头像、未连接引导、字节格式化。
// 全部引用设计令牌，不引入新依赖。

/** 二期子页统一脚手架：顶栏返回加标题，内容区自带滚动。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Phase2Scaffold(
    title: String,
    onBack: () -> Unit,
    content: @Composable (PaddingValues) -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title, maxLines = 1) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(YuanlaiIcons.Back, contentDescription = "返回")
                    }
                },
            )
        },
    ) { padding -> content(padding) }
}

/** 头像：有地址时加载图片，无地址或加载失败时显示首字母占位。 */
@Composable
fun AvatarImage(
    avatarUrl: String?,
    login: String,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier =
            modifier
                .size(size)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            login.firstOrNull()?.uppercase() ?: "?",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (!avatarUrl.isNullOrBlank()) {
            AsyncImage(
                model = avatarUrl,
                contentDescription = "$login 的头像",
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize(),
            )
        }
    }
}

/**
 * 未连接或失效时的统一引导：说明为什么要连接，给出连接入口。
 * 已连接时不渲染，调用方先判断状态。
 */
@Composable
fun AccountGate(
    state: AccountState,
    featureName: String,
    onOpenLogin: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val expired = state as? AccountState.Expired
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .padding(horizontal = YuanlaiSpacing.page),
    ) {
        Spacer(Modifier.height(YuanlaiSpacing.section))
        EmptyState(
            icon = YuanlaiIcons.Profile,
            title =
                if (expired != null) {
                    "登录已失效"
                } else {
                    "$featureName 需要连接 GitHub"
                },
            description =
                if (expired != null) {
                    "账号 ${expired.login ?: ""} 的登录状态已失效，" +
                        "重新连接后即可继续。本机收藏与笔记不受影响。"
                } else {
                    "连接只申请只读权限：读你的个人资料、Star、" +
                        "关注动态与通知。写入权限首次使用时单独申请。"
                },
            actionLabel = if (expired != null) "重新连接" else "连接 GitHub",
            onAction = onOpenLogin,
        )
    }
}

/** 字节数大白话：B、KB、MB、GB，保留一位小数。 */
fun formatBytes(bytes: Long): String =
    when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> "%.1f KB".format(bytes / 1024.0)
        bytes < 1024L * 1024 * 1024 -> "%.1f MB".format(bytes / (1024.0 * 1024))
        else -> "%.2f GB".format(bytes / (1024.0 * 1024 * 1024))
    }
