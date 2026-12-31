package yuanlai.app.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import yuanlai.app.YuanlaiApp
import yuanlai.app.core.common.DataResult
import yuanlai.app.core.designsystem.YuanlaiSpacing
import yuanlai.app.core.designsystem.components.CardSkeleton
import yuanlai.app.core.designsystem.components.EmptyState
import yuanlai.app.core.designsystem.components.ErrorState
import yuanlai.app.core.designsystem.components.SearchInputField
import yuanlai.app.core.designsystem.components.SelectChip
import yuanlai.app.core.designsystem.icon.YuanlaiIcons
import yuanlai.app.core.model.RepoCard
import yuanlai.app.core.model.RepoFullName
import yuanlai.app.data.repository.CachePolicy
import yuanlai.app.data.repository.LibraryRepository
import yuanlai.app.data.repository.RepoRepository
import yuanlai.app.data.repository.SnapshotRepository
import yuanlai.app.data.repository.toCard
import yuanlai.app.navigation.parseGitHubRepoLink
import yuanlai.app.preferences.AppPreferences
import yuanlai.app.preferences.ImageQuality
import yuanlai.app.ui.components.RepoCardItem

enum class SearchFilter(
    val label: String,
    val qualifier: String,
) {
    ALL("全部", ""),
    ANDROID("安卓", "topic:android"),
    KOTLIN("Kotlin", "language:Kotlin"),
    PYTHON("Python", "language:Python"),
    RUST("Rust", "language:Rust"),
    HIGH_STAR("万星以上", "stars:>10000"),
    RECENT("近一年更新", "pushed:>2025-12-27"),
}

data class SearchUiState(
    val query: String = "",
    val filter: SearchFilter = SearchFilter.ALL,
    val loading: Boolean = false,
    val searched: Boolean = false,
    val results: List<RepoCard> = emptyList(),
    val localResults: List<RepoCard> = emptyList(),
    val history: List<String> = emptyList(),
    val error: String? = null,
    val imageQuality: ImageQuality = ImageQuality.HIGH,
)

class SearchViewModel(
    private val repoRepository: RepoRepository,
    private val snapshotRepository: SnapshotRepository,
    private val libraryRepository: LibraryRepository,
    preferences: AppPreferences,
) : ViewModel() {
    private val query = MutableStateFlow("")
    private val filter = MutableStateFlow(SearchFilter.ALL)
    private val loading = MutableStateFlow(false)
    private val searched = MutableStateFlow(false)
    private val results = MutableStateFlow<List<RepoCard>>(emptyList())
    private val localResults = MutableStateFlow<List<RepoCard>>(emptyList())
    private val error = MutableStateFlow<String?>(null)
    private var searchJob: Job? = null

    val uiState: StateFlow<SearchUiState> =
        combine(
            combine(query, filter, loading, searched) { q, f, l, s ->
                SearchUiState(query = q, filter = f, loading = l, searched = s)
            },
            combine(results, localResults, error) { r, local, e ->
                Triple(r, local, e)
            },
            libraryRepository.observeSearchHistory(),
            preferences.preferences,
        ) { base, extra, history, prefs ->
            base.copy(
                results = extra.first,
                localResults = extra.second,
                error = extra.third,
                history = history,
                imageQuality = prefs.imageQuality,
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = SearchUiState(),
        )

    fun onQueryChange(value: String) {
        query.value = value
        searchJob?.cancel()
        if (value.isBlank()) {
            searched.value = false
            results.value = emptyList()
            localResults.value = emptyList()
            error.value = null
            return
        }
        searchJob =
            viewModelScope.launch {
                delay(CachePolicy.SEARCH_DEBOUNCE_MS)
                search()
            }
    }

    fun selectFilter(value: SearchFilter) {
        filter.value = value
        if (query.value.isNotBlank()) {
            searchJob?.cancel()
            searchJob = viewModelScope.launch { search() }
        }
    }

    fun searchNow() {
        searchJob?.cancel()
        searchJob = viewModelScope.launch { search() }
    }

    private suspend fun search() {
        val keyword = query.value.trim()
        if (keyword.isBlank()) return
        loading.value = true
        error.value = null
        localResults.value = snapshotRepository.searchLocal(keyword)
        val qualifier = filter.value.qualifier
        val githubQuery =
            if (qualifier.isBlank()) keyword else "$keyword $qualifier"
        when (val result = repoRepository.search(githubQuery, sort = "stars")) {
            is DataResult.Success -> {
                results.value = result.value.map { it.toCard() }
                libraryRepository.recordSearch(keyword)
            }
            is DataResult.Failure -> {
                results.value = emptyList()
                error.value = result.error.message
            }
        }
        searched.value = true
        loading.value = false
    }

    fun deleteHistory(value: String) {
        viewModelScope.launch { libraryRepository.deleteSearchHistory(value) }
    }

    fun clearHistory() {
        viewModelScope.launch { libraryRepository.clearSearchHistory() }
    }

    companion object {
        fun factory(
            repoRepository: RepoRepository,
            snapshotRepository: SnapshotRepository,
            libraryRepository: LibraryRepository,
            preferences: AppPreferences,
        ): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    SearchViewModel(
                        repoRepository,
                        snapshotRepository,
                        libraryRepository,
                        preferences,
                    ) as T
            }
    }
}

