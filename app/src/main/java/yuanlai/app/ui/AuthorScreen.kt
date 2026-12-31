package yuanlai.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import yuanlai.app.YuanlaiApp
import yuanlai.app.core.common.DataResult
import yuanlai.app.core.common.formatCount
import yuanlai.app.core.designsystem.YuanlaiSpacing
import yuanlai.app.core.designsystem.components.CardSkeleton
import yuanlai.app.core.designsystem.components.ErrorState
import yuanlai.app.core.designsystem.icon.YuanlaiIcons
import yuanlai.app.core.model.AuthorInfo
import yuanlai.app.core.model.RepoCard
import yuanlai.app.core.model.RepoFullName
import yuanlai.app.data.repository.RepoRepository
import yuanlai.app.data.repository.toCard
import yuanlai.app.preferences.ImageQuality
import yuanlai.app.ui.components.RepoCardItem

data class AuthorUiState(
    val loading: Boolean = true,
    val author: AuthorInfo? = null,
    val repos: List<RepoCard> = emptyList(),
    val error: String? = null,
)

class AuthorViewModel(
    private val login: String,
    private val repoRepository: RepoRepository,
) : ViewModel() {
    private val _uiState = MutableStateFlow(AuthorUiState())
    val uiState: StateFlow<AuthorUiState> = _uiState.asStateFlow()

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            _uiState.value = AuthorUiState(loading = true)
            val authorResult = repoRepository.author(login)
            val reposResult = repoRepository.authorRepos(login)
            _uiState.value =
                AuthorUiState(
                    loading = false,
                    author =
                        (authorResult as? DataResult.Success)?.value,
                    repos =
                        (reposResult as? DataResult.Success)
                            ?.value
                            ?.map { it.toCard() }
                            ?: emptyList(),
                    error =
                        when {
                            authorResult is DataResult.Failure &&
                                reposResult is DataResult.Failure ->
                                authorResult.error.message
                            else -> null
                        },
                )
        }
    }

    companion object {
        fun factory(
            login: String,
            repoRepository: RepoRepository,
        ): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T = AuthorViewModel(login, repoRepository) as T
            }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AuthorScreen(
    login: String,
    onBack: () -> Unit,
    onRepo: (RepoFullName) -> Unit,
) {
    val context = LocalContext.current
    val container = (context.applicationContext as YuanlaiApp).container
    val viewModel: AuthorViewModel =
        viewModel(
            key = login,
            factory = AuthorViewModel.factory(login, container.repoRepository),
        )
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(login, maxLines = 1) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(YuanlaiIcons.Back, contentDescription = "返回")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            when {
                state.loading ->
                    Column(Modifier.padding(horizontal = YuanlaiSpacing.page)) {
                        CardSkeleton(Modifier.fillMaxSize())
                    }
                state.error != null && state.repos.isEmpty() ->
                    ErrorState(
                        title = "作者主页没打开",
                        description = state.error ?: "稍后再试。",
                        retryLabel = "重试",
                        onRetry = viewModel::load,
                    )
                else -> {
                    state.author?.let { author ->
                        Row(
                            Modifier.padding(horizontal = YuanlaiSpacing.page),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement =
                                Arrangement.spacedBy(YuanlaiSpacing.page),
                        ) {
                            AsyncImage(
                                model = author.avatarUrl,
                                contentDescription = "${author.login} 头像",
                                contentScale = ContentScale.Crop,
                                modifier =
                                    Modifier
                                        .size(YuanlaiSpacing.xxl)
                                        .clip(CircleShape),
                            )
                            Column {
                                Text(
                                    author.name ?: author.login,
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                Text(
                                    "${author.publicRepoCount} 个公开项目 · " +
                                        "${formatCount(author.followerCount)} 位关注者",
                                    style = MaterialTheme.typography.bodySmall,
                                    color =
                                        MaterialTheme.colorScheme
                                            .onSurfaceVariant,
                                )
                            }
                        }
                        author.bio?.takeIf { it.isNotBlank() }?.let { bio ->
                            Spacer(Modifier.height(YuanlaiSpacing.m))
                            Text(
                                bio,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier =
                                    Modifier.padding(
                                        horizontal = YuanlaiSpacing.page,
                                    ),
                            )
                        }
                        Spacer(Modifier.height(YuanlaiSpacing.page))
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
                        items(
                            state.repos,
                            key = { it.summary.fullName.value },
                        ) { card ->
                            RepoCardItem(
                                card = card,
                                imageQuality = ImageQuality.HIGH,
                                onClick = { onRepo(card.summary.fullName) },
                            )
                        }
                    }
                }
            }
        }
    }
}
