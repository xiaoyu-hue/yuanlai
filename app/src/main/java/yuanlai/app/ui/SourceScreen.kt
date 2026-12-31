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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import yuanlai.app.YuanlaiApp
import yuanlai.app.core.common.CodeTokenKind
import yuanlai.app.core.common.DataResult
import yuanlai.app.core.common.tokenizeCodeLine
import yuanlai.app.core.designsystem.YuanlaiIconSize
import yuanlai.app.core.designsystem.YuanlaiSpacing
import yuanlai.app.core.designsystem.components.CardSkeleton
import yuanlai.app.core.designsystem.components.EmptyState
import yuanlai.app.core.designsystem.components.ErrorState
import yuanlai.app.core.designsystem.components.SearchInputField
import yuanlai.app.core.designsystem.components.SelectChip
import yuanlai.app.core.designsystem.icon.YuanlaiIcons
import yuanlai.app.core.model.RepoFullName
import yuanlai.app.core.model.SourceEntry
import yuanlai.app.data.repository.RepoRepository
import yuanlai.app.ui.components.openExternalUrl

data class SourceUiState(
    val loading: Boolean = true,
    val path: String = "",
    val entries: List<SourceEntry> = emptyList(),
    val fileContent: String? = null,
    val error: String? = null,
)

class SourceViewModel(
    private val fullName: RepoFullName,
    initialPath: String,
    private val repoRepository: RepoRepository,
) : ViewModel() {
    private val _uiState = MutableStateFlow(SourceUiState(path = initialPath))
    val uiState: StateFlow<SourceUiState> = _uiState.asStateFlow()

    init {
        load(initialPath)
    }

    fun load(path: String) {
        viewModelScope.launch {
            _uiState.value =
                SourceUiState(loading = true, path = path)
            val isFile =
                path.isNotBlank() &&
                    !path.endsWith("/") &&
                    path.substringAfterLast('/').contains('.')
            if (isFile) {
                when (val result = repoRepository.fileContent(fullName, path)) {
                    is DataResult.Success ->
                        _uiState.value =
                            SourceUiState(
                                loading = false,
                                path = path,
                                fileContent = result.value,
                            )
                    is DataResult.Failure ->
                        _uiState.value =
                            SourceUiState(
                                loading = false,
                                path = path,
                                error = result.error.message,
                            )
                }
            } else {
                when (val result = repoRepository.contents(fullName, path)) {
                    is DataResult.Success ->
                        _uiState.value =
                            SourceUiState(
                                loading = false,
                                path = path,
                                entries = result.value,
                            )
                    is DataResult.Failure -> {
                        // 可能是无扩展名文件，回退按文件读取
                        val fileResult =
                            repoRepository.fileContent(fullName, path)
                        _uiState.value =
                            if (fileResult is DataResult.Success) {
                                SourceUiState(
                                    loading = false,
                                    path = path,
                                    fileContent = fileResult.value,
                                )
                            } else {
                                SourceUiState(
                                    loading = false,
                                    path = path,
                                    error = result.error.message,
                                )
                            }
                    }
                }
            }
        }
    }

    companion object {
        fun factory(
            fullName: RepoFullName,
            initialPath: String,
            repoRepository: RepoRepository,
        ): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T = SourceViewModel(fullName, initialPath, repoRepository) as T
            }
    }
}

