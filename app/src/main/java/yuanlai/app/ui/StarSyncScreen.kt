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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import yuanlai.app.core.common.YuanlaiError
import yuanlai.app.core.designsystem.YuanlaiSpacing
import yuanlai.app.core.designsystem.components.CardSkeleton
import yuanlai.app.core.designsystem.components.EmptyState
import yuanlai.app.core.designsystem.components.ErrorState
import yuanlai.app.core.designsystem.components.PrimaryButton
import yuanlai.app.core.designsystem.components.SecondaryButton
import yuanlai.app.core.designsystem.icon.YuanlaiIcons
import yuanlai.app.core.model.RepoFullName
import yuanlai.app.data.repository.AccountState
import yuanlai.app.data.repository.StarSyncPreview
import yuanlai.app.ui.components.AccountGate
import yuanlai.app.ui.components.Phase2Scaffold

/**
 * Star 同步页（W2-03）：差异预览先行，确认前不改动任何一侧。
 * 本机收藏与 GitHub Star 分开保存；取消 Star 不删本机收藏。
 */
@Composable
fun StarSyncScreen(
    onBack: () -> Unit,
    onOpenLogin: () -> Unit,
    onOpenWriteLogin: () -> Unit,
    onRepo: (RepoFullName) -> Unit,
) {
    val context = LocalContext.current
    val container = (context.applicationContext as YuanlaiApp).container
    val repository = container.accountRepository
    val accountState by repository.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    var preview by remember { mutableStateOf<StarSyncPreview?>(null) }
    var loading by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf<Set<String>>(emptySet()) }
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    var confirmUnstar by remember { mutableStateOf<RepoFullName?>(null) }
    var reloadTick by remember { mutableStateOf(0) }

    val connected = accountState is AccountState.Connected
    LaunchedEffect(connected, reloadTick) {
        if (!connected) return@LaunchedEffect
        loading = preview == null
        errorMessage = null
        when (val result = repository.starSyncPreview()) {
            is DataResult.Success -> {
                preview = result.value
                selected =
                    result.value.onlyLocal
                        .map { it.value }
                        .toSet()
            }
            is DataResult.Failure -> errorMessage = result.error.message
        }
        loading = false
    }

    fun requireWriteOr(action: () -> Unit) {
        if (repository.hasWriteAccess()) {
            action()
        } else {
            onOpenWriteLogin()
        }
    }

    fun addStar(fullName: RepoFullName) {
        requireWriteOr {
            scope.launch {
                busy = busy + fullName.value
                when (val result = repository.setStarred(fullName, true)) {
                    is DataResult.Success -> {
                        message = "已为 ${fullName.value} 加 Star"
                        reloadTick++
                    }
                    is DataResult.Failure ->
                        if (result.error is YuanlaiError.WritePermissionRequired) {
                            onOpenWriteLogin()
                        } else {
                            message = result.error.message
                        }
                }
                busy = busy - fullName.value
            }
        }
    }

    fun addSelectedStars() {
        val targets =
            preview?.onlyLocal?.filter { it.value in selected }.orEmpty()
        if (targets.isEmpty()) return
        requireWriteOr {
            scope.launch {
                var done = 0
                var failed = 0
                targets.forEach { fullName ->
                    busy = busy + fullName.value
                    when (repository.setStarred(fullName, true)) {
                        is DataResult.Success -> done++
                        is DataResult.Failure -> failed++
                    }
                    busy = busy - fullName.value
                }
                message =
                    if (failed == 0) {
                        "已批量加 Star $done 个项目"
                    } else {
                        "加 Star 完成 $done 个，失败 $failed 个，可稍后重试"
                    }
                reloadTick++
            }
        }
    }

    fun importFavorite(fullName: RepoFullName) {
        scope.launch {
            container.libraryRepository.setFavorite(fullName, true)
            message = "已把 ${fullName.value} 导入本机收藏"
            reloadTick++
        }
    }

    fun importAllFavorites() {
        val targets = preview?.onlyStarred.orEmpty()
        if (targets.isEmpty()) return
        scope.launch {
            targets.forEach { fullName ->
                container.libraryRepository.setFavorite(fullName, true)
            }
            message = "已导入 ${targets.size} 个 Star 到本机收藏"
            reloadTick++
        }
    }

    Phase2Scaffold(title = "Star 同步", onBack = onBack) { padding ->
        when {
            !connected ->
                AccountGate(
                    state = accountState,
                    featureName = "Star 同步",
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
            preview == null ->
                Column(
                    Modifier
                        .fillMaxSize()
                        .padding(padding),
                ) {
                    ErrorState(
                        title = "同步预览没加载到",
                        description = errorMessage ?: "稍后再试。",
                        retryLabel = "重试",
                        onRetry = { reloadTick++ },
                    )
                }
            else -> {
                val data = preview!!
                LazyColumn(
                    Modifier
                        .fillMaxSize()
                        .padding(padding)
                        .padding(horizontal = YuanlaiSpacing.page),
                ) {
                    item {
                        Spacer(Modifier.height(YuanlaiSpacing.page))
                        Text(
                            "GitHub 已 Star ${data.both.size + data.onlyStarred.size} 个，" +
                                "本机收藏 ${data.both.size + data.onlyLocal.size} 个，" +
                                "两者都有 ${data.both.size} 个。" +
                                "预览不会改动任何一侧，逐项确认后再同步。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        message?.let {
                            Spacer(Modifier.height(YuanlaiSpacing.s))
                            Text(
                                it,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.secondary,
                            )
                        }
                        if (!repository.hasWriteAccess()) {
                            Spacer(Modifier.height(YuanlaiSpacing.s))
                            Text(
                                "加 Star 与取消 Star 需要写入权限，" +
                                    "首次操作时会先说明再申请；导入本机收藏不需要。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    item {
                        Spacer(Modifier.height(YuanlaiSpacing.section))
                        SectionTitle("仅本机收藏（${data.onlyLocal.size}）")
                        if (data.onlyLocal.isEmpty()) {
                            EmptyLine("本机收藏都已同步到 GitHub。")
                        } else {
                            PrimaryButton(
                                text =
                                    if (repository.hasWriteAccess()) {
                                        "批量加 Star（已选 ${selected.size}）"
                                    } else {
                                        "授权后批量加 Star（已选 ${selected.size}）"
                                    },
                                onClick = ::addSelectedStars,
                                enabled = selected.isNotEmpty(),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(Modifier.height(YuanlaiSpacing.s))
                        }
                    }
                    items(data.onlyLocal, key = { "local-${it.value}" }) { fullName ->
                        SyncRow(
                            fullName = fullName,
                            checked = fullName.value in selected,
                            onCheckedChange = { checked ->
                                selected =
                                    if (checked) {
                                        selected + fullName.value
                                    } else {
                                        selected - fullName.value
                                    }
                            },
                            actionLabel = "加 Star",
                            actionEnabled = fullName.value !in busy,
                            onAction = { addStar(fullName) },
                            onRepo = onRepo,
                        )
                    }

                    item {
                        Spacer(Modifier.height(YuanlaiSpacing.section))
                        SectionTitle("仅 GitHub Star（${data.onlyStarred.size}）")
                        if (data.onlyStarred.isEmpty()) {
                            EmptyLine("GitHub 上的 Star 都已在本机收藏中。")
                        } else {
                            SecondaryButton(
                                text = "全部导入本机收藏",
                                onClick = ::importAllFavorites,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(Modifier.height(YuanlaiSpacing.s))
                            Text(
                                "导入只新增本机收藏，不覆盖已有分组与笔记。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(YuanlaiSpacing.s))
                        }
                    }
                    items(data.onlyStarred, key = { "star-${it.value}" }) { fullName ->
                        SyncRow(
                            fullName = fullName,
                            checked = null,
                            onCheckedChange = null,
                            actionLabel = "导入收藏",
                            actionEnabled = fullName.value !in busy,
                            onAction = { importFavorite(fullName) },
                            secondaryLabel = "取消 Star",
                            onSecondary = {
                                requireWriteOr { confirmUnstar = fullName }
                            },
                            onRepo = onRepo,
                        )
                    }

                    item {
                        Spacer(Modifier.height(YuanlaiSpacing.section))
                        SectionTitle("两者都有（${data.both.size}）")
                        if (data.both.isEmpty()) {
                            EmptyLine("还没有两边都有的项目。")
                        } else {
                            Text(
                                "取消 Star 只取消 GitHub 上的 Star，本机收藏保留。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(YuanlaiSpacing.s))
                        }
                    }
                    items(data.both, key = { "both-${it.value}" }) { fullName ->
                        SyncRow(
                            fullName = fullName,
                            checked = null,
                            onCheckedChange = null,
                            actionLabel = "取消 Star",
                            actionEnabled = fullName.value !in busy,
                            onAction = {
                                requireWriteOr { confirmUnstar = fullName }
                            },
                            onRepo = onRepo,
                        )
                    }

                    if (data.onlyLocal.isEmpty() &&
                        data.onlyStarred.isEmpty() &&
                        data.both.isEmpty()
                    ) {
                        item {
                            EmptyState(
                                icon = YuanlaiIcons.Star,
                                title = "两边都还没有收藏",
                                description = "在发现页收藏项目，或在详情页加 Star 后，这里会出现同步预览。",
                            )
                        }
                    }
                    item { Spacer(Modifier.height(YuanlaiSpacing.xxl)) }
                }
            }
        }
    }

    confirmUnstar?.let { fullName ->
        AlertDialog(
            onDismissRequest = { confirmUnstar = null },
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
                        confirmUnstar = null
                        scope.launch {
                            busy = busy + fullName.value
                            when (
                                val result =
                                    repository.setStarred(fullName, false)
                            ) {
                                is DataResult.Success -> {
                                    message =
                                        "已取消 ${fullName.value} 的 Star，本机收藏保留"
                                    reloadTick++
                                }
                                is DataResult.Failure ->
                                    message = result.error.message
                            }
                            busy = busy - fullName.value
                        }
                    },
                ) {
                    Text("取消 Star")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmUnstar = null }) {
                    Text("再想想")
                }
            },
        )
    }
}

@Composable
private fun EmptyLine(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun SyncRow(
    fullName: RepoFullName,
    checked: Boolean?,
    onCheckedChange: ((Boolean) -> Unit)?,
    actionLabel: String,
    actionEnabled: Boolean,
    onAction: () -> Unit,
    onRepo: (RepoFullName) -> Unit,
    secondaryLabel: String? = null,
    onSecondary: (() -> Unit)? = null,
) {
    Column {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(YuanlaiSpacing.xs),
        ) {
            if (checked != null && onCheckedChange != null) {
                Checkbox(checked = checked, onCheckedChange = onCheckedChange)
            }
            TextButton(
                onClick = { onRepo(fullName) },
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    fullName.value,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (secondaryLabel != null && onSecondary != null) {
                TextButton(onClick = onSecondary) { Text(secondaryLabel) }
            }
            TextButton(onClick = onAction, enabled = actionEnabled) {
                Text(actionLabel)
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}
