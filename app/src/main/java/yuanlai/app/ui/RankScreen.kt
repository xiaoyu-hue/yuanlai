package yuanlai.app.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import yuanlai.app.YuanlaiApp
import yuanlai.app.core.common.formatCount
import yuanlai.app.core.common.formatRelativeTime
import yuanlai.app.core.designsystem.YuanlaiIconSize
import yuanlai.app.core.designsystem.YuanlaiSpacing
import yuanlai.app.core.designsystem.components.CardSkeleton
import yuanlai.app.core.designsystem.components.EmptyState
import yuanlai.app.core.designsystem.components.SelectChip
import yuanlai.app.core.designsystem.icon.YuanlaiIcons
import yuanlai.app.core.model.RankKind
import yuanlai.app.core.model.RankRow
import yuanlai.app.core.model.RepoFullName
import yuanlai.app.data.repository.RankMethodology
import yuanlai.app.data.repository.SnapshotRepository

data class RankUiState(
    val loading: Boolean = true,
    val kind: RankKind = RankKind.TOTAL,
    val rows: List<RankRow> = emptyList(),
)

@OptIn(ExperimentalCoroutinesApi::class)
class RankViewModel(
    snapshotRepository: SnapshotRepository,
) : ViewModel() {
    private val kind = MutableStateFlow(RankKind.TOTAL)

    val uiState: StateFlow<RankUiState> =
        kind
            .flatMapLatest { selected ->
                snapshotRepository.observeRank(selected).map { rows ->
                    RankUiState(loading = false, kind = selected, rows = rows)
                }
            }.stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = RankUiState(),
            )

    fun select(kind: RankKind) {
        this.kind.value = kind
    }

    companion object {
        fun factory(snapshotRepository: SnapshotRepository): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T = RankViewModel(snapshotRepository) as T
            }
    }
}

private val rankTabs =
    listOf(
        RankKind.TOTAL to "总榜",
        RankKind.STAR_GROWTH to "涨星榜",
        RankKind.RISING to "新锐榜",
        RankKind.ACTIVE to "活跃榜",
    )

/**
 * 热榜页：总榜、涨星榜、新锐榜、活跃榜来自随包快照，口径与数据时间明示。
 * 涨星榜数据不足时显示积累中说明，不凑数、不展示空榜冒充。
 */
@Composable
fun RankScreen(onRepo: (RepoFullName) -> Unit) {
    val context = LocalContext.current
    val container = (context.applicationContext as YuanlaiApp).container
    val viewModel: RankViewModel =
        viewModel(factory = RankViewModel.factory(container.snapshotRepository))
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    var showMethodology by rememberSaveable { mutableStateOf(true) }

    Column(Modifier.fillMaxSize()) {
        Text(
            "热榜",
            style = MaterialTheme.typography.displaySmall,
            modifier =
                Modifier.padding(
                    start = YuanlaiSpacing.page,
                    top = YuanlaiSpacing.page,
                ),
        )
        Spacer(Modifier.height(YuanlaiSpacing.m))
        Row(
            Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = YuanlaiSpacing.page),
            horizontalArrangement = Arrangement.spacedBy(YuanlaiSpacing.s),
        ) {
            rankTabs.forEach { (kind, label) ->
                SelectChip(
                    text = label,
                    selected = state.kind == kind,
                    onClick = { viewModel.select(kind) },
                )
            }
        }
        Spacer(Modifier.height(YuanlaiSpacing.s))
        if (showMethodology) {
            val computedAt = state.rows.firstOrNull()?.computedAtEpochMs
            val stale =
                computedAt != null &&
                    System.currentTimeMillis() - computedAt > 7L * 24 * 3600 * 1000
            Text(
                buildString {
                    append(RankMethodology.of(state.kind))
                    if (computedAt != null) {
                        append("，数据时间 ")
                        append(
                            formatRelativeTime(
                                computedAt,
                                System.currentTimeMillis(),
                            ),
                        )
                    }
                    append("。")
                    if (stale) append("快照较旧，等待新版装载。")
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = YuanlaiSpacing.page),
            )
            Spacer(Modifier.height(YuanlaiSpacing.m))
        }
        when {
            state.loading ->
                Column(Modifier.padding(horizontal = YuanlaiSpacing.page)) {
                    CardSkeleton(Modifier.fillMaxWidth())
                }
            state.rows.isEmpty() ->
                if (state.kind == RankKind.STAR_GROWTH) {
                    EmptyState(
                        icon = YuanlaiIcons.Rank,
                        title = "涨星数据积累中",
                        description =
                            "涨星榜按候选池内近 7 天 Star 增量排序，" +
                                "来自自有快照差分。连续记录满 7 天、" +
                                "窗口完整且非异常的项目才会入榜；" +
                                "数据不足时不凑数。候选池为各频道热门项目并集，" +
                                "不是全站排名。",
                    )
                } else {
                    EmptyState(
                        icon = YuanlaiIcons.Rank,
                        title = "这个榜单暂时没有数据",
                        description = "随包快照装载完成后榜单会出现在这里。",
                    )
                }
            else ->
                LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                    items(state.rows, key = { it.card.summary.fullName.value }) { row ->
                        RankRowItem(row, state.kind) { onRepo(row.card.summary.fullName) }
                        HorizontalDivider(
                            modifier = Modifier.padding(start = YuanlaiSpacing.page),
                            color = MaterialTheme.colorScheme.outlineVariant,
                        )
                    }
                }
        }
    }
}

@Composable
private fun RankRowItem(
    row: RankRow,
    kind: RankKind,
    onClick: () -> Unit,
) {
    val card = row.card
    Surface(
        onClick = onClick,
        color = MaterialTheme.colorScheme.background,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier
                .heightIn(min = YuanlaiSpacing.listRowMinHeight)
                .padding(
                    horizontal = YuanlaiSpacing.page,
                    vertical = YuanlaiSpacing.m,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                row.position.toString(),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color =
                    if (row.position <= 3) {
                        MaterialTheme.colorScheme.tertiary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                modifier = Modifier.width(YuanlaiSpacing.xl),
            )
            Column(Modifier.weight(1f)) {
                Text(
                    card.guide?.title ?: card.summary.fullName.name,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    card.guide?.oneLiner
                        ?: card.summary.description
                        ?: card.summary.fullName.value,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(YuanlaiSpacing.s))
            Icon(
                YuanlaiIcons.Star,
                contentDescription = null,
                modifier = Modifier.size(YuanlaiIconSize.inline),
                tint = MaterialTheme.colorScheme.tertiary,
            )
            Spacer(Modifier.width(YuanlaiSpacing.xs))
            Text(
                if (kind == RankKind.STAR_GROWTH) {
                    "+${formatCount(row.metricValue.toInt())} / 7天"
                } else {
                    formatCount(row.metricValue.toInt())
                },
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
