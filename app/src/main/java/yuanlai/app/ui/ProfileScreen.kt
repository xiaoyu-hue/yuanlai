package yuanlai.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import yuanlai.app.BuildConfig
import yuanlai.app.YuanlaiApp
import yuanlai.app.core.common.DataResult
import yuanlai.app.core.designsystem.ThemeMode
import yuanlai.app.core.designsystem.YuanlaiIconSize
import yuanlai.app.core.designsystem.YuanlaiShapes
import yuanlai.app.core.designsystem.YuanlaiSpacing
import yuanlai.app.core.designsystem.components.InfoTag
import yuanlai.app.core.designsystem.components.PrimaryButton
import yuanlai.app.core.designsystem.components.SecondaryButton
import yuanlai.app.core.designsystem.components.SelectChip
import yuanlai.app.core.designsystem.icon.YuanlaiIcons
import yuanlai.app.core.model.Channels
import yuanlai.app.data.repository.AccountState
import yuanlai.app.preferences.UserPreferences
import yuanlai.app.ui.components.AvatarImage
import yuanlai.app.ui.components.openExternalUrl

/**
 * 我的页面：账号卡（访客或已连接）、GitHub 入口、资产、偏好、数据与安全、关于。
 * 未连接时访客模式完整可用；失效状态与全部页面同步呈现。
 */
