package yuanlai.app.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import yuanlai.app.YuanlaiApp
import yuanlai.app.core.designsystem.YuanlaiSpacing
import yuanlai.app.core.designsystem.components.CardSkeleton
import yuanlai.app.core.designsystem.components.EmptyState
import yuanlai.app.core.designsystem.components.OfflineBanner
import yuanlai.app.core.designsystem.components.SearchEntryBar
import yuanlai.app.core.designsystem.components.SelectChip
import yuanlai.app.core.designsystem.components.YuanlaiBottomSheet
import yuanlai.app.core.designsystem.icon.YuanlaiIcons
import yuanlai.app.core.model.Channels
import yuanlai.app.core.model.RepoCard
import yuanlai.app.core.model.RepoFullName
import yuanlai.app.ui.components.RepoCardItem
import yuanlai.app.ui.components.shareRepo

/**
 * 发现页：搜索入口、频道胶囊、双列瀑布流。
 * 冷启动内容来自随包快照，零请求；下拉刷新单次补充请求。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiscoverScreen(
    onSearch: () -> Unit,
    onRepo: (RepoFullName) -> Unit,
) {
    val context = LocalContext.current
    val container = (context.applicationContext as YuanlaiApp).container
    val viewModel: DiscoverViewModel =
        viewModel(
            factory =
                DiscoverViewModel.factory(
                    container.snapshotRepository,
                    container.repoRepository,
                    container.libraryRepository,
                    container.preferences,
                ),
        )
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val gridState = rememberLazyStaggeredGridState()
    val snackbarHostState = remember { SnackbarHostState() }
    var menuCard by remember { mutableStateOf<RepoCard?>(null) }

    LaunchedEffect(state.message) {
        state.message?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.consumeMessage()
        }
    }

    Column(Modifier.fillMaxSize()) {
        Text(
            "源来",
            style = MaterialTheme.typography.titleLarge,
            modifier =
                Modifier.padding(
                    start = YuanlaiSpacing.page,
                    top = YuanlaiSpacing.page,
                ),
        )
        Spacer(Modifier.height(YuanlaiSpacing.m))
        SearchEntryBar(
            placeholder = "搜项目、语言或仓库链接",
            onClick = onSearch,
            modifier = Modifier.padding(horizontal = YuanlaiSpacing.page),
        )
        Spacer(Modifier.height(YuanlaiSpacing.m))
        Row(
            Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = YuanlaiSpacing.page),
            horizontalArrangement = Arrangement.spacedBy(YuanlaiSpacing.s),
        ) {
            SelectChip(
                text = "全部",
                selected = state.channelId == null,
                onClick = { viewModel.selectChannel(null) },
            )
            Channels.ALL.forEach { channel ->
                SelectChip(
                    text = channel.name,
                    selected = state.channelId == channel.id,
                    onClick = { viewModel.selectChannel(channel.id) },
                )
            }
        }
        Spacer(Modifier.height(YuanlaiSpacing.m))
        if (state.message != null) {
            OfflineBanner(
                text = "在线补充没成功，正在看随包快照内容。",
                modifier = Modifier.padding(horizontal = YuanlaiSpacing.page),
            )
            Spacer(Modifier.height(YuanlaiSpacing.m))
        }
        when {
            state.loading ->
                Row(
                    Modifier.padding(horizontal = YuanlaiSpacing.page),
                    horizontalArrangement =
                        Arrangement.spacedBy(YuanlaiSpacing.cardGap),
                ) {
                    CardSkeleton(Modifier.weight(1f))
                    CardSkeleton(Modifier.weight(1f))
                }
            state.cards.isEmpty() ->
                EmptyState(
                    icon = YuanlaiIcons.Discover,
                    title = "这个频道暂时没有项目",
                    description = "随包快照装载完成后这里会有精选项目。也可以先去搜索看看。",
                    actionLabel = "去搜索",
                    onAction = onSearch,
                )
            else ->
                PullToRefreshBox(
                    isRefreshing = state.refreshing,
                    onRefresh = viewModel::refresh,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    LazyVerticalStaggeredGrid(
                        columns = StaggeredGridCells.Fixed(2),
                        state = gridState,
                        contentPadding =
                            PaddingValues(
                                horizontal = YuanlaiSpacing.page,
                                vertical = YuanlaiSpacing.xs,
                            ),
                        horizontalArrangement =
                            Arrangement.spacedBy(YuanlaiSpacing.cardGap),
                        verticalItemSpacing = YuanlaiSpacing.cardGap,
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        items(
                            state.cards,
                            key = { it.summary.fullName.value },
                        ) { card ->
                            RepoCardItem(
                                card = card,
                                imageQuality = state.imageQuality,
                                onClick = { onRepo(card.summary.fullName) },
                                onLongClick = { menuCard = card },
                            )
                        }
                    }
                }
        }
        SnackbarHost(snackbarHostState)
    }

    menuCard?.let { card ->
        YuanlaiBottomSheet(onDismiss = { menuCard = null }) {
            Column(
                Modifier.padding(
                    horizontal = YuanlaiSpacing.page,
                    vertical = YuanlaiSpacing.m,
                ),
                verticalArrangement = Arrangement.spacedBy(YuanlaiSpacing.s),
            ) {
                Text(
                    card.guide?.title ?: card.summary.fullName.value,
                    style = MaterialTheme.typography.titleMedium,
                )
                MenuAction("收藏到本机") {
                    viewModel.toggleFavorite(card, true)
                    menuCard = null
                }
                MenuAction("喜欢") {
                    viewModel.toggleLike(card, true)
                    menuCard = null
                }
                MenuAction("分享") {
                    shareRepo(context, card)
                    menuCard = null
                }
                MenuAction("打开详情") {
                    menuCard = null
                    onRepo(card.summary.fullName)
                }
                Spacer(Modifier.height(YuanlaiSpacing.page))
            }
        }
    }
}

@Composable
internal fun MenuAction(
    label: String,
    onClick: () -> Unit,
) {
    androidx.compose.material3.TextButton(
        onClick = onClick,
        modifier = Modifier.height(YuanlaiSpacing.minTouchTarget),
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}
