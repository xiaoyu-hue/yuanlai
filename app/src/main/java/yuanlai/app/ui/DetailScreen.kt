package yuanlai.app.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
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
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import yuanlai.app.YuanlaiApp
import yuanlai.app.core.common.DataResult
import yuanlai.app.core.common.YuanlaiError
import yuanlai.app.core.common.formatCount
import yuanlai.app.core.common.formatRelativeTime
import yuanlai.app.core.designsystem.YuanlaiSpacing
import yuanlai.app.core.designsystem.components.CardSkeleton
import yuanlai.app.core.designsystem.components.ErrorState
import yuanlai.app.core.designsystem.components.InfoTag
import yuanlai.app.core.designsystem.components.PrimaryButton
import yuanlai.app.core.designsystem.components.SecondaryButton
import yuanlai.app.core.designsystem.components.StatBar
import yuanlai.app.core.designsystem.components.StatItem
import yuanlai.app.core.designsystem.icon.YuanlaiIcons
import yuanlai.app.core.model.Guide
import yuanlai.app.core.model.GuideSource
import yuanlai.app.core.model.ReleaseInfo
import yuanlai.app.core.model.RepoCard
import yuanlai.app.core.model.RepoDetail
import yuanlai.app.core.model.RepoFullName
import yuanlai.app.data.repository.AccountState
import yuanlai.app.data.repository.AiGuideClient
import yuanlai.app.data.repository.AiGuideResult
import yuanlai.app.data.repository.LibraryRepository
import yuanlai.app.data.repository.RepoRepository
import yuanlai.app.data.repository.SnapshotRepository
import yuanlai.app.data.repository.toCard
import yuanlai.app.preferences.AppPreferences
import yuanlai.app.preferences.ImageQuality
import yuanlai.app.ui.components.CoverImage
import yuanlai.app.ui.components.MarkdownView
import yuanlai.app.ui.components.RepoCardItem
import yuanlai.app.ui.components.openExternalUrl
import yuanlai.app.ui.components.shareRepo

data class DetailUiState(
    val loading: Boolean = true,
    val detail: RepoDetail? = null,
    val guide: Guide? = null,
    /** AI 导读（后端已配置且拉取成功时）；为空时降级人工导读或原文。 */
    val aiGuide: Guide? = null,
    val readme: String? = null,
    val readmeError: String? = null,
    val releases: List<ReleaseInfo> = emptyList(),
    val related: List<RepoCard> = emptyList(),
    val isFavorite: Boolean = false,
    val isLiked: Boolean = false,
    val note: String = "",
    val error: String? = null,
    val imageQuality: ImageQuality = ImageQuality.HIGH,
    val historyEnabled: Boolean = true,
)

