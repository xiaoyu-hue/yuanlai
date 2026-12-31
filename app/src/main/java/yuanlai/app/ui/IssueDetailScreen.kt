package yuanlai.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import yuanlai.app.YuanlaiApp
import yuanlai.app.core.common.DataResult
import yuanlai.app.core.common.YuanlaiError
import yuanlai.app.core.common.formatRelativeTime
import yuanlai.app.core.designsystem.YuanlaiIconSize
import yuanlai.app.core.designsystem.YuanlaiSpacing
import yuanlai.app.core.designsystem.components.CardSkeleton
import yuanlai.app.core.designsystem.components.EmptyState
import yuanlai.app.core.designsystem.components.ErrorState
import yuanlai.app.core.designsystem.components.InfoTag
import yuanlai.app.core.designsystem.components.PrimaryButton
import yuanlai.app.core.designsystem.components.SecondaryButton
import yuanlai.app.core.designsystem.icon.YuanlaiIcons
import yuanlai.app.core.model.IssueComment
import yuanlai.app.core.model.RepoFullName
import yuanlai.app.data.repository.AccountState
import yuanlai.app.preferences.ImageQuality
import yuanlai.app.preferences.UserPreferences
import yuanlai.app.ui.components.AvatarImage
import yuanlai.app.ui.components.MarkdownView
import yuanlai.app.ui.components.Phase2Scaffold
import yuanlai.app.ui.components.openExternalUrl

/**
 * 议题详情与回复（W2-05）：评论分页加载；回复提交前确认目标与身份，
 * 失败保留草稿；未连接或无写入权限时先走连接与升级授权，草稿不丢。
 */