private val hotKeywords =
    listOf("安卓应用", "自托管", "人工智能", "效率工具", "Kotlin", "本地优先")

@Composable
fun SearchScreen(
    onBack: () -> Unit,
    onRepo: (RepoFullName) -> Unit,
) {
    val context = LocalContext.current
    val container = (context.applicationContext as YuanlaiApp).container
    val viewModel: SearchViewModel =
        viewModel(
            factory =
                SearchViewModel.factory(
                    container.repoRepository,
                    container.snapshotRepository,
                    container.libraryRepository,
                    container.preferences,
                ),
        )
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val focusRequester = androidx.compose.runtime.remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    // 粘贴仓库链接直达详情，与深链共用同一解析（含子路径降级）。
    LaunchedEffect(state.query) {
        parseGitHubRepoLink(state.query)?.let(onRepo)
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.padding(
                start = YuanlaiSpacing.s,
                end = YuanlaiSpacing.page,
                top = YuanlaiSpacing.s,
            ),
        ) {
            androidx.compose.material3.IconButton(onClick = onBack) {
                androidx.compose.material3.Icon(
                    YuanlaiIcons.Back,
                    contentDescription = "返回",
                )
            }
            SearchInputField(
                value = state.query,
                onValueChange = viewModel::onQueryChange,
                placeholder = "搜项目、语言或仓库链接",
                onSearch = viewModel::searchNow,
                modifier =
                    Modifier
                        .weight(1f)
                        .focusRequester(focusRequester),
            )
        }
        Spacer(Modifier.height(YuanlaiSpacing.m))
        Row(
            Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = YuanlaiSpacing.page),
            horizontalArrangement = Arrangement.spacedBy(YuanlaiSpacing.s),
        ) {
            SearchFilter.entries.forEach { filter ->
                SelectChip(
                    text = filter.label,
                    selected = state.filter == filter,
                    onClick = { viewModel.selectFilter(filter) },
                )
            }
        }
        Spacer(Modifier.height(YuanlaiSpacing.m))
        when {
            state.query.isBlank() ->
                SearchHome(
                    history = state.history,
                    onKeyword = viewModel::onQueryChange,
                    onDeleteHistory = viewModel::deleteHistory,
                    onClearHistory = viewModel::clearHistory,
                )
            state.loading && state.results.isEmpty() ->
                Row(
                    Modifier.padding(horizontal = YuanlaiSpacing.page),
                    horizontalArrangement =
                        Arrangement.spacedBy(YuanlaiSpacing.cardGap),
                ) {
                    CardSkeleton(Modifier.weight(1f))
                    CardSkeleton(Modifier.weight(1f))
                }
            state.error != null &&
                state.results.isEmpty() &&
                state.localResults.isEmpty() ->
                ErrorState(
                    title = "搜索没成功",
                    description = state.error ?: "稍后再试。",
                    retryLabel = "重试",
                    onRetry = viewModel::searchNow,
                )
            state.searched &&
                state.results.isEmpty() &&
                state.localResults.isEmpty() ->
                EmptyState(
                    icon = YuanlaiIcons.Search,
                    title = "没找到相关项目",
                    description = "换个关键词试试，或看看热门搜索。也可以粘贴仓库链接直达。",
                    actionLabel = "看看热门",
                    onAction = { viewModel.onQueryChange(hotKeywords.first()) },
                )
            else -> {
                val merged =
                    (state.localResults + state.results)
                        .distinctBy { it.summary.fullName.value }
                if (state.error != null) {
                    Text(
                        "在线搜索没成功，先看本地结果。${state.error}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier =
                            Modifier.padding(horizontal = YuanlaiSpacing.page),
                    )
                    Spacer(Modifier.height(YuanlaiSpacing.m))
                }
                LazyVerticalStaggeredGrid(
                    columns = StaggeredGridCells.Fixed(2),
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
                    items(merged, key = { it.summary.fullName.value }) { card ->
                        RepoCardItem(
                            card = card,
                            imageQuality = state.imageQuality,
                            onClick = { onRepo(card.summary.fullName) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchHome(
    history: List<String>,
    onKeyword: (String) -> Unit,
    onDeleteHistory: (String) -> Unit,
    onClearHistory: () -> Unit,
) {
    Column(Modifier.padding(horizontal = YuanlaiSpacing.page)) {
        if (history.isNotEmpty()) {
            Row(Modifier.fillMaxWidth()) {
                Text(
                    "搜索历史",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f),
                )
                androidx.compose.material3.TextButton(onClick = onClearHistory) {
                    Text("清空")
                }
            }
            Spacer(Modifier.height(YuanlaiSpacing.s))
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(YuanlaiSpacing.s),
            ) {
                history.forEach { keyword ->
                    SelectChip(
                        text = keyword,
                        selected = false,
                        onClick = { onKeyword(keyword) },
                    )
                }
            }
            Spacer(Modifier.height(YuanlaiSpacing.section))
        }
        Text("热门搜索", style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(YuanlaiSpacing.s))
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(YuanlaiSpacing.s),
        ) {
            hotKeywords.forEach { keyword ->
                SelectChip(
                    text = keyword,
                    selected = false,
                    onClick = { onKeyword(keyword) },
                )
            }
        }
    }
}
