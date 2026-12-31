package yuanlai.app.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import yuanlai.app.YuanlaiApp
import yuanlai.app.core.common.formatRelativeTime
import yuanlai.app.core.designsystem.YuanlaiSpacing
import yuanlai.app.core.designsystem.components.EmptyState
import yuanlai.app.core.designsystem.components.SearchInputField
import yuanlai.app.core.designsystem.components.SelectChip
import yuanlai.app.core.designsystem.icon.YuanlaiIcons
import yuanlai.app.core.model.Note
import yuanlai.app.core.model.RepoCard
import yuanlai.app.core.model.RepoFullName
import yuanlai.app.data.repository.LibraryRepository
import yuanlai.app.data.repository.RepoRepository
import yuanlai.app.data.repository.SnapshotRepository
import yuanlai.app.data.repository.toCard
import yuanlai.app.preferences.AppPreferences
import yuanlai.app.preferences.ImageQuality
import yuanlai.app.preferences.UserPreferences
import yuanlai.app.ui.components.RepoCardItem
import androidx.compose.foundation.lazy.staggeredgrid.items as gridItems

private data class LibraryInputs(
    val favorites: List<yuanlai.app.core.model.Favorite>,
    val likes: List<RepoFullName>,
    val notes: List<Note>,
    val history: List<yuanlai.app.core.model.HistoryEntry>,
    val prefs: UserPreferences,
)

enum class LibraryTab(
    val label: String,
) {
    FAVORITES("收藏"),
    LIKES("喜欢"),
    NOTES("笔记"),
    HISTORY("历史"),
}

data class LibraryUiState(
    val favorites: List<RepoCard> = emptyList(),
    val likes: List<RepoCard> = emptyList(),
    val notes: List<Pair<Note, RepoCard?>> = emptyList(),
    val history: List<RepoCard> = emptyList(),
    val imageQuality: ImageQuality = ImageQuality.HIGH,
)

class LibraryViewModel(
    private val libraryRepository: LibraryRepository,
    private val repoRepository: RepoRepository,
    private val snapshotRepository: SnapshotRepository,
    preferences: AppPreferences,
) : ViewModel() {
    private val refreshTick = MutableStateFlow(0)

    @OptIn(ExperimentalCoroutinesApi::class)
    val uiState: StateFlow<LibraryUiState> =
        combine(
            libraryRepository.observeFavorites(),
            libraryRepository.observeLikes(),
            libraryRepository.observeNotes(),
            libraryRepository.observeHistory(),
            combine(refreshTick, preferences.preferences) { _, prefs -> prefs },
        ) { favorites, likes, notes, history, prefs ->
            LibraryInputs(favorites, likes, notes, history, prefs)
        }.mapLatest { inputs ->
            val favorites = inputs.favorites
            val likes = inputs.likes
            val notes = inputs.notes
            val history = inputs.history
            val prefs = inputs.prefs
            val names =
                (
                    favorites.map { it.fullName.value } +
                        likes.map { it.value } +
                        notes.map { it.fullName.value } +
                        history.map { it.fullName.value }
                ).distinct()
            val summaries = repoRepository.cachedSummaries(names)

            fun cardOf(fullName: RepoFullName): RepoCard =
                summaries[fullName.value]?.toCard()
                    ?: placeholderCard(fullName)
            LibraryUiState(
                favorites = favorites.map { cardOf(it.fullName) },
                likes = likes.map { cardOf(it) },
                notes =
                    notes.map { note ->
                        note to cardOf(note.fullName)
                    },
                history = history.map { cardOf(it.fullName) },
                imageQuality = prefs.imageQuality,
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = LibraryUiState(),
        )

    fun setFavorite(
        fullName: RepoFullName,
        favorite: Boolean,
    ) {
        viewModelScope.launch {
            libraryRepository.setFavorite(fullName, favorite)
        }
    }

    fun saveNote(
        fullName: RepoFullName,
        body: String,
    ) {
        viewModelScope.launch {
            libraryRepository.saveNote(fullName, body)
        }
    }

    fun clearHistory() {
        viewModelScope.launch { libraryRepository.clearHistory() }
    }

    private fun placeholderCard(fullName: RepoFullName): RepoCard =
        yuanlai.app.core.model
            .RepoSummary(
                fullName = fullName,
                ownerLogin = fullName.owner,
                ownerAvatarUrl = null,
                description = "本地暂无这个项目的摘要，点开后会在线补齐。",
                language = null,
                starCount = 0,
                forkCount = 0,
                licenseName = null,
                topics = emptyList(),
                pushedAtEpochMs = null,
                isArchived = false,
            ).toCard()

    companion object {
        fun factory(
            libraryRepository: LibraryRepository,
            repoRepository: RepoRepository,
            snapshotRepository: SnapshotRepository,
            preferences: AppPreferences,
        ): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    LibraryViewModel(
                        libraryRepository,
                        repoRepository,
                        snapshotRepository,
                        preferences,
                    ) as T
            }
    }
}

