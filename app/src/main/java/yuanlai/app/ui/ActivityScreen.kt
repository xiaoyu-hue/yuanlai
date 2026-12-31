package yuanlai.app.ui

import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import yuanlai.app.YuanlaiApp
import yuanlai.app.core.common.DataResult
import yuanlai.app.core.common.formatRelativeTime
import yuanlai.app.core.designsystem.YuanlaiIconSize
import yuanlai.app.core.designsystem.YuanlaiSpacing
import yuanlai.app.core.designsystem.components.CardSkeleton
import yuanlai.app.core.designsystem.components.EmptyState
import yuanlai.app.core.designsystem.components.ErrorState
import yuanlai.app.core.designsystem.components.OfflineBanner
import yuanlai.app.core.designsystem.components.SecondaryButton
import yuanlai.app.core.designsystem.components.SelectChip
import yuanlai.app.core.designsystem.icon.YuanlaiIcons
import yuanlai.app.core.model.ActivityItem
import yuanlai.app.core.model.AuthorInfo
import yuanlai.app.core.model.RepoFullName
import yuanlai.app.data.repository.AccountState
import yuanlai.app.ui.components.AccountGate
import yuanlai.app.ui.components.AvatarImage
import yuanlai.app.ui.components.Phase2Scaffold

/**
 * 关注动态页（W2-04）：关注的人最近 Star、关注、发布了什么。
 * 分页加载；网络失败时数据层回退上次缓存，页面明示口径。
 */
@Composable
fun ActivityScreen(
    onBack: () -> Unit,
    onOpenLogin: () -> Unit,
    onRepo: (RepoFullName) -> Unit,
    onAuthor: (String) -> Unit,
) {
    val context = LocalContext.current
    val container = (context.applicationContext as YuanlaiApp).container
    val repository = container.accountRepository
    val accountState by repository.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    var items by remember { mutableStateOf<List<ActivityItem>>(emptyList()) }
    var following by remember { mutableStateOf<List<AuthorInfo>>(emptyList()) }
    var page by remember { mutableStateOf(1) }
    var loading by remember { mutableStateOf(true) }
    var loadingMore by remember { mutableStateOf(false) }
    var hasMore by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var reloadTick by remember { mutableStateOf(0) }

    val connected = accountState is AccountState.Connected
    LaunchedEffect(connected, reloadTick) {
        if (!connected) return@LaunchedEffect
        loading = items.isEmpty()
        errorMessage = null
        page = 1
        when (val result = repository.activity(page = 1)) {
            is DataResult.Success -> {
                items = result.value
                hasMore = result.value.size >= ACTIVITY_PAGE_SIZE
            }
            is DataResult.Failure -> errorMessage = result.error.message
        }
        loading = false
        val followingResult = repository.following()
        if (followingResult is DataResult.Success) {
            following = followingResult.value
        }
    }

    fun loadMore() {
        if (loadingMore || !hasMore) return
        loadingMore = true
        scope.launch {
            val nextPage = page + 1
            when (val result = repository.activity(page = nextPage)) {
                is DataResult.Success -> {
                    val known = items.map { it.id }.toSet()
                    val fresh = result.value.filter { it.id !in known }
                    items = items + fresh
                    page = nextPage
                    hasMore = result.value.size >= ACTIVITY_PAGE_SIZE
                    errorMessage = null
                }
                is DataResult.Failure -> errorMessage = result.error.message
            }
            loadingMore = false
        }
    }

    Phase2Scaffold(title = "关注动态", onBack = onBack) { padding ->
        when {
            !connected ->
                AccountGate(
                    state = accountState,
                    featureName = "关注动态",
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
            items.isEmpty() && errorMessage != null ->
                Column(
                    Modifier
                        .fillMaxSize()
                        .padding(padding),
                ) {
                    ErrorState(
                        title = "动态没加载到",
                        description = errorMessage ?: "稍后再试。",
                        retryLabel = "重试",
                        onRetry = { reloadTick++ },
                    )
                }
            items.isEmpty() ->
                Column(
                    Modifier
                        .fillMaxSize()
                        .padding(padding),
                ) {
                    EmptyState(
                        icon = YuanlaiIcons.Profile,
                        title = "暂时没有动态",
                        description = "你关注的人最近没有新的 Star、关注或发布。关注更多作者后，动态会出现在这里。",
                    )
                }
            else ->
                LazyColumn(
                    Modifier
                        .fillMaxSize()
                        .padding(padding),
                ) {
                    if (errorMessage != null) {
                        item {
                            OfflineBanner(
                                text = "刚才没连上，正在看上次缓存的动态。${errorMessage.orEmpty()}",
                                modifier =
                                    Modifier.padding(
                                        horizontal = YuanlaiSpacing.page,
                                        vertical = YuanlaiSpacing.s,
                                    ),
                            )
                        }
                    }
                    if (following.isNotEmpty()) {
                        item {
                            Column(
                                Modifier.padding(
                                    horizontal = YuanlaiSpacing.page,
                                ),
                            ) {
                                Spacer(Modifier.height(YuanlaiSpacing.page))
                                SectionTitle("我关注的人（${following.size}）")
                                Row(
                                    Modifier.horizontalScroll(
                                        rememberScrollState(),
                                    ),
                                    horizontalArrangement =
                                        Arrangement.spacedBy(YuanlaiSpacing.s),
                                ) {
                                    following.forEach { author ->
                                        SelectChip(
                                            text = author.login,
                                            selected = false,
                                            onClick = { onAuthor(author.login) },
                                        )
                                    }
                                }
                                Spacer(Modifier.height(YuanlaiSpacing.section))
                                SectionTitle("最近动态")
                            }
                        }
                    }
                    items(items, key = { it.id }) { item ->
                        ActivityRow(
                            item = item,
                            onRepo = onRepo,
                            onAuthor = onAuthor,
                        )
                        HorizontalDivider(
                            modifier =
                                Modifier.padding(start = YuanlaiSpacing.page),
                            color = MaterialTheme.colorScheme.outlineVariant,
                        )
                    }
                    item {
                        Column(
                            Modifier.padding(horizontal = YuanlaiSpacing.page),
                        ) {
                            Spacer(Modifier.height(YuanlaiSpacing.page))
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
                                    "已经到底了。断网时这里显示上次缓存的动态。",
                                    style = MaterialTheme.typography.bodySmall,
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

@Composable
private fun ActivityRow(
    item: ActivityItem,
    onRepo: (RepoFullName) -> Unit,
    onAuthor: (String) -> Unit,
) {
    Surface(
        onClick = {
            val repo = item.repoFullName
            if (repo != null) onRepo(repo) else onAuthor(item.actorLogin)
        },
        color = MaterialTheme.colorScheme.background,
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
            AvatarImage(
                avatarUrl = item.actorAvatarUrl,
                login = item.actorLogin,
                size = YuanlaiIconSize.emptyAux,
            )
            Column(Modifier.weight(1f)) {
                Text(
                    item.summary,
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    buildString {
                        item.repoFullName?.let { append(it.value) }
                        item.createdAtEpochMs?.let { created ->
                            if (isNotEmpty()) append(" · ")
                            append(
                                formatRelativeTime(
                                    created,
                                    System.currentTimeMillis(),
                                ),
                            )
                        }
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private const val ACTIVITY_PAGE_SIZE = 30