private val binaryExtensions =
    setOf(
        "png",
        "jpg",
        "jpeg",
        "gif",
        "webp",
        "ico",
        "jar",
        "aar",
        "zip",
        "tar",
        "gz",
        "pdf",
        "mp3",
        "mp4",
        "so",
        "dll",
        "exe",
        "bin",
        "class",
        "dex",
        "keystore",
        "jks",
    )

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SourceScreen(
    fullName: RepoFullName,
    initialPath: String,
    onBack: () -> Unit,
    onNavigate: (String) -> Unit,
) {
    val context = LocalContext.current
    val container = (context.applicationContext as YuanlaiApp).container
    val viewModel: SourceViewModel =
        viewModel(
            key = "${fullName.value}/$initialPath",
            factory =
                SourceViewModel.factory(
                    fullName,
                    initialPath,
                    container.repoRepository,
                ),
        )
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var filter by remember { mutableStateOf("") }
    var fontSize by remember { mutableStateOf(13) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        if (state.path.isBlank()) {
                            "${fullName.value} 源码"
                        } else {
                            state.path.substringAfterLast('/')
                        },
                        maxLines = 1,
                    )
                },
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
            // 路径面包屑
            Row(
                Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = YuanlaiSpacing.page),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = { onNavigate("") }) {
                    Text(fullName.name)
                }
                val parts = state.path.split('/').filter { it.isNotBlank() }
                parts.forEachIndexed { index, part ->
                    Text(
                        "/",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    val target = parts.take(index + 1).joinToString("/")
                    TextButton(onClick = { onNavigate(target) }) {
                        Text(part)
                    }
                }
            }
            when {
                state.loading ->
                    Column(Modifier.padding(horizontal = YuanlaiSpacing.page)) {
                        CardSkeleton(Modifier.fillMaxWidth())
                    }
                state.error != null ->
                    ErrorState(
                        title = "源码没打开",
                        description =
                            state.error +
                                " 大文件和二进制文件请去 GitHub 查看。",
                        retryLabel = "重试",
                        onRetry = { viewModel.load(state.path) },
                    )
                state.fileContent != null -> {
                    Row(
                        Modifier.padding(horizontal = YuanlaiSpacing.page),
                        horizontalArrangement =
                            Arrangement.spacedBy(YuanlaiSpacing.s),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "字号",
                            style = MaterialTheme.typography.bodySmall,
                            color =
                                MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        listOf(11, 13, 15).forEach { size ->
                            SelectChip(
                                text = size.toString(),
                                selected = fontSize == size,
                                onClick = { fontSize = size },
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        TextButton(
                            onClick = {
                                openExternalUrl(
                                    context,
                                    "https://github.com/${fullName.value}" +
                                        "/blob/HEAD/${state.path}",
                                )
                            },
                        ) {
                            Text("去 GitHub 看")
                        }
                    }
                    CodeFileView(
                        content = state.fileContent!!,
                        fontSizeSp = fontSize,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                state.entries.isEmpty() ->
                    EmptyState(
                        icon = YuanlaiIcons.Folder,
                        title = "这个目录是空的",
                        description = "换个目录看看。",
                    )
                else -> {
                    SearchInputField(
                        value = filter,
                        onValueChange = { filter = it },
                        placeholder = "筛选当前目录",
                        onSearch = {},
                        modifier =
                            Modifier.padding(
                                horizontal = YuanlaiSpacing.page,
                            ),
                    )
                    Spacer(Modifier.height(YuanlaiSpacing.s))
                    val visible =
                        state.entries.filter {
                            filter.isBlank() ||
                                it.name.contains(filter, ignoreCase = true)
                        }
                    LazyColumn(Modifier.fillMaxSize()) {
                        items(visible, key = { it.path }) { entry ->
                            val extension =
                                entry.name
                                    .substringAfterLast('.', "")
                                    .lowercase()
                            val isBinary = extension in binaryExtensions
                            Surface(
                                onClick = {
                                    if (isBinary) {
                                        openExternalUrl(
                                            context,
                                            "https://github.com/" +
                                                "${fullName.value}/blob/HEAD/" +
                                                entry.path,
                                        )
                                    } else {
                                        onNavigate(entry.path)
                                    }
                                },
                                color = MaterialTheme.colorScheme.background,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    Modifier
                                        .heightIn(
                                            min =
                                                YuanlaiSpacing
                                                    .listRowMinHeight,
                                        ).padding(
                                            horizontal = YuanlaiSpacing.page,
                                            vertical = YuanlaiSpacing.s,
                                        ),
                                    verticalAlignment =
                                        Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        if (entry.isDirectory) {
                                            YuanlaiIcons.Folder
                                        } else {
                                            YuanlaiIcons.File
                                        },
                                        contentDescription = null,
                                        modifier =
                                            Modifier.size(
                                                YuanlaiIconSize.row,
                                            ),
                                        tint =
                                            MaterialTheme.colorScheme
                                                .onSurfaceVariant,
                                    )
                                    Spacer(Modifier.width(YuanlaiSpacing.m))
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            entry.name,
                                            style =
                                                MaterialTheme.typography
                                                    .bodyMedium,
                                            maxLines = 1,
                                        )
                                        if (!entry.isDirectory) {
                                            Text(
                                                if (isBinary) {
                                                    "二进制文件，点开去 GitHub 看"
                                                } else {
                                                    formatBytes(
                                                        entry.sizeBytes,
                                                    )
                                                },
                                                style =
                                                    MaterialTheme.typography
                                                        .bodySmall,
                                                color =
                                                    MaterialTheme
                                                        .colorScheme
                                                        .onSurfaceVariant,
                                            )
                                        }
                                    }
                                    Icon(
                                        YuanlaiIcons.ChevronRight,
                                        contentDescription = null,
                                        modifier =
                                            Modifier.size(
                                                YuanlaiIconSize.row,
                                            ),
                                        tint =
                                            MaterialTheme.colorScheme
                                                .onSurfaceVariant,
                                    )
                                }
                            }
                            HorizontalDivider(
                                modifier =
                                    Modifier.padding(
                                        start = YuanlaiSpacing.page,
                                    ),
                                color =
                                    MaterialTheme.colorScheme
                                        .outlineVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CodeFileView(
    content: String,
    fontSizeSp: Int,
    modifier: Modifier = Modifier,
) {
    val comment = MaterialTheme.colorScheme.onSurfaceVariant
    val string = MaterialTheme.colorScheme.tertiary
    val keyword = MaterialTheme.colorScheme.primary
    val number = MaterialTheme.colorScheme.secondary
    val lineNumberColor = MaterialTheme.colorScheme.outline
    val lines = remember(content) { content.lines() }
    val annotated =
        remember(content, comment, string, keyword, number, lineNumberColor) {
            buildAnnotatedString {
                lines.forEachIndexed { index, line ->
                    withStyle(SpanStyle(color = lineNumberColor)) {
                        append("${index + 1}".padStart(4))
                        append("  ")
                    }
                    tokenizeCodeLine(line).forEach { token ->
                        val color: Color? =
                            when (token.kind) {
                                CodeTokenKind.COMMENT -> comment
                                CodeTokenKind.STRING -> string
                                CodeTokenKind.KEYWORD -> keyword
                                CodeTokenKind.NUMBER -> number
                                CodeTokenKind.PLAIN -> null
                            }
                        if (color == null) {
                            append(token.text)
                        } else {
                            withStyle(SpanStyle(color = color)) {
                                append(token.text)
                            }
                        }
                    }
                    if (index < lines.lastIndex) append('\n')
                }
            }
        }
    Box(
        modifier
            .verticalScroll(rememberScrollState())
            .horizontalScroll(rememberScrollState())
            .padding(YuanlaiSpacing.page),
    ) {
        Text(
            annotated,
            fontFamily = FontFamily.Monospace,
            fontSize = fontSizeSp.sp,
            lineHeight = (fontSizeSp * 1.5f).sp,
        )
    }
}

internal fun formatBytes(bytes: Long): String =
    when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> "${bytes / 1024} KiB"
        else -> "%.1f MiB".format(bytes / 1024.0 / 1024.0)
    }