/**
 * 收藏页：收藏、喜欢、笔记、历史四页签，全部只存本机、离线可用。
 * 取消收藏与删除笔记可撤销。
 */
@Composable
fun LibraryScreen(
    onDiscover: () -> Unit,
    onRepo: (RepoFullName) -> Unit,
) {
    val context = LocalContext.current
    val container = (context.applicationContext as YuanlaiApp).container
    val viewModel: LibraryViewModel =
        viewModel(
            factory =
                LibraryViewModel.factory(
                    container.libraryRepository,
                    container.repoRepository,
                    container.snapshotRepository,
                    container.preferences,
                ),
        )
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(LibraryTab.FAVORITES) }
    var filter by rememberSaveable { mutableStateOf("") }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var editingNote by remember { mutableStateOf<Note?>(null) }

    fun matches(card: RepoCard): Boolean =
        filter.isBlank() ||
            card.summary.fullName.value
                .contains(filter, ignoreCase = true) ||
            card.guide?.title?.contains(filter) == true

    Column(Modifier.fillMaxSize()) {
        Text(
            "收藏",
            style = MaterialTheme.typography.titleLarge,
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
            LibraryTab.entries.forEach { entry ->
                SelectChip(
                    text = entry.label,
                    selected = tab == entry,
                    onClick = { tab = entry },
                )
            }
        }
        Spacer(Modifier.height(YuanlaiSpacing.m))
        SearchInputField(
            value = filter,
            onValueChange = { filter = it },
            placeholder = "在本页里搜",
            onSearch = {},
            modifier = Modifier.padding(horizontal = YuanlaiSpacing.page),
        )
        Spacer(Modifier.height(YuanlaiSpacing.m))
        Box(Modifier.weight(1f)) {
            when (tab) {
                LibraryTab.FAVORITES -> {
                    val cards = state.favorites.filter(::matches)
                    if (cards.isEmpty()) {
                        EmptyState(
                            icon = YuanlaiIcons.Library,
                            title = "还没有收藏",
                            description =
                                "在发现页看到喜欢的项目，点收藏就会出现在这里。" +
                                    "收藏只存在这台手机上，不登录也能用。",
                            actionLabel = "去发现页逛逛",
                            onAction = onDiscover,
                        )
                    } else {
                        CardGrid(cards, state.imageQuality, onRepo) { card ->
                            viewModel.setFavorite(card.summary.fullName, false)
                            scope.launch {
                                val result =
                                    snackbarHostState.showSnackbar(
                                        message = "已取消收藏",
                                        actionLabel = "撤销",
                                    )
                                if (result ==
                                    SnackbarResult.ActionPerformed
                                ) {
                                    viewModel.setFavorite(
                                        card.summary.fullName,
                                        true,
                                    )
                                }
                            }
                        }
                    }
                }
                LibraryTab.LIKES -> {
                    val cards = state.likes.filter(::matches)
                    if (cards.isEmpty()) {
                        EmptyState(
                            icon = YuanlaiIcons.Heart,
                            title = "还没有喜欢的项目",
                            description = "在详情页点爱心，喜欢的项目会出现在这里。",
                            actionLabel = "去发现页逛逛",
                            onAction = onDiscover,
                        )
                    } else {
                        CardGrid(cards, state.imageQuality, onRepo, null)
                    }
                }
                LibraryTab.NOTES -> {
                    val notes =
                        state.notes.filter { (note, card) ->
                            filter.isBlank() ||
                                note.body.contains(filter) ||
                                card?.let(::matches) == true
                        }
                    if (notes.isEmpty()) {
                        EmptyState(
                            icon = YuanlaiIcons.Note,
                            title = "还没有笔记",
                            description =
                                "在详情页点笔记图标，记下为什么收藏它。" +
                                    "笔记只存在这台手机上。",
                            actionLabel = "去发现页逛逛",
                            onAction = onDiscover,
                        )
                    } else {
                        LazyColumn(
                            contentPadding =
                                PaddingValues(
                                    horizontal = YuanlaiSpacing.page,
                                ),
                            verticalArrangement =
                                Arrangement.spacedBy(YuanlaiSpacing.cardGap),
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            items(
                                notes,
                                key = { it.first.fullName.value },
                            ) { (note, card) ->
                                Surface(
                                    onClick = { editingNote = note },
                                    shape =
                                        yuanlai.app.core.designsystem
                                            .YuanlaiShapes.l,
                                    color = MaterialTheme.colorScheme.surface,
                                    border =
                                        androidx.compose.foundation
                                            .BorderStroke(
                                                1.dp,
                                                MaterialTheme.colorScheme
                                                    .outlineVariant,
                                            ),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Column(
                                        Modifier.padding(
                                            YuanlaiSpacing.cardPadding,
                                        ),
                                    ) {
                                        Text(
                                            card?.guide?.title
                                                ?: note.fullName.value,
                                            style =
                                                MaterialTheme.typography
                                                    .titleSmall,
                                        )
                                        Spacer(
                                            Modifier.height(YuanlaiSpacing.xs),
                                        )
                                        Text(
                                            note.body,
                                            style =
                                                MaterialTheme.typography
                                                    .bodyMedium,
                                            maxLines = 4,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Spacer(
                                            Modifier.height(YuanlaiSpacing.s),
                                        )
                                        Row {
                                            Text(
                                                formatRelativeTime(
                                                    note.updatedAtEpochMs,
                                                    System.currentTimeMillis(),
                                                ) + "更新",
                                                style =
                                                    MaterialTheme.typography
                                                        .labelMedium,
                                                color =
                                                    MaterialTheme
                                                        .colorScheme
                                                        .onSurfaceVariant,
                                                modifier = Modifier.weight(1f),
                                            )
                                            TextButton(
                                                onClick = {
                                                    onRepo(note.fullName)
                                                },
                                            ) {
                                                Text("打开项目")
                                            }
                                            TextButton(
                                                onClick = {
                                                    viewModel.saveNote(
                                                        note.fullName,
                                                        "",
                                                    )
                                                    scope.launch {
                                                        val result =
                                                            snackbarHostState
                                                                .showSnackbar(
                                                                    message =
                                                                        "笔记已删除",
                                                                    actionLabel =
                                                                        "撤销",
                                                                )
                                                        if (result ==
                                                            SnackbarResult
                                                                .ActionPerformed
                                                        ) {
                                                            viewModel
                                                                .saveNote(
                                                                    note
                                                                        .fullName,
                                                                    note.body,
                                                                )
                                                        }
                                                    }
                                                },
                                            ) {
                                                Text("删除")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                LibraryTab.HISTORY -> {
                    val cards = state.history.filter(::matches)
                    if (cards.isEmpty()) {
                        EmptyState(
                            icon = YuanlaiIcons.History,
                            title = "还没有浏览历史",
                            description =
                                "打开过的项目会出现在这里，最多保留最近 200 条。" +
                                    "可以在设置里关闭记录。",
                            actionLabel = "去发现页逛逛",
                            onAction = onDiscover,
                        )
                    } else {
                        Column {
                            Row(
                                Modifier.padding(
                                    horizontal = YuanlaiSpacing.page,
                                ),
                            ) {
                                Spacer(Modifier.weight(1f))
                                TextButton(
                                    onClick = viewModel::clearHistory,
                                ) {
                                    Text("清空历史")
                                }
                            }
                            CardGrid(cards, state.imageQuality, onRepo, null)
                        }
                    }
                }
            }
        }
        SnackbarHost(snackbarHostState)
    }

    editingNote?.let { note ->
        NoteEditorDialog(
            initial = note.body,
            onDismiss = { editingNote = null },
            onSave = { body ->
                viewModel.saveNote(note.fullName, body)
                editingNote = null
            },
        )
    }
}

@Composable
private fun CardGrid(
    cards: List<RepoCard>,
    imageQuality: ImageQuality,
    onRepo: (RepoFullName) -> Unit,
    onLongClick: ((RepoCard) -> Unit)?,
) {
    LazyVerticalStaggeredGrid(
        columns = StaggeredGridCells.Fixed(2),
        contentPadding =
            PaddingValues(
                horizontal = YuanlaiSpacing.page,
                vertical = YuanlaiSpacing.xs,
            ),
        horizontalArrangement = Arrangement.spacedBy(YuanlaiSpacing.cardGap),
        verticalItemSpacing = YuanlaiSpacing.cardGap,
        modifier = Modifier.fillMaxSize(),
    ) {
        gridItems(cards, key = { it.summary.fullName.value }) { card ->
            RepoCardItem(
                card = card,
                imageQuality = imageQuality,
                onClick = { onRepo(card.summary.fullName) },
                onLongClick =
                    onLongClick?.let { handler -> { handler(card) } },
            )
        }
    }
}