@Composable
fun IssueDetailScreen(
    fullName: RepoFullName,
    number: Int,
    title: String,
    state: String,
    authorLogin: String,
    branch: String,
    onBack: () -> Unit,
    onOpenLogin: () -> Unit,
    onOpenWriteLogin: () -> Unit,
) {
    val context = LocalContext.current
    val container = (context.applicationContext as YuanlaiApp).container
    val repository = container.accountRepository
    val accountState by repository.state.collectAsStateWithLifecycle()
    val preferences by container.preferences.preferences
        .collectAsStateWithLifecycle(initialValue = UserPreferences())
    val scope = rememberCoroutineScope()

    var comments by remember { mutableStateOf<List<IssueComment>>(emptyList()) }
    var page by remember { mutableStateOf(1) }
    var loading by remember { mutableStateOf(true) }
    var loadingMore by remember { mutableStateOf(false) }
    var hasMore by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var reloadTick by remember { mutableStateOf(0) }

    var draft by rememberSaveable(fullName.value, number) { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var sendError by remember { mutableStateOf<String?>(null) }
    var confirmSend by remember { mutableStateOf(false) }

    LaunchedEffect(fullName, number, reloadTick) {
        loading = comments.isEmpty()
        errorMessage = null
        page = 1
        when (val result = repository.issueComments(fullName, number, 1)) {
            is DataResult.Success -> {
                comments = result.value
                hasMore = result.value.size >= COMMENT_PAGE_SIZE
            }
            is DataResult.Failure -> errorMessage = result.error.message
        }
        loading = false
    }

    fun loadMore() {
        if (loadingMore || !hasMore) return
        loadingMore = true
        scope.launch {
            val nextPage = page + 1
            when (
                val result =
                    repository.issueComments(fullName, number, nextPage)
            ) {
                is DataResult.Success -> {
                    val known = comments.map { it.id }.toSet()
                    comments =
                        comments + result.value.filter { it.id !in known }
                    page = nextPage
                    hasMore = result.value.size >= COMMENT_PAGE_SIZE
                }
                is DataResult.Failure -> errorMessage = result.error.message
            }
            loadingMore = false
        }
    }

    fun sendReply() {
        if (sending || draft.isBlank()) return
        sending = true
        sendError = null
        scope.launch {
            when (val result = repository.replyIssue(fullName, number, draft)) {
                is DataResult.Success -> {
                    comments = comments + result.value
                    draft = ""
                }
                is DataResult.Failure -> {
                    // 草稿保留，只报告失败原因。
                    sendError = result.error.message
                    if (result.error is YuanlaiError.WritePermissionRequired) {
                        onOpenWriteLogin()
                    }
                }
            }
            sending = false
        }
    }

    val connected = accountState as? AccountState.Connected

    Phase2Scaffold(title = "#$number 议题", onBack = onBack) { padding ->
        LazyColumn(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = YuanlaiSpacing.page),
        ) {
            item {
                Spacer(Modifier.height(YuanlaiSpacing.page))
                Text(title, style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(YuanlaiSpacing.s))
                Row(
                    horizontalArrangement =
                        Arrangement.spacedBy(YuanlaiSpacing.s),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    InfoTag(
                        text = if (state == "open") "开放" else "已关闭",
                        emphasized = state == "open",
                    )
                    Text(
                        "${fullName.value} · 由 $authorLogin 创建",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(YuanlaiSpacing.s))
                TextButton(
                    onClick = {
                        openExternalUrl(
                            context,
                            "https://github.com/${fullName.value}/issues/$number",
                        )
                    },
                ) {
                    Text("在 GitHub 打开原议题")
                }
                Spacer(Modifier.height(YuanlaiSpacing.section))
                SectionTitle("评论")
            }
            when {
                loading ->
                    item { CardSkeleton(Modifier.fillMaxWidth()) }
                comments.isEmpty() && errorMessage != null ->
                    item {
                        ErrorState(
                            title = "评论没加载到",
                            description = errorMessage ?: "稍后再试。",
                            retryLabel = "重试",
                            onRetry = { reloadTick++ },
                        )
                    }
                comments.isEmpty() ->
                    item {
                        EmptyState(
                            icon = YuanlaiIcons.Note,
                            title = "还没有评论",
                            description = "可以发表第一条回复，提交前会再次确认。",
                        )
                    }
                else -> {
                    items(comments, key = { it.id }) { comment ->
                        CommentRow(
                            comment = comment,
                            fullName = fullName,
                            branch = branch,
                            imageQuality = preferences.imageQuality,
                        )
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant,
                        )
                    }
                    if (hasMore) {
                        item {
                            Spacer(Modifier.height(YuanlaiSpacing.page))
                            SecondaryButton(
                                text =
                                    if (loadingMore) {
                                        "正在加载…"
                                    } else {
                                        "加载更多评论"
                                    },
                                onClick = ::loadMore,
                                enabled = !loadingMore,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }
            item {
                Spacer(Modifier.height(YuanlaiSpacing.section))
                SectionTitle("发表回复")
                when {
                    connected == null -> {
                        Text(
                            if (accountState is AccountState.Expired) {
                                "登录已失效，重新连接并授权写入后即可回复。草稿会保留。"
                            } else {
                                "回复需要先连接 GitHub，并单独授权写入权限。草稿会保留。"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(YuanlaiSpacing.m))
                        OutlinedTextField(
                            value = draft,
                            onValueChange = { draft = it },
                            placeholder = { Text("先写草稿，连接后发送…") },
                            modifier = Modifier.fillMaxWidth(),
                            minLines = 3,
                        )
                        Spacer(Modifier.height(YuanlaiSpacing.m))
                        PrimaryButton(
                            text = "连接 GitHub 后回复",
                            onClick = onOpenLogin,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    !repository.hasWriteAccess() -> {
                        Text(
                            "已连接账号 ${connected.account.login}（只读）。" +
                                "回复属于写入操作，需要单独授权；草稿会保留。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(YuanlaiSpacing.m))
                        OutlinedTextField(
                            value = draft,
                            onValueChange = { draft = it },
                            placeholder = { Text("写下回复草稿…") },
                            modifier = Modifier.fillMaxWidth(),
                            minLines = 3,
                        )
                        Spacer(Modifier.height(YuanlaiSpacing.m))
                        PrimaryButton(
                            text = "授权写入后回复",
                            onClick = onOpenWriteLogin,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    else -> {
                        Text(
                            "将以 ${connected.account.login} 的身份公开回复到 " +
                                "${fullName.value} #$number。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(YuanlaiSpacing.m))
                        OutlinedTextField(
                            value = draft,
                            onValueChange = { draft = it },
                            placeholder = { Text("写下回复…") },
                            modifier = Modifier.fillMaxWidth(),
                            minLines = 3,
                        )
                        sendError?.let { message ->
                            Spacer(Modifier.height(YuanlaiSpacing.s))
                            Text(
                                "发送失败，草稿已保留：$message",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                        Spacer(Modifier.height(YuanlaiSpacing.m))
                        PrimaryButton(
                            text = if (sending) "正在发送…" else "发送回复",
                            onClick = { confirmSend = true },
                            enabled = draft.isNotBlank() && !sending,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                Spacer(Modifier.height(YuanlaiSpacing.xxl))
            }
        }
    }

    if (confirmSend && connected != null) {
        AlertDialog(
            onDismissRequest = { confirmSend = false },
            title = { Text("确认发送回复？") },
            text = {
                Text(
                    "目标：${fullName.value} #$number「$title」\n" +
                        "身份：${connected.account.login}\n\n" +
                        draft.trim().take(300),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmSend = false
                        sendReply()
                    },
                ) {
                    Text("确认发送")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmSend = false }) {
                    Text("再改改")
                }
            },
        )
    }
}

@Composable
private fun CommentRow(
    comment: IssueComment,
    fullName: RepoFullName,
    branch: String,
    imageQuality: ImageQuality,
) {
    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(vertical = YuanlaiSpacing.m)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(YuanlaiSpacing.s),
            ) {
                AvatarImage(
                    avatarUrl = comment.authorAvatarUrl,
                    login = comment.authorLogin,
                    size = YuanlaiIconSize.emptyAux,
                )
                Column {
                    Text(
                        comment.authorLogin,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    comment.createdAtEpochMs?.let { created ->
                        Text(
                            formatRelativeTime(
                                created,
                                System.currentTimeMillis(),
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            Spacer(Modifier.height(YuanlaiSpacing.s))
            MarkdownView(
                markdown = comment.body,
                owner = fullName.owner,
                repo = fullName.name,
                branch = branch,
                imageQuality = imageQuality,
            )
        }
    }
}

private const val COMMENT_PAGE_SIZE = 50