class DetailViewModel(
    private val fullName: RepoFullName,
    private val repoRepository: RepoRepository,
    private val snapshotRepository: SnapshotRepository,
    private val libraryRepository: LibraryRepository,
    private val aiGuideClient: AiGuideClient,
    preferences: AppPreferences,
) : ViewModel() {
    private val base = MutableStateFlow(DetailUiState())

    val uiState: StateFlow<DetailUiState> =
        combine(
            base,
            libraryRepository.observeIsFavorite(fullName),
            libraryRepository.observeIsLiked(fullName),
            libraryRepository.observeNote(fullName),
            preferences.preferences,
        ) { state, favorite, liked, note, prefs ->
            state.copy(
                isFavorite = favorite,
                isLiked = liked,
                note = note?.body.orEmpty(),
                imageQuality = prefs.imageQuality,
                historyEnabled = prefs.historyEnabled,
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = DetailUiState(),
        )

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            base.value = base.value.copy(loading = true, error = null)
            // 先呈现本地导读与相关推荐，再补详情与 README（渐进式渲染）
            val guide = snapshotRepository.guide(fullName)
            val related = snapshotRepository.related(fullName)
            base.value =
                base.value.copy(guide = guide, related = related)
            when (val result = repoRepository.repoDetail(fullName)) {
                is DataResult.Success -> {
                    base.value =
                        base.value.copy(loading = false, detail = result.value)
                    if (uiState.value.historyEnabled) {
                        libraryRepository.recordView(fullName)
                    }
                }
                is DataResult.Failure ->
                    base.value =
                        base.value.copy(
                            loading = false,
                            error = result.error.message,
                        )
            }
            launch {
                when (val result = repoRepository.readme(fullName)) {
                    is DataResult.Success ->
                        base.value = base.value.copy(readme = result.value)
                    is DataResult.Failure ->
                        base.value =
                            base.value.copy(readmeError = result.error.message)
                }
            }
            launch {
                val result = repoRepository.releases(fullName)
                if (result is DataResult.Success) {
                    base.value = base.value.copy(releases = result.value)
                }
            }
            // AI 导读：后端未配置或拉取失败时静默降级人工导读，不报错打扰。
            launch {
                val result = aiGuideClient.guide(fullName)
                if (result is AiGuideResult.Available) {
                    base.value = base.value.copy(aiGuide = result.guide)
                }
            }
        }
    }

    fun toggleFavorite() {
        viewModelScope.launch {
            libraryRepository.setFavorite(fullName, !uiState.value.isFavorite)
        }
    }

    fun setFavorite(value: Boolean) {
        viewModelScope.launch {
            libraryRepository.setFavorite(fullName, value)
        }
    }

    fun toggleLike() {
        viewModelScope.launch {
            libraryRepository.setLiked(fullName, !uiState.value.isLiked)
        }
    }

    fun saveNote(body: String) {
        viewModelScope.launch {
            libraryRepository.saveNote(fullName, body)
        }
    }

    companion object {
        fun factory(
            fullName: RepoFullName,
            repoRepository: RepoRepository,
            snapshotRepository: SnapshotRepository,
            libraryRepository: LibraryRepository,
            aiGuideClient: AiGuideClient,
            preferences: AppPreferences,
        ): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    DetailViewModel(
                        fullName,
                        repoRepository,
                        snapshotRepository,
                        libraryRepository,
                        aiGuideClient,
                        preferences,
                    ) as T
            }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailScreen(
    fullName: RepoFullName,
    onBack: () -> Unit,
    onRepo: (RepoFullName) -> Unit,
    onAuthor: (String) -> Unit,
    onSource: (RepoFullName, String) -> Unit,
    onOpenLogin: () -> Unit,
    onOpenWriteLogin: () -> Unit,
    onOpenIssues: (RepoFullName, String) -> Unit,
) {
    val context = LocalContext.current
    val container = (context.applicationContext as YuanlaiApp).container
    val viewModel: DetailViewModel =
        viewModel(
            key = fullName.value,
            factory =
                DetailViewModel.factory(
                    fullName,
                    container.repoRepository,
                    container.snapshotRepository,
                    container.libraryRepository,
                    container.aiGuideClient,
                    container.preferences,
                ),
        )
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var showNoteEditor by remember { mutableStateOf(false) }
    var showOriginal by remember { mutableStateOf(false) }
    val accountRepository = container.accountRepository
    val accountState by accountRepository.state.collectAsStateWithLifecycle()
    var starred by remember(fullName) { mutableStateOf<Boolean?>(null) }
    var starBusy by remember { mutableStateOf(false) }
    var confirmUnstar by remember { mutableStateOf(false) }

    // 已连接时确认 Star 状态；未连接不发请求，按钮引导登录。
    LaunchedEffect(fullName, accountState) {
        starred =
            if (accountState is AccountState.Connected) {
                when (val result = accountRepository.isStarred(fullName)) {
                    is DataResult.Success -> result.value
                    is DataResult.Failure -> null
                }
            } else {
                null
            }
    }

    fun toggleStar(target: Boolean) {
        if (starBusy) return
        if (!accountRepository.hasWriteAccess()) {
            onOpenWriteLogin()
            return
        }
        starBusy = true
        scope.launch {
            when (val result = accountRepository.setStarred(fullName, target)) {
                is DataResult.Success -> {
                    starred = target
                    snackbarHostState.showSnackbar(
                        if (target) {
                            "已加 Star"
                        } else {
                            "已取消 Star，本机收藏保留"
                        },
                    )
                }
                is DataResult.Failure ->
                    if (result.error is YuanlaiError.WritePermissionRequired) {
                        onOpenWriteLogin()
                    } else {
                        snackbarHostState.showSnackbar(result.error.message)
                    }
            }
            starBusy = false
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(fullName.value, maxLines = 1) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(YuanlaiIcons.Back, contentDescription = "返回")
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            state.detail?.let { detail ->
                                shareRepo(
                                    context,
                                    detail.summary.toCard(
                                        guide = state.aiGuide ?: state.guide,
                                    ),
                                )
                            }
                        },
                    ) {
                        Icon(YuanlaiIcons.Share, contentDescription = "分享")
                    }
                },
            )
        },
        bottomBar = {
            if (state.detail != null) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = YuanlaiSpacing.xs,
                ) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(
                                horizontal = YuanlaiSpacing.page,
                                vertical = YuanlaiSpacing.s,
                            ),
                        horizontalArrangement =
                            Arrangement.spacedBy(YuanlaiSpacing.s),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = viewModel::toggleLike) {
                            Icon(
                                if (state.isLiked) {
                                    YuanlaiIcons.HeartFilled
                                } else {
                                    YuanlaiIcons.Heart
                                },
                                contentDescription =
                                    if (state.isLiked) "取消喜欢" else "喜欢",
                                tint =
                                    if (state.isLiked) {
                                        MaterialTheme.colorScheme.tertiary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                            )
                        }
                        IconButton(onClick = { showNoteEditor = true }) {
                            Icon(
                                YuanlaiIcons.Note,
                                contentDescription = "写笔记",
                                tint =
                                    if (state.note.isNotBlank()) {
                                        MaterialTheme.colorScheme.tertiary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                            )
                        }
                        Box(Modifier.weight(1f)) {
                            PrimaryButton(
                                text = if (state.isFavorite) "已收藏" else "收藏",
                                onClick = {
                                    val wasFavorite = state.isFavorite
                                    viewModel.toggleFavorite()
                                    if (wasFavorite) {
                                        scope.launch {
                                            val result =
                                                snackbarHostState.showSnackbar(
                                                    message = "已取消收藏",
                                                    actionLabel = "撤销",
                                                )
                                            if (result ==
                                                SnackbarResult.ActionPerformed
                                            ) {
                                                viewModel.setFavorite(true)
                                            }
                                        }
                                    }
                                },
                                icon = YuanlaiIcons.Library,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        when {
            state.loading && state.detail == null ->
                Column(
                    Modifier
                        .fillMaxSize()
                        .padding(padding)
                        .padding(horizontal = YuanlaiSpacing.page),
                ) {
                    Spacer(Modifier.height(YuanlaiSpacing.page))
                    CardSkeleton(Modifier.fillMaxWidth())
                }
            state.detail == null ->
                Box(
                    Modifier
                        .fillMaxSize()
                        .padding(padding),
                ) {
                    ErrorState(
                        title = "详情没打开",
                        description = state.error ?: "稍后再试。",
                        retryLabel = "重试",
                        onRetry = viewModel::load,
                    )
                }
            else -> {
                val detail = state.detail!!
                val summary = detail.summary
                Column(
                    Modifier
                        .fillMaxSize()
                        .padding(padding)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = YuanlaiSpacing.page),
                ) {
                    Spacer(Modifier.height(YuanlaiSpacing.m))
                    CoverImage(
                        coverUrl =
                            "https://opengraph.githubassets.com/1/${fullName.value}",
                        imageQuality = state.imageQuality,
                        contentDescription = "${fullName.value} 封面",
                    )
                    Spacer(Modifier.height(YuanlaiSpacing.page))
                    Text(
                        (state.aiGuide ?: state.guide)?.title
                            ?: summary.fullName.name,
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Spacer(Modifier.height(YuanlaiSpacing.xs))
                    Text(
                        (state.aiGuide ?: state.guide)?.oneLiner
                            ?: summary.description
                            ?: "暂无简介。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(YuanlaiSpacing.m))
                    Row(
                        horizontalArrangement =
                            Arrangement.spacedBy(YuanlaiSpacing.s),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton(onClick = { onAuthor(summary.ownerLogin) }) {
                            Text("作者 ${summary.ownerLogin}")
                        }
                        if (summary.isArchived) {
                            InfoTag(text = "已归档", emphasized = true)
                        }
                        summary.licenseName?.let { InfoTag(text = it) }
                    }
                    StatBar(
                        listOf(
                            StatItem(
                                YuanlaiIcons.Star,
                                formatCount(summary.starCount),
                                "Star ${summary.starCount}",
                            ),
                            StatItem(
                                null,
                                "Fork ${formatCount(summary.forkCount)}",
                                "Fork ${summary.forkCount}",
                            ),
                            StatItem(
                                null,
                                summary.language ?: "未知语言",
                                "语言 ${summary.language ?: "未知"}",
                            ),
                            StatItem(
                                null,
                                summary.pushedAtEpochMs?.let {
                                    formatRelativeTime(
                                        it,
                                        System.currentTimeMillis(),
                                    ) + "更新"
                                } ?: "更新时间未知",
                                "最近更新",
                            ),
                        ),
                    )
                    if (summary.topics.isNotEmpty()) {
                        Spacer(Modifier.height(YuanlaiSpacing.s))
                        Row(
                            Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement =
                                Arrangement.spacedBy(YuanlaiSpacing.xs),
                        ) {
                            summary.topics.take(8).forEach { topic ->
                                InfoTag(text = topic)
                            }
                        }
                    }
                    Spacer(Modifier.height(YuanlaiSpacing.page))

                    // Star 按钮：已连接显示状态，未连接引导登录，写入单独授权。
                    SecondaryButton(
                        text =
                            when {
                                accountState is AccountState.Disconnected ->
                                    "连接 GitHub 后加 Star"
                                accountState is AccountState.Expired ->
                                    "重新连接后加 Star"
                                accountState is AccountState.Connecting ->
                                    "正在连接 GitHub…"
                                starBusy -> "正在处理…"
                                starred == true -> "已 Star（点击取消）"
                                starred == false -> "加 Star"
                                else -> "正在确认 Star 状态…"
                            },
                        onClick = {
                            when {
                                accountState !is AccountState.Connected ->
                                    onOpenLogin()
                                starred == true -> confirmUnstar = true
                                starred == false -> toggleStar(true)
                            }
                        },
                        enabled =
                            accountState !is AccountState.Connecting &&
                                !starBusy &&
                                (
                                    accountState !is AccountState.Connected ||
                                        starred != null
                                ),
                        icon = YuanlaiIcons.Star,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(YuanlaiSpacing.section))

                    // 安装包直达：识别、下载、校验与安装。
                    if (state.releases.isNotEmpty()) {
                        ApkSection(
                            fullName = fullName,
                            releases = state.releases,
                        )
                    }

                    // 中文导读：AI 导读可用时优先并标注来源与日期，
                    // 未配置或失败降级人工导读。
                    (state.aiGuide ?: state.guide)?.let { guide ->
                        SectionTitle("中文导读")
                        Row(
                            horizontalArrangement =
                                Arrangement.spacedBy(YuanlaiSpacing.s),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            InfoTag(
                                text =
                                    when (guide.source) {
                                        GuideSource.HUMAN -> "人工导读"
                                        GuideSource.AI_GENERATED -> "AI 生成"
                                        GuideSource.MACHINE_TRANSLATION -> "机器翻译"
                                    },
                                emphasized = guide.source == GuideSource.HUMAN,
                            )
                            if (guide.writtenAtEpochMs > 0) {
                                Text(
                                    formatRelativeTime(
                                        guide.writtenAtEpochMs,
                                        System.currentTimeMillis(),
                                    ) +
                                        if (guide.source ==
                                            GuideSource.AI_GENERATED
                                        ) {
                                            "生成"
                                        } else {
                                            "撰写"
                                        },
                                    style = MaterialTheme.typography.labelMedium,
                                    color =
                                        MaterialTheme.colorScheme
                                            .onSurfaceVariant,
                                )
                            }
                            Spacer(Modifier.weight(1f))
                            TextButton(
                                onClick = { showOriginal = !showOriginal },
                            ) {
                                Text(if (showOriginal) "看导读" else "看原文简介")
                            }
                        }
                        Spacer(Modifier.height(YuanlaiSpacing.s))
                        if (showOriginal) {
                            Text(
                                summary.description ?: "暂无原始简介。",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        } else {
                            MarkdownView(
                                markdown = guide.body,
                                owner = fullName.owner,
                                repo = fullName.name,
                                branch = detail.defaultBranch,
                                imageQuality = state.imageQuality,
                            )
                        }
                        Spacer(Modifier.height(YuanlaiSpacing.section))
                    }

                    // 操作入口：源码、议题讨论、GitHub、主页
                    Row(
                        horizontalArrangement =
                            Arrangement.spacedBy(YuanlaiSpacing.s),
                    ) {
                        SecondaryButton(
                            text = "看源码",
                            onClick = { onSource(fullName, "") },
                            icon = YuanlaiIcons.Code,
                            modifier = Modifier.weight(1f),
                        )
                        SecondaryButton(
                            text = "议题讨论",
                            onClick = {
                                onOpenIssues(fullName, detail.defaultBranch)
                            },
                            icon = YuanlaiIcons.Note,
                            modifier = Modifier.weight(1f),
                        )
                        SecondaryButton(
                            text = "去 GitHub",
                            onClick = {
                                openExternalUrl(
                                    context,
                                    "https://github.com/${fullName.value}",
                                )
                            },
                            icon = YuanlaiIcons.External,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    detail.homepageUrl?.let { homepage ->
                        Spacer(Modifier.height(YuanlaiSpacing.s))
                        TextButton(
                            onClick = { openExternalUrl(context, homepage) },
                        ) {
                            Text("项目主页：$homepage", maxLines = 1)
                        }
                    }
                    Spacer(Modifier.height(YuanlaiSpacing.section))

                    // 发布版本
                    SectionTitle("发布版本")
                    if (state.releases.isEmpty()) {
                        Text(
                            "暂无发布版本，或还没加载到。可以去 GitHub 查看。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        state.releases.take(5).forEach { release ->
                            Column(
                                Modifier.padding(vertical = YuanlaiSpacing.s),
                            ) {
                                Row(
                                    verticalAlignment =
                                        Alignment.CenterVertically,
                                ) {
                                    Text(
                                        release.name?.takeIf { it.isNotBlank() }
                                            ?: release.tagName,
                                        style =
                                            MaterialTheme.typography
                                                .titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (release.isPrerelease) {
                                        InfoTag(text = "预发布")
                                    }
                                }
                                Text(
                                    buildString {
                                        append(release.tagName)
                                        release.publishedAtEpochMs?.let {
                                            append(" · ")
                                            append(
                                                formatRelativeTime(
                                                    it,
                                                    System.currentTimeMillis(),
                                                ),
                                            )
                                        }
                                        if (release.assetNames.isNotEmpty()) {
                                            append(" · 附件 ")
                                            append(
                                                release.assetNames
                                                    .take(3)
                                                    .joinToString("、"),
                                            )
                                        }
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color =
                                        MaterialTheme.colorScheme
                                            .onSurfaceVariant,
                                )
                                release.body?.takeIf { it.isNotBlank() }?.let {
                                    Spacer(Modifier.height(YuanlaiSpacing.xs))
                                    Text(
                                        it.take(300),
                                        style =
                                            MaterialTheme.typography.bodySmall,
                                        color =
                                            MaterialTheme.colorScheme
                                                .onSurfaceVariant,
                                        maxLines = 4,
                                    )
                                }
                            }
                            HorizontalDivider(
                                color =
                                    MaterialTheme.colorScheme.outlineVariant,
                            )
                        }
                    }
                    Spacer(Modifier.height(YuanlaiSpacing.section))

                    // README
                    SectionTitle("README")
                    when {
                        state.readme != null -> {
                            val readme = state.readme!!
                            val truncated = readme.length > README_LIMIT
                            MarkdownView(
                                markdown =
                                    if (truncated) {
                                        readme.take(README_LIMIT)
                                    } else {
                                        readme
                                    },
                                owner = fullName.owner,
                                repo = fullName.name,
                                branch = detail.defaultBranch,
                                imageQuality = state.imageQuality,
                            )
                            if (truncated) {
                                Spacer(Modifier.height(YuanlaiSpacing.m))
                                Text(
                                    "README 太长，已截断显示。完整内容去 GitHub 看。",
                                    style = MaterialTheme.typography.bodySmall,
                                    color =
                                        MaterialTheme.colorScheme
                                            .onSurfaceVariant,
                                )
                            }
                        }
                        state.readmeError != null ->
                            Text(
                                "README 没加载到：${state.readmeError}",
                                style = MaterialTheme.typography.bodySmall,
                                color =
                                    MaterialTheme.colorScheme
                                        .onSurfaceVariant,
                            )
                        else ->
                            Text(
                                "正在加载 README…",
                                style = MaterialTheme.typography.bodySmall,
                                color =
                                    MaterialTheme.colorScheme
                                        .onSurfaceVariant,
                            )
                    }
                    Spacer(Modifier.height(YuanlaiSpacing.section))

                    // 相关推荐
                    if (state.related.isNotEmpty()) {
                        SectionTitle("相关项目")
                        Column(
                            verticalArrangement =
                                Arrangement.spacedBy(YuanlaiSpacing.cardGap),
                        ) {
                            state.related.chunked(2).forEach { pair ->
                                Row(
                                    horizontalArrangement =
                                        Arrangement.spacedBy(
                                            YuanlaiSpacing.cardGap,
                                        ),
                                ) {
                                    pair.forEach { card ->
                                        RepoCardItem(
                                            card = card,
                                            imageQuality = state.imageQuality,
                                            onClick = {
                                                onRepo(card.summary.fullName)
                                            },
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                    if (pair.size == 1) {
                                        Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(YuanlaiSpacing.xxl))
                }
            }
        }
    }

    if (confirmUnstar) {
        AlertDialog(
            onDismissRequest = { confirmUnstar = false },
            title = { Text("取消 Star？") },
            text = {
                Text(
                    "将取消 GitHub 上对 ${fullName.value} 的 Star。" +
                        "本机收藏与笔记保留，不受影响。",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmUnstar = false
                        toggleStar(false)
                    },
                ) {
                    Text("取消 Star")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmUnstar = false }) {
                    Text("再想想")
                }
            },
        )
    }

    if (showNoteEditor) {
        NoteEditorDialog(
            initial = state.note,
            onDismiss = { showNoteEditor = false },
            onSave = { body ->
                viewModel.saveNote(body)
                showNoteEditor = false
            },
        )
    }
}

@Composable
internal fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium)
    Spacer(Modifier.height(YuanlaiSpacing.s))
}

@Composable
internal fun NoteEditorDialog(
    initial: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var text by remember(initial) { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("私人笔记") },
        text = {
            Column {
                Text(
                    "笔记只存在这台手机上，不会上传。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(YuanlaiSpacing.m))
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    placeholder = { Text("记下为什么收藏它、怎么用…") },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 4,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(text) }) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

private const val README_LIMIT = 60_000
