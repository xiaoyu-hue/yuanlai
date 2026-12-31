package yuanlai.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import yuanlai.app.core.common.DataResult
import yuanlai.app.core.model.RepoCard
import yuanlai.app.data.repository.LibraryRepository
import yuanlai.app.data.repository.RepoRepository
import yuanlai.app.data.repository.SnapshotRepository
import yuanlai.app.data.repository.toCard
import yuanlai.app.preferences.AppPreferences
import yuanlai.app.preferences.ImageQuality

data class DiscoverUiState(
    val loading: Boolean = true,
    val channelId: String? = null,
    val cards: List<RepoCard> = emptyList(),
    val selectedChannelIds: Set<String> = emptySet(),
    val imageQuality: ImageQuality = ImageQuality.HIGH,
    val refreshing: Boolean = false,
    val message: String? = null,
)

/**
 * 发现页状态：冷启动只读随包快照（零请求）；
 * 下拉刷新单次最多 1 次搜索请求补充当前频道，失败保留已有内容。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DiscoverViewModel(
    private val snapshotRepository: SnapshotRepository,
    private val repoRepository: RepoRepository,
    private val libraryRepository: LibraryRepository,
    preferences: AppPreferences,
) : ViewModel() {
    private val channelId = MutableStateFlow<String?>(null)
    private val refreshing = MutableStateFlow(false)
    private val message = MutableStateFlow<String?>(null)
    private val onlineCards = MutableStateFlow<List<RepoCard>>(emptyList())

    val uiState: StateFlow<DiscoverUiState> =
        combine(
            channelId.flatMapLatest { snapshotRepository.observeFeed(it) },
            channelId,
            preferences.preferences,
            refreshing,
            combine(message, onlineCards) { msg, online -> msg to online },
        ) { cards, channel, prefs, isRefreshing, extra ->
            val ordered =
                if (channel == null && prefs.selectedChannelIds.isNotEmpty()) {
                    cards.sortedWith(
                        compareByDescending<RepoCard> {
                            it.channelId in prefs.selectedChannelIds
                        }.thenByDescending { it.isFeatured },
                    )
                } else {
                    cards
                }
            DiscoverUiState(
                loading = false,
                channelId = channel,
                cards =
                    ordered +
                        extra.second.filter { online ->
                            ordered.none { it.summary.fullName == online.summary.fullName }
                        },
                selectedChannelIds = prefs.selectedChannelIds,
                imageQuality = prefs.imageQuality,
                refreshing = isRefreshing,
                message = extra.first,
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = DiscoverUiState(),
        )

    fun selectChannel(id: String?) {
        channelId.value = id
        onlineCards.value = emptyList()
    }

    /** 下拉刷新：一次搜索请求补充当前频道热门项目，预算内。 */
    fun refresh() {
        if (refreshing.value) return
        refreshing.value = true
        viewModelScope.launch {
            val query =
                when (channelId.value) {
                    "android" -> "topic:android stars:>5000"
                    "tools" -> "topic:productivity stars:>5000"
                    "devtools" -> "topic:developer-tools stars:>5000"
                    "selfhost" -> "topic:self-hosted stars:>5000"
                    "ai" -> "topic:artificial-intelligence stars:>5000"
                    "life" -> "topic:game stars:>5000"
                    else -> "stars:>50000"
                }
            when (val result = repoRepository.search(query, sort = "stars")) {
                is DataResult.Success -> {
                    onlineCards.value =
                        result.value.map { it.toCard(channelId = channelId.value) }
                    message.value = null
                }
                is DataResult.Failure ->
                    message.value = result.error.message
            }
            refreshing.value = false
        }
    }

    fun toggleFavorite(
        card: RepoCard,
        favorite: Boolean,
    ) {
        viewModelScope.launch {
            libraryRepository.setFavorite(card.summary.fullName, favorite)
        }
    }

    fun toggleLike(
        card: RepoCard,
        liked: Boolean,
    ) {
        viewModelScope.launch {
            libraryRepository.setLiked(card.summary.fullName, liked)
        }
    }

    fun consumeMessage() {
        message.value = null
    }

    companion object {
        fun factory(
            snapshotRepository: SnapshotRepository,
            repoRepository: RepoRepository,
            libraryRepository: LibraryRepository,
            preferences: AppPreferences,
        ): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    DiscoverViewModel(
                        snapshotRepository,
                        repoRepository,
                        libraryRepository,
                        preferences,
                    ) as T
            }
    }
}
