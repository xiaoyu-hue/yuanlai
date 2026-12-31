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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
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
import yuanlai.app.core.designsystem.components.SelectChip
import yuanlai.app.core.designsystem.icon.YuanlaiIcons
import yuanlai.app.core.model.IssueSummary
import yuanlai.app.core.model.RepoFullName
import yuanlai.app.ui.components.Phase2Scaffold

/**
 * 议题列表（W2-05）：公开仓库无需登录可看，回复在议题详情里单独授权。
 * 拉取请求与议题同列时明示区分。
 */
@Composable
fun IssuesScreen(
    fullName: RepoFullName,
    onBack: () -> Unit,
    onIssue: (IssueSummary) -> Unit,
) {
    val context = LocalContext.current
    val container = (context.applicationContext as YuanlaiApp).container
    val repository = container.accountRepository
    val scope = rememberCoroutineScope()

    var filter by remember { mutableStateOf("open") }
    var issues by remember { mutableStateOf<List<IssueSummary>>(emptyList()) }
    var page by remember { mutableStateOf(1) }
    var loading by remember { mutableStateOf(true) }
    var loadingMore by remember { mutableStateOf(false) }
    var hasMore by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var reloadTick by remember { mutableStateOf(0) }

    LaunchedEffect(fullName, filter, reloadTick) {
        loading = true
        errorMessage = null
        page = 1
        when (val result = repository.issues(fullName, filter, page = 1)) {
            is DataResult.Success -> {
                issues = result.value
                hasMore = result.value.size >= ISSUE_PAGE_SIZE
            }
            is DataResult.Failure -> {
                issues = emptyList()
                errorMessage = result.error.message
            }
        }
        loading = false
    }

    fun loadMore() {
        if (loadingMore || !hasMore) return
        loadingMore = true
        scope.launch {
            val nextPage = page + 1
            when (val result = repository.issues(fullName, filter, nextPage)) {
                is DataResult.Success -> {
                    val known = issues.map { it.number }.toSet()
                    issues = issues + result.value.filter { it.number !in known }
                    page = nextPage
                    hasMore = result.value.size >= ISSUE_PAGE_SIZE
                    errorMessage = null
                }
                is DataResult.Failure -> errorMessage = result.error.message
            }
            loadingMore = false
        }
    }

    Phase2Scaffold(title = "${fullName.value} 议题", onBack = onBack) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            Row(
                Modifier.padding(
                    horizontal = YuanlaiSpacing.page,
                    vertical = YuanlaiSpacing.m,
                ),
                horizontalArrangement = Arrangement.spacedBy(YuanlaiSpacing.s),
            ) {
                listOf("open" to "开放", "closed" to "已关闭", "all" to "全部")
                    .forEach { (value, label) ->
                        SelectChip(
                            text = label,
                            selected = filter == value,
                            onClick = { filter = value },
                        )
                    }
            }
            when {
                loading ->
                    Column(
                        Modifier.padding(horizontal = YuanlaiSpacing.page),
                    ) {
                        CardSkeleton(Modifier.fillMaxWidth())
                    }
                issues.isEmpty() && errorMessage != null ->
                    ErrorState(
                        title = "议题没加载到",
                        description = errorMessage ?: "稍后再试。",
                        retryLabel = "重试",
                        onRetry = { reloadTick++ },
                    )
                issues.isEmpty() ->
                    EmptyState(
                        icon = YuanlaiIcons.Note,
                        title = "这里没有议题",
                        description =
                            when (filter) {
                                "open" -> "当前没有开放议题，项目维护状态不错。"
                                "closed" -> "还没有已关闭的议题。"
                                else -> "这个项目还没有议题记录。"
                            },
                    )
                else ->
                    LazyColumn(Modifier.fillMaxSize()) {
                        items(issues, key = { it.number }) { issue ->
                            IssueRow(issue = issue, onClick = { onIssue(issue) })
                            HorizontalDivider(
                                modifier =
                                    Modifier.padding(
                                        start = YuanlaiSpacing.page,
                                    ),
                                color =
                                    MaterialTheme.colorScheme.outlineVariant,
                            )
                        }
                        item {
                            Column(
                                Modifier.padding(
                                    horizontal = YuanlaiSpacing.page,
                                ),
                            ) {
                                Spacer(Modifier.height(YuanlaiSpacing.page))
                                if (errorMessage != null) {
                                    Text(
                                        errorMessage.orEmpty(),
                                        style =
                                            MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                    Spacer(Modifier.height(YuanlaiSpacing.s))
                                }
                                if (hasMore) {
                                    SecondaryButton(
                                        text =
                                            if (loadingMore) {
                                                "正在加载…"
                                            } else {
                                                "加载更多"
                                            },
                                        onClick = ::loadMore,
                                        enabled = !loadingMore,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                } else {
                                    Text(
                                        "已经到底了。",
                                        style =
                                            MaterialTheme.typography.bodySmall,
                                        color =
                                            MaterialTheme.colorScheme
                                                .onSurfaceVariant,
                                    )
                                }
                                Spacer(Modifier.height(YuanlaiSpacing.xxl))
                            }
                        }
                    }
            }
        }
    }
}

@Composable
private fun IssueRow(
    issue: IssueSummary,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        color = MaterialTheme.colorScheme.background,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            Modifier.padding(
                horizontal = YuanlaiSpacing.page,
                vertical = YuanlaiSpacing.m,
            ),
        ) {
            Text(
                "#${issue.number} ${issue.title}",
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(YuanlaiSpacing.xs))
            Text(
                buildString {
                    append(issue.authorLogin)
                    append(" · ${issue.commentCount} 条评论")
                    issue.updatedAtEpochMs?.let { updated ->
                        append(" · ")
                        append(
                            formatRelativeTime(
                                updated,
                                System.currentTimeMillis(),
                            ),
                        )
                        append("更新")
                    }
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val tags =
                buildList {
                    if (issue.isPullRequest) add("拉取请求")
                    add(if (issue.state == "open") "开放" else "已关闭")
                    addAll(issue.labels.take(3))
                }
            Spacer(Modifier.height(YuanlaiSpacing.xs))
            Row(horizontalArrangement = Arrangement.spacedBy(YuanlaiSpacing.xs)) {
                tags.forEach { tag ->
                    InfoTag(
                        text = tag,
                        emphasized = tag == "拉取请求",
                    )
                }
            }
        }
    }
}

private const val ISSUE_PAGE_SIZE = 30
