package yuanlai.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import yuanlai.app.YuanlaiApp
import yuanlai.app.core.common.DataResult
import yuanlai.app.core.common.formatRelativeTime
import yuanlai.app.core.designsystem.YuanlaiSpacing
import yuanlai.app.core.designsystem.components.CardSkeleton
import yuanlai.app.core.designsystem.components.EmptyState
import yuanlai.app.core.designsystem.components.ErrorState
import yuanlai.app.core.designsystem.components.InfoTag
import yuanlai.app.core.designsystem.components.SecondaryButton
import yuanlai.app.core.designsystem.icon.YuanlaiIcons
import yuanlai.app.core.model.GitHubNotification
import yuanlai.app.core.model.RepoFullName
import yuanlai.app.data.repository.AccountState
import yuanlai.app.ui.components.AccountGate
import yuanlai.app.ui.components.Phase2Scaffold

/**
 * 通知中心（W2-09）：未读有标识，点击标记已读并跳到对应仓库。
 * 角标口径与本页一致，只数未读。
 */
@Composable
fun NotificationsScreen(
    onBack: () -> Unit,
    onOpenLogin: () -> Unit,
    onRepo: (RepoFullName) -> Unit,
) {
    val context = LocalContext.current
    val container = (context.applicationContext as YuanlaiApp).container
    val repository = container.accountRepository
    val accountState by repository.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    var notifications by remember {
        mutableStateOf<List<GitHubNotification>>(emptyList())
    }
    var loading by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var reloadTick by remember { mutableStateOf(0) }

    val connected = accountState is AccountState.Connected
    LaunchedEffect(connected, reloadTick) {
        if (!connected) return@LaunchedEffect
        loading = notifications.isEmpty()
        errorMessage = null
        when (val result = repository.notifications(includeRead = true)) {
            is DataResult.Success -> notifications = result.value
            is DataResult.Failure -> errorMessage = result.error.message
        }
        loading = false
    }

    fun markRead(notification: GitHubNotification) {
        if (!notification.isUnread) return
        notifications =
            notifications.map {
                if (it.id == notification.id) {
                    it.copy(isUnread = false)
                } else {
                    it
                }
            }
        scope.launch {
            val result = repository.markNotificationRead(notification.id)
            if (result is DataResult.Failure) {
                message = "标记已读没成功：${result.error.message}"
                reloadTick++
            }
        }
    }

    fun markAllRead() {
        val unread = notifications.filter { it.isUnread }
        if (unread.isEmpty()) return
        notifications = notifications.map { it.copy(isUnread = false) }
        scope.launch {
            var failed = 0
            unread.forEach { notification ->
                val result = repository.markNotificationRead(notification.id)
                if (result is DataResult.Failure) failed++
            }
            message =
                if (failed == 0) {
                    "已全部标记为已读"
                } else {
                    "有 $failed 条没标记成功，已刷新列表"
                }
            if (failed > 0) reloadTick++
        }
    }

    val unreadCount = notifications.count { it.isUnread }

    Phase2Scaffold(title = "通知中心", onBack = onBack) { padding ->
        when {
            !connected ->
                AccountGate(
                    state = accountState,
                    featureName = "通知中心",
                    onOpenLogin = onOpenLogin,
                    modifier = Modifier.padding(padding),
                )
            loading ->
                Column(
                    Modifier
                        .fillMaxSize()
                        .padding(padding)
                        .padding(horizontal = YuanlaiSpacing.page),
                ) {
                    Spacer(Modifier.height(YuanlaiSpacing.page))
                    CardSkeleton(Modifier.fillMaxWidth())
                }
            notifications.isEmpty() && errorMessage != null ->
                Column(
                    Modifier
                        .fillMaxSize()
                        .padding(padding),
                ) {
                    ErrorState(
                        title = "通知没加载到",
                        description = errorMessage ?: "稍后再试。",
                        retryLabel = "重试",
                        onRetry = { reloadTick++ },
                    )
                }
            notifications.isEmpty() ->
                Column(
                    Modifier
                        .fillMaxSize()
                        .padding(padding),
                ) {
                    EmptyState(
                        icon = YuanlaiIcons.Note,
                        title = "没有通知",
                        description = "有人提到你、评论你关注的议题或发布新版本时，通知会出现在这里。",
                    )
                }
            else ->
                LazyColumn(
                    Modifier
                        .fillMaxSize()
                        .padding(padding),
                ) {
                    item {
                        Column(
                            Modifier.padding(horizontal = YuanlaiSpacing.page),
                        ) {
                            Spacer(Modifier.height(YuanlaiSpacing.page))
                            Text(
                                "未读 $unreadCount 条。点击通知会标记为已读，" +
                                    "仓库类通知会打开项目详情。断网时显示上次缓存。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            message?.let {
                                Spacer(Modifier.height(YuanlaiSpacing.s))
                                Text(
                                    it,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.secondary,
                                )
                            }
                            if (unreadCount > 0) {
                                Spacer(Modifier.height(YuanlaiSpacing.m))
                                SecondaryButton(
                                    text = "全部标记已读",
                                    onClick = ::markAllRead,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            Spacer(Modifier.height(YuanlaiSpacing.m))
                        }
                    }
                    items(notifications, key = { it.id }) { notification ->
                        NotificationRow(
                            notification = notification,
                            onClick = {
                                markRead(notification)
                                notification.repoFullName?.let(onRepo)
                            },
                        )
                        HorizontalDivider(
                            modifier =
                                Modifier.padding(start = YuanlaiSpacing.page),
                            color = MaterialTheme.colorScheme.outlineVariant,
                        )
                    }
                    item { Spacer(Modifier.height(YuanlaiSpacing.xxl)) }
                }
        }
    }
}

@Composable
private fun NotificationRow(
    notification: GitHubNotification,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        color =
            if (notification.isUnread) {
                MaterialTheme.colorScheme.surface
            } else {
                MaterialTheme.colorScheme.background
            },
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.padding(
                horizontal = YuanlaiSpacing.page,
                vertical = YuanlaiSpacing.m,
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(YuanlaiSpacing.m),
        ) {
            Box(
                Modifier
                    .size(YuanlaiSpacing.s)
                    .background(
                        if (notification.isUnread) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                        CircleShape,
                    ),
            )
            Column(Modifier.weight(1f)) {
                Text(
                    notification.subjectTitle,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight =
                        if (notification.isUnread) {
                            FontWeight.SemiBold
                        } else {
                            FontWeight.Normal
                        },
                )
                Text(
                    buildString {
                        notification.repoFullName?.let { append(it.value) }
                        notification.updatedAtEpochMs?.let { updated ->
                            if (isNotEmpty()) append(" · ")
                            append(
                                formatRelativeTime(
                                    updated,
                                    System.currentTimeMillis(),
                                ),
                            )
                        }
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(YuanlaiSpacing.xs))
                Row(horizontalArrangement = Arrangement.spacedBy(YuanlaiSpacing.xs)) {
                    InfoTag(text = subjectTypeLabel(notification.subjectType))
                    InfoTag(text = reasonLabel(notification.reason))
                    if (notification.isUnread) {
                        InfoTag(text = "未读", emphasized = true)
                    }
                }
            }
        }
    }
}

private fun subjectTypeLabel(type: String): String =
    when (type) {
        "Issue" -> "议题"
        "PullRequest" -> "拉取请求"
        "Release" -> "发布版本"
        "Discussion" -> "讨论"
        "Commit" -> "提交"
        else -> type
    }

private fun reasonLabel(reason: String): String =
    when (reason) {
        "mention" -> "提到了你"
        "team_mention" -> "提到了你的团队"
        "comment" -> "新评论"
        "author" -> "你创建的"
        "assign" -> "指派给你"
        "review_requested" -> "请你评审"
        "state_change" -> "状态变化"
        "subscribed" -> "订阅的更新"
        "ci_activity" -> "持续集成"
        "security_alert" -> "安全提醒"
        "invitation" -> "邀请"
        "manual" -> "手动订阅"
        else -> reason
    }