@Composable
fun ProfileScreen(
    onOpenLibrary: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenLogin: () -> Unit,
    onOpenStarSync: () -> Unit,
    onOpenActivity: () -> Unit,
    onOpenNotifications: () -> Unit,
    onThemeModeChange: (ThemeMode) -> Unit,
    onChannelsChange: (Set<String>) -> Unit,
) {
    val context = LocalContext.current
    val container = (context.applicationContext as YuanlaiApp).container
    val preferences by container.preferences.preferences
        .collectAsStateWithLifecycle(initialValue = UserPreferences())
    val favorites by container.libraryRepository
        .observeFavorites()
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val notes by container.libraryRepository
        .observeNotes()
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val history by container.libraryRepository
        .observeHistory()
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val accountState by container.accountRepository.state
        .collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var unreadCount by remember { mutableStateOf(0) }
    var confirmDisconnect by remember { mutableStateOf(false) }

    // 未读角标只数未读；未连接时不发请求。
    LaunchedEffect(accountState) {
        unreadCount =
            if (accountState is AccountState.Connected) {
                when (val result = container.accountRepository.notifications()) {
                    is DataResult.Success ->
                        result.value.count { it.isUnread }
                    is DataResult.Failure -> 0
                }
            } else {
                0
            }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = YuanlaiSpacing.page),
    ) {
        Spacer(Modifier.height(YuanlaiSpacing.page))
        Text("我的", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(YuanlaiSpacing.page))

        AccountCard(
            state = accountState,
            favorites = favorites.size,
            notes = notes.size,
            history = history.size,
            hasWriteAccess = container.accountRepository.hasWriteAccess(),
            onOpenLogin = onOpenLogin,
            onDisconnect = { confirmDisconnect = true },
        )

        Spacer(Modifier.height(YuanlaiSpacing.section))
        SectionTitle("GitHub")
        ProfileRow(
            icon = YuanlaiIcons.Star,
            label = "Star 同步",
            onClick = onOpenStarSync,
        )
        ProfileRow(
            icon = YuanlaiIcons.Profile,
            label = "关注动态",
            onClick = onOpenActivity,
        )
        ProfileRow(
            icon = YuanlaiIcons.Note,
            label = "通知中心",
            onClick = onOpenNotifications,
            badgeCount = unreadCount,
        )

        Spacer(Modifier.height(YuanlaiSpacing.section))
        SectionTitle("我的资产")
        ProfileRow(
            icon = YuanlaiIcons.Library,
            label = "收藏、喜欢、笔记与历史",
            onClick = onOpenLibrary,
        )

        Spacer(Modifier.height(YuanlaiSpacing.section))
        SectionTitle("外观")
        Row(horizontalArrangement = Arrangement.spacedBy(YuanlaiSpacing.s)) {
            ThemeChip("浅色", ThemeMode.LIGHT, preferences.themeMode, onThemeModeChange)
            ThemeChip("深色", ThemeMode.DARK, preferences.themeMode, onThemeModeChange)
            ThemeChip(
                "跟随系统",
                ThemeMode.SYSTEM,
                preferences.themeMode,
                onThemeModeChange,
            )
        }

        Spacer(Modifier.height(YuanlaiSpacing.section))
        SectionTitle("感兴趣的频道")
        Text(
            "选中的频道会在发现页优先呈现。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(YuanlaiSpacing.s))
        ChannelChips(
            selected = preferences.selectedChannelIds,
            onChange = onChannelsChange,
        )

        Spacer(Modifier.height(YuanlaiSpacing.section))
        SectionTitle("数据与安全")
        ProfileRow(
            icon = YuanlaiIcons.Settings,
            label = "设置：字号、图片、缓存、导出导入",
            onClick = onOpenSettings,
        )
        Text(
            "默认零遥测：不收集使用数据，不上传崩溃报告。" +
                "收藏、笔记与历史只存本机，清理缓存不会删除它们。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Spacer(Modifier.height(YuanlaiSpacing.section))
        SectionTitle("关于")
        Text(
            "源来 ${BuildConfig.VERSION_NAME}\n" +
                "源来，开源可以这样逛。\n" +
                "源来与 GitHub 及所展示项目无官方关联，" +
                "项目内容与商标归各自权利人所有。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(YuanlaiSpacing.xxl))
    }

    if (confirmDisconnect) {
        val context = LocalContext.current
        AlertDialog(
            onDismissRequest = { confirmDisconnect = false },
            title = { Text("断开连接？") },
            text = {
                Text(
                    "将清除本机保存的登录凭据与账号缓存，" +
                        "本机收藏、喜欢、笔记与历史保留。\n\n" +
                        "这不会撤销 GitHub 侧的授权；如需彻底撤销，" +
                        "请到 GitHub 的授权管理页面操作。",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDisconnect = false
                        scope.launch {
                            container.accountRepository.disconnect()
                        }
                    },
                ) {
                    Text("断开连接")
                }
            },
            dismissButton = {
                Row {
                    TextButton(
                        onClick = {
                            openExternalUrl(
                                context,
                                "https://github.com/settings/applications",
                            )
                        },
                    ) {
                        Text("去 GitHub 撤销")
                    }
                    TextButton(
                        onClick = { confirmDisconnect = false },
                    ) {
                        Text("取消")
                    }
                }
            },
        )
    }
}

@Composable
private fun AccountCard(
    state: AccountState,
    favorites: Int,
    notes: Int,
    history: Int,
    hasWriteAccess: Boolean,
    onOpenLogin: () -> Unit,
    onDisconnect: () -> Unit,
) {
    Surface(
        shape = YuanlaiShapes.l,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(YuanlaiSpacing.page)) {
            when (state) {
                is AccountState.Connected -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AvatarImage(
                            avatarUrl = state.account.avatarUrl,
                            login = state.account.login,
                            size = YuanlaiSpacing.xl,
                        )
                        Spacer(Modifier.size(YuanlaiSpacing.m))
                        Column(Modifier.weight(1f)) {
                            Text(
                                state.account.name
                                    ?.takeIf { it.isNotBlank() }
                                    ?: state.account.login,
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                "@${state.account.login}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        InfoTag(
                            text = if (hasWriteAccess) "已授权写入" else "只读连接",
                            emphasized = hasWriteAccess,
                        )
                    }
                    if (!state.verified) {
                        Spacer(Modifier.height(YuanlaiSpacing.s))
                        Text(
                            "本次启动尚未向 GitHub 核实身份（可能离线），" +
                                "联网后会自动核实；失效时会同步提示。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.height(YuanlaiSpacing.m))
                    SecondaryButton(
                        text = "断开连接",
                        onClick = onDisconnect,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                is AccountState.Connecting -> {
                    Text(
                        "正在连接 GitHub",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Spacer(Modifier.height(YuanlaiSpacing.xs))
                    Text(
                        "用户码 ${state.userCode}，在浏览器确认授权后自动完成。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(YuanlaiSpacing.m))
                    PrimaryButton(
                        text = "继续连接",
                        onClick = onOpenLogin,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                is AccountState.Expired -> {
                    Text(
                        "登录已失效",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Spacer(Modifier.height(YuanlaiSpacing.xs))
                    Text(
                        "账号 ${state.login ?: ""} 的登录状态已失效，" +
                            "Star 同步、动态与通知暂停更新。" +
                            "本机收藏与笔记不受影响。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(YuanlaiSpacing.m))
                    PrimaryButton(
                        text = "重新连接 GitHub",
                        onClick = onOpenLogin,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                AccountState.Disconnected -> {
                    Text("访客模式", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(YuanlaiSpacing.xs))
                    Text(
                        "不登录也能逛、收藏和记笔记，数据只存在这台手机上。\n" +
                            "连接 GitHub 只申请只读权限：读个人资料、Star、" +
                            "关注动态与通知。加 Star、回复议题等写入权限，" +
                            "首次使用时单独申请并说明。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(YuanlaiSpacing.m))
                    PrimaryButton(
                        text = "连接 GitHub",
                        onClick = onOpenLogin,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            Spacer(Modifier.height(YuanlaiSpacing.m))
            Row(
                horizontalArrangement =
                    Arrangement.spacedBy(YuanlaiSpacing.section),
            ) {
                AssetCount("收藏", favorites)
                AssetCount("笔记", notes)
                AssetCount("历史", history)
            }
        }
    }
}

@Composable
private fun AssetCount(
    label: String,
    count: Int,
) {
    Column {
        Text(count.toString(), style = MaterialTheme.typography.titleMedium)
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
internal fun ProfileRow(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    badgeCount: Int = 0,
) {
    Surface(
        onClick = onClick,
        color = MaterialTheme.colorScheme.background,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier
                .heightIn(min = YuanlaiSpacing.minTouchTarget)
                .padding(vertical = YuanlaiSpacing.s),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                icon,
                contentDescription = null,
                modifier = Modifier.size(YuanlaiIconSize.row),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.size(YuanlaiSpacing.m))
            Text(
                label,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            if (badgeCount > 0) {
                Box(
                    Modifier
                        .background(
                            MaterialTheme.colorScheme.primary,
                            CircleShape,
                        ).padding(
                            horizontal = YuanlaiSpacing.s,
                            vertical = YuanlaiSpacing.xs / 2,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        if (badgeCount > 99) "99+" else badgeCount.toString(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                }
                Spacer(Modifier.size(YuanlaiSpacing.s))
            }
            Icon(
                YuanlaiIcons.ChevronRight,
                contentDescription = null,
                modifier = Modifier.size(YuanlaiIconSize.row),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
internal fun ChannelChips(
    selected: Set<String>,
    onChange: (Set<String>) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(YuanlaiSpacing.s)) {
        Channels.ALL.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(YuanlaiSpacing.s)) {
                row.forEach { channel ->
                    SelectChip(
                        text = channel.name,
                        selected = channel.id in selected,
                        onClick = {
                            onChange(
                                if (channel.id in selected) {
                                    selected - channel.id
                                } else {
                                    selected + channel.id
                                },
                            )
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun ThemeChip(
    label: String,
    mode: ThemeMode,
    current: ThemeMode,
    onChange: (ThemeMode) -> Unit,
) {
    SelectChip(
        text = label,
        selected = current == mode,
        onClick = { onChange(mode) },
    )
}
