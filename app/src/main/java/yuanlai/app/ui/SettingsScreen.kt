package yuanlai.app.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import yuanlai.app.BuildConfig
import yuanlai.app.YuanlaiApp
import yuanlai.app.core.common.DataResult
import yuanlai.app.core.designsystem.ThemeMode
import yuanlai.app.core.designsystem.YuanlaiSpacing
import yuanlai.app.core.designsystem.components.PrimaryButton
import yuanlai.app.core.designsystem.components.SecondaryButton
import yuanlai.app.core.designsystem.components.SelectChip
import yuanlai.app.core.designsystem.icon.YuanlaiIcons
import yuanlai.app.core.model.RepoFullName
import yuanlai.app.data.repository.ImportPreview
import yuanlai.app.preferences.ImageQuality
import yuanlai.app.preferences.UserPreferences
import yuanlai.app.ui.components.openExternalUrl

/**
 * 设置子页组：外观、字号、图片质量、缓存管理、隐私、导出导入、
 * 检查更新、意见反馈、开源许可、关于。
 * 危险操作位于组末并二次确认；清理缓存不删个人资产。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val container = (context.applicationContext as YuanlaiApp).container
    val preferences by container.preferences.preferences
        .collectAsStateWithLifecycle(initialValue = UserPreferences())
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var confirmClearCache by remember { mutableStateOf(false) }
    var confirmClearHistory by remember { mutableStateOf(false) }
    var importPreview by remember { mutableStateOf<ImportPreview?>(null) }
    var pendingImportText by remember { mutableStateOf<String?>(null) }
    var showLicenses by remember { mutableStateOf(false) }
    var updateMessage by remember { mutableStateOf<String?>(null) }
    var githubClientId by remember { mutableStateOf("") }
    var aiGuideBaseUrl by remember { mutableStateOf("") }
    var phase2Loaded by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        val config = container.phase2Preferences.config()
        githubClientId = config.githubClientId
        aiGuideBaseUrl = config.aiGuideBaseUrl
        phase2Loaded = true
    }

    val exportLauncher =
        rememberLauncherForActivityResult(
            ActivityResultContracts.CreateDocument("application/json"),
        ) { uri: Uri? ->
            if (uri != null) {
                scope.launch {
                    val text = container.libraryRepository.exportJson()
                    val ok =
                        withContext(Dispatchers.IO) {
                            runCatching {
                                context.contentResolver
                                    .openOutputStream(uri)
                                    ?.use { it.write(text.toByteArray()) }
                            }.isSuccess
                        }
                    snackbarHostState.showSnackbar(
                        if (ok) "已导出收藏、笔记与历史" else "导出失败，换个位置再试",
                    )
                }
            }
        }
    val importLauncher =
        rememberLauncherForActivityResult(
            ActivityResultContracts.OpenDocument(),
        ) { uri: Uri? ->
            if (uri != null) {
                scope.launch {
                    val text =
                        withContext(Dispatchers.IO) {
                            runCatching {
                                context.contentResolver
                                    .openInputStream(uri)
                                    ?.bufferedReader()
                                    ?.use { it.readText() }
                            }.getOrNull()
                        }
                    if (text == null) {
                        snackbarHostState.showSnackbar("文件读不了，现有数据没动")
                    } else {
                        val preview =
                            container.libraryRepository.previewImport(text)
                        if (preview == null) {
                            snackbarHostState.showSnackbar(
                                "文件格式不对，现有数据没动",
                            )
                        } else {
                            pendingImportText = text
                            importPreview = preview
                        }
                    }
                }
            }
        }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("设置") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(YuanlaiIcons.Back, contentDescription = "返回")
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = YuanlaiSpacing.page),
        ) {
            Spacer(Modifier.height(YuanlaiSpacing.page))
            SectionTitle("外观")
            Row(horizontalArrangement = Arrangement.spacedBy(YuanlaiSpacing.s)) {
                listOf(
                    ThemeMode.LIGHT to "浅色",
                    ThemeMode.DARK to "深色",
                    ThemeMode.SYSTEM to "跟随系统",
                ).forEach { (mode, label) ->
                    SelectChip(
                        text = label,
                        selected = preferences.themeMode == mode,
                        onClick = {
                            scope.launch {
                                container.preferences.setThemeMode(mode)
                            }
                        },
                    )
                }
            }
            Spacer(Modifier.height(YuanlaiSpacing.section))

            SectionTitle("字号")
            Text(
                "当前 ${"%.2f".format(preferences.fontScale)} 倍",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Slider(
                value = preferences.fontScale,
                onValueChange = { value ->
                    scope.launch { container.preferences.setFontScale(value) }
                },
                valueRange = 0.85f..1.3f,
                steps = 8,
            )
            Spacer(Modifier.height(YuanlaiSpacing.section))

            SectionTitle("图片质量")
            Row(horizontalArrangement = Arrangement.spacedBy(YuanlaiSpacing.s)) {
                SelectChip(
                    text = "高清",
                    selected = preferences.imageQuality == ImageQuality.HIGH,
                    onClick = {
                        scope.launch {
                            container.preferences
                                .setImageQuality(ImageQuality.HIGH)
                        }
                    },
                )
                SelectChip(
                    text = "省流量",
                    selected =
                        preferences.imageQuality == ImageQuality.DATA_SAVER,
                    onClick = {
                        scope.launch {
                            container.preferences
                                .setImageQuality(ImageQuality.DATA_SAVER)
                        }
                    },
                )
            }
            Text(
                "省流量模式不加载封面与 README 图片，只显示占位。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(YuanlaiSpacing.section))

            SectionTitle("隐私与记录")
            SwitchRow(
                label = "记录浏览历史",
                description = "关闭后打开项目不再新增历史，已有历史保留。",
                checked = preferences.historyEnabled,
                onChange = { value ->
                    scope.launch {
                        container.preferences.setHistoryEnabled(value)
                    }
                },
            )
            SwitchRow(
                label = "剪贴板链接提示",
                description = "复制 GitHub 仓库链接后回到源来，轻提示打开。",
                checked = preferences.clipboardHintEnabled,
                onChange = { value ->
                    scope.launch {
                        container.preferences
                            .setClipboardHintEnabled(value)
                    }
                },
            )
            Spacer(Modifier.height(YuanlaiSpacing.section))

            SectionTitle("数据")
            ProfileRow(
                icon = YuanlaiIcons.Share,
                label = "导出收藏、笔记与历史",
                onClick = { exportLauncher.launch("yuanlai-export.json") },
            )
            ProfileRow(
                icon = YuanlaiIcons.File,
                label = "导入导出文件",
                onClick = {
                    importLauncher.launch(arrayOf("application/json"))
                },
            )
            ProfileRow(
                icon = YuanlaiIcons.History,
                label = "清空浏览历史",
                onClick = { confirmClearHistory = true },
            )
            ProfileRow(
                icon = YuanlaiIcons.Settings,
                label = "清理接口缓存",
                onClick = { confirmClearCache = true },
            )
            Text(
                "清理缓存只删详情、搜索、README 与源码缓存，" +
                    "不删收藏、喜欢、笔记与历史。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(YuanlaiSpacing.section))

            SectionTitle("二期功能配置")
            Text(
                "以下两项都不是密钥，只保存在本机，可随时清空。" +
                    "不要填写任何 client_secret 或模型密钥，源来不需要。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(YuanlaiSpacing.m))
            Text("GitHub 登录 client_id", style = MaterialTheme.typography.bodyMedium)
            Text(
                "已内置官方 Client ID，开箱可登录，无需填写。" +
                    "如需改用自建 OAuth App，把它的 Client ID 填在这里覆盖；" +
                    "清空恢复内置默认，已连接账号不受影响直至失效。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(YuanlaiSpacing.s))
            OutlinedTextField(
                value = githubClientId,
                onValueChange = { githubClientId = it },
                placeholder = { Text("例如 Iv1.0123456789abcdef") },
                singleLine = true,
                enabled = phase2Loaded,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(YuanlaiSpacing.s))
            Row(horizontalArrangement = Arrangement.spacedBy(YuanlaiSpacing.s)) {
                PrimaryButton(
                    text = "保存 client_id",
                    onClick = {
                        scope.launch {
                            container.phase2Preferences
                                .setGithubClientId(githubClientId.trim())
                            githubClientId = githubClientId.trim()
                            snackbarHostState.showSnackbar(
                                if (githubClientId.isBlank()) {
                                    "已恢复内置 client_id"
                                } else {
                                    "client_id 已保存"
                                },
                            )
                        }
                    },
                    enabled = phase2Loaded,
                    modifier = Modifier.weight(1f),
                )
                SecondaryButton(
                    text = "清空",
                    onClick = {
                        githubClientId = ""
                        scope.launch {
                            container.phase2Preferences.setGithubClientId("")
                            snackbarHostState.showSnackbar("已恢复内置 client_id")
                        }
                    },
                    enabled = phase2Loaded,
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(YuanlaiSpacing.page))
            Text("AI 导读后端地址", style = MaterialTheme.typography.bodyMedium)
            Text(
                "后端就绪后填基地址，详情页会尝试拉取 AI 导读并标注来源与日期。" +
                    "未填或拉取失败时回退人工导读或原文，不打扰浏览。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(YuanlaiSpacing.s))
            OutlinedTextField(
                value = aiGuideBaseUrl,
                onValueChange = { aiGuideBaseUrl = it },
                placeholder = { Text("例如 https://guide.example.com") },
                singleLine = true,
                enabled = phase2Loaded,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(YuanlaiSpacing.s))
            Row(horizontalArrangement = Arrangement.spacedBy(YuanlaiSpacing.s)) {
                PrimaryButton(
                    text = "保存后端地址",
                    onClick = {
                        val value = aiGuideBaseUrl.trim().trimEnd('/')
                        if (value.isNotEmpty() &&
                            !value.startsWith("https://") &&
                            !value.startsWith("http://")
                        ) {
                            scope.launch {
                                snackbarHostState.showSnackbar(
                                    "地址需以 https:// 或 http:// 开头，未保存",
                                )
                            }
                        } else {
                            scope.launch {
                                container.phase2Preferences
                                    .setAiGuideBaseUrl(value)
                                aiGuideBaseUrl = value
                                snackbarHostState.showSnackbar(
                                    if (value.isBlank()) {
                                        "已清空 AI 导读后端地址"
                                    } else {
                                        "AI 导读后端地址已保存"
                                    },
                                )
                            }
                        }
                    },
                    enabled = phase2Loaded,
                    modifier = Modifier.weight(1f),
                )
                SecondaryButton(
                    text = "清空",
                    onClick = {
                        aiGuideBaseUrl = ""
                        scope.launch {
                            container.phase2Preferences.setAiGuideBaseUrl("")
                            snackbarHostState.showSnackbar(
                                "已清空 AI 导读后端地址",
                            )
                        }
                    },
                    enabled = phase2Loaded,
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(YuanlaiSpacing.section))

            SectionTitle("更新与反馈")
            ProfileRow(
                icon = YuanlaiIcons.External,
                label = "检查更新（当前 ${BuildConfig.VERSION_NAME}）",
                onClick = {
                    scope.launch {
                        updateMessage = "正在检查…"
                        val result =
                            container.repoRepository.releases(
                                RepoFullName("xiaoyu-hue/yuanlai"),
                            )
                        updateMessage =
                            when (result) {
                                is DataResult.Success -> {
                                    val latest =
                                        result.value.firstOrNull()
                                    when {
                                        latest == null ->
                                            "还没有发布版本，当前已是最新。"
                                        latest.tagName.removePrefix("v") ==
                                            BuildConfig.VERSION_NAME ->
                                            "当前已是最新版本。"
                                        else ->
                                            "有新版本 ${latest.tagName}，" +
                                                "去 GitHub 发布页下载。" +
                                                "安装前核对来源与校验值。"
                                    }
                                }
                                is DataResult.Failure ->
                                    "检查失败：${result.error.message}"
                            }
                    }
                },
            )
            updateMessage?.let { message ->
                Text(
                    message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(YuanlaiSpacing.s))
            }
            ProfileRow(
                icon = YuanlaiIcons.Note,
                label = "意见反馈（GitHub 议题）",
                onClick = {
                    openExternalUrl(
                        context,
                        "https://github.com/xiaoyu-hue/yuanlai/issues",
                    )
                },
            )
            Text(
                "反馈会打开浏览器到项目议题页，发送前请确认不包含私人信息。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(YuanlaiSpacing.section))

            SectionTitle("关于")
            ProfileRow(
                icon = YuanlaiIcons.File,
                label = "开源许可",
                onClick = { showLicenses = true },
            )
            Text(
                "源来 ${BuildConfig.VERSION_NAME}\n" +
                    "默认零遥测，不内置统计、广告与行为追踪组件。\n" +
                    "源来与 GitHub 及所展示项目无官方关联。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(YuanlaiSpacing.xxl))
        }
    }

    if (confirmClearCache) {
        AlertDialog(
            onDismissRequest = { confirmClearCache = false },
            title = { Text("清理接口缓存？") },
            text = {
                Text(
                    "只删详情、搜索、README 与源码缓存，" +
                        "收藏、喜欢、笔记与历史不受影响。",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmClearCache = false
                        scope.launch {
                            container.libraryRepository.clearCache()
                            snackbarHostState.showSnackbar("缓存已清理")
                        }
                    },
                ) {
                    Text("清理")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearCache = false }) {
                    Text("取消")
                }
            },
        )
    }
    if (confirmClearHistory) {
        AlertDialog(
            onDismissRequest = { confirmClearHistory = false },
            title = { Text("清空浏览历史？") },
            text = { Text("历史记录将全部删除，收藏与笔记不受影响。此操作不可撤销。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmClearHistory = false
                        scope.launch {
                            container.libraryRepository.clearHistory()
                            snackbarHostState.showSnackbar("历史已清空")
                        }
                    },
                ) {
                    Text("清空")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearHistory = false }) {
                    Text("取消")
                }
            },
        )
    }
    importPreview?.let { preview ->
        AlertDialog(
            onDismissRequest = {
                importPreview = null
                pendingImportText = null
            },
            title = { Text("导入预览") },
            text = {
                Text(
                    "将合并导入：收藏 ${preview.favorites} 条新增、" +
                        "喜欢 ${preview.likes} 条、笔记 ${preview.notes} 条新增、" +
                        "历史 ${preview.history} 条。现有数据不会被删除。",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val text = pendingImportText
                        importPreview = null
                        pendingImportText = null
                        if (text != null) {
                            scope.launch {
                                val ok =
                                    container.libraryRepository
                                        .importJson(text)
                                snackbarHostState.showSnackbar(
                                    if (ok) "导入完成" else "导入失败，现有数据没动",
                                )
                            }
                        }
                    },
                ) {
                    Text("导入")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        importPreview = null
                        pendingImportText = null
                    },
                ) {
                    Text("取消")
                }
            },
        )
    }
    if (showLicenses) {
        AlertDialog(
            onDismissRequest = { showLicenses = false },
            title = { Text("开源许可") },
            text = {
                Column(
                    Modifier.verticalScroll(rememberScrollState()),
                ) {
                    Text(
                        licensesText,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showLicenses = false }) {
                    Text("知道了")
                }
            },
        )
    }
}

@Composable
private fun SwitchRow(
    label: String,
    description: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = YuanlaiSpacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            Text(
                description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

private val licensesText =
    """
    源来代码采用 Apache License 2.0 开源（仓库根目录 LICENSE）。
    源来文档采用 CC BY 4.0（知识共享署名 4.0 国际，见 docs/LICENSE）。

    第三方组件与依赖保留原有许可证与版权
    （清单见仓库 NOTICE，登记见 docs/DEPENDENCIES.md）：
    · AndroidX Compose / Material 3 / Navigation / DataStore / Room / Lifecycle：Apache-2.0
    · Kotlin 与 kotlinx.serialization / coroutines：Apache-2.0
    · OkHttp / Retrofit：Apache-2.0
    · Coil：Apache-2.0

    所展示项目的名称、截图与内容归各自权利人所有，
    界面中标注来源；导读为源来撰写并标注来源与日期。
    """.trimIndent()
