package yuanlai.app.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import yuanlai.app.YuanlaiApp
import yuanlai.app.core.designsystem.YuanlaiShapes
import yuanlai.app.core.designsystem.YuanlaiSpacing
import yuanlai.app.core.designsystem.components.InfoTag
import yuanlai.app.core.designsystem.components.PrimaryButton
import yuanlai.app.core.designsystem.components.SecondaryButton
import yuanlai.app.core.model.ReleaseInfo
import yuanlai.app.core.model.RepoFullName
import yuanlai.app.data.repository.ApkArch
import yuanlai.app.data.repository.ApkCandidate
import yuanlai.app.data.repository.ApkVerification
import yuanlai.app.data.repository.identifyApks
import yuanlai.app.data.repository.isVersionIgnored
import yuanlai.app.data.repository.setVersionIgnored
import yuanlai.app.data.repository.verifyApkFile
import yuanlai.app.ui.components.formatBytes
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * APK 直达板块（W2-06）：只认项目官方发布资产，arm64 优先排序。
 * 应用内下载到应用专属目录，下载后 SHA-256 校验；
 * 校验不一致明确拦截不给安装，未公布校验值明示并二次确认。
 * 安装经 FileProvider 拉起系统安装器，权限说明见 AndroidManifest。
 */
@Composable
fun ApkSection(
    fullName: RepoFullName,
    releases: List<ReleaseInfo>,
) {
    val context = LocalContext.current
    val container = (context.applicationContext as YuanlaiApp).container
    val scope = rememberCoroutineScope()
    val latest = releases.firstOrNull() ?: return
    val candidates = remember(latest) { identifyApks(latest.assets) }

    var ignored by remember(fullName, latest.tagName) { mutableStateOf(false) }
    var ignoredLoaded by remember(fullName, latest.tagName) {
        mutableStateOf(false)
    }
    LaunchedEffect(fullName, latest.tagName) {
        ignored =
            container.phase2Preferences.isVersionIgnored(
                fullName,
                latest.tagName,
            )
        ignoredLoaded = true
    }

    SectionTitle("安装包")
    when {
        candidates.isEmpty() ->
            Text(
                "最新发布 ${latest.tagName} 没有安卓安装包" +
                    "（只有源码或其它平台文件）。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        ignoredLoaded && ignored ->
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "已忽略版本 ${latest.tagName}，不再提醒这个版本。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick = {
                        scope.launch {
                            container.phase2Preferences.setVersionIgnored(
                                fullName,
                                latest.tagName,
                                false,
                            )
                            ignored = false
                        }
                    },
                ) {
                    Text("取消忽略")
                }
            }
        else -> {
            Text(
                "来自 ${fullName.value} 官方发布 ${latest.tagName}，" +
                    "下载到应用专属目录，校验通过后由系统安装器安装。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(YuanlaiSpacing.m))
            Column(verticalArrangement = Arrangement.spacedBy(YuanlaiSpacing.m)) {
                candidates.forEachIndexed { index, candidate ->
                    ApkCandidateCard(
                        fullName = fullName,
                        tagName = latest.tagName,
                        candidate = candidate,
                        recommended = index == 0,
                    )
                }
            }
            Spacer(Modifier.height(YuanlaiSpacing.s))
            TextButton(
                onClick = {
                    scope.launch {
                        container.phase2Preferences.setVersionIgnored(
                            fullName,
                            latest.tagName,
                            true,
                        )
                        ignored = true
                    }
                },
            ) {
                Text("忽略此版本 ${latest.tagName}")
            }
        }
    }
    Spacer(Modifier.height(YuanlaiSpacing.section))
}

private sealed interface ApkDownloadState {
    data object Idle : ApkDownloadState

    data class Downloading(
        val downloadedBytes: Long,
        val totalBytes: Long,
    ) : ApkDownloadState

    data object Verifying : ApkDownloadState

    data class Ready(
        val file: File,
        val verification: ApkVerification,
    ) : ApkDownloadState

    data class Failed(
        val message: String,
    ) : ApkDownloadState
}

@Composable
private fun ApkCandidateCard(
    fullName: RepoFullName,
    tagName: String,
    candidate: ApkCandidate,
    recommended: Boolean,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var state by remember(fullName, tagName, candidate.asset.name) {
        mutableStateOf<ApkDownloadState>(ApkDownloadState.Idle)
    }
    var downloadJob by remember { mutableStateOf<Job?>(null) }
    var confirmUnverifiedInstall by remember { mutableStateOf(false) }
    var showInstallPermissionGuide by remember { mutableStateOf(false) }

    // 已下载过的文件直接恢复校验状态，不重复下载。
    LaunchedEffect(fullName, tagName, candidate.asset.name) {
        val file = apkFile(context, fullName, tagName, candidate.asset.name)
        if (file.exists() && file.length() > 0) {
            state = ApkDownloadState.Verifying
            val verification =
                withContext(Dispatchers.IO) {
                    verifyApkFile(file, candidate.sha256)
                }
            state = ApkDownloadState.Ready(file, verification)
        }
    }

    fun startDownload() {
        val url = candidate.asset.downloadUrl
        if (url.isNullOrBlank()) {
            state = ApkDownloadState.Failed("这个安装包没有下载地址，去 GitHub 发布页查看。")
            return
        }
        downloadJob =
            scope.launch {
                try {
                    val file =
                        downloadApk(
                            context = context,
                            fullName = fullName,
                            tagName = tagName,
                            candidate = candidate,
                            url = url,
                        ) { downloaded, total ->
                            state =
                                ApkDownloadState.Downloading(downloaded, total)
                        }
                    state = ApkDownloadState.Verifying
                    val verification =
                        withContext(Dispatchers.IO) {
                            verifyApkFile(file, candidate.sha256)
                        }
                    state = ApkDownloadState.Ready(file, verification)
                } catch (e: CancellationException) {
                    state = ApkDownloadState.Idle
                    throw e
                } catch (e: Exception) {
                    state =
                        ApkDownloadState.Failed(
                            "下载失败：${e.message ?: "网络异常"}。可重试，半成品已清理。",
                        )
                }
            }
    }

    fun install(file: File) {
        if (!context.packageManager.canRequestPackageInstalls()) {
            showInstallPermissionGuide = true
            return
        }
        val uri =
            FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file,
            )
        val intent =
            Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        runCatching { context.startActivity(intent) }
            .onFailure {
                state =
                    ApkDownloadState.Failed(
                        "系统安装器没打开，文件保留在应用专属目录，可重试安装。",
                    )
            }
    }

    Surface(
        shape = YuanlaiShapes.l,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(YuanlaiSpacing.page)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(YuanlaiSpacing.s),
            ) {
                Text(
                    candidate.asset.name,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                if (recommended) InfoTag(text = "推荐", emphasized = true)
            }
            Spacer(Modifier.height(YuanlaiSpacing.xs))
            Text(
                "版本 $tagName · ${formatBytes(candidate.asset.sizeBytes)} · " +
                    archLabel(candidate.arch) +
                    " · 来源：GitHub 官方发布资产",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(YuanlaiSpacing.xs))
            if (candidate.sha256 != null) {
                Text(
                    "SHA-256 校验值：${candidate.sha256}",
                    style =
                        MaterialTheme.typography.labelSmall.copy(
                            fontFamily = FontFamily.Monospace,
                        ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Text(
                    "发布页未公布 SHA-256 校验值，下载后无法核对完整性，" +
                        "安装前会再次提醒。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Spacer(Modifier.height(YuanlaiSpacing.m))

            when (val current = state) {
                ApkDownloadState.Idle ->
                    PrimaryButton(
                        text = "下载安装包",
                        onClick = ::startDownload,
                        modifier = Modifier.fillMaxWidth(),
                    )
                is ApkDownloadState.Downloading -> {
                    val fraction =
                        if (current.totalBytes > 0) {
                            current.downloadedBytes.toFloat() /
                                current.totalBytes.toFloat()
                        } else {
                            0f
                        }
                    LinearProgressIndicator(
                        progress = { fraction.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(YuanlaiSpacing.s))
                    Text(
                        "正在下载 ${formatBytes(current.downloadedBytes)}" +
                            if (current.totalBytes > 0) {
                                " / ${formatBytes(current.totalBytes)}"
                            } else {
                                ""
                            },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(YuanlaiSpacing.s))
                    SecondaryButton(
                        text = "取消下载",
                        onClick = { downloadJob?.cancel() },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                ApkDownloadState.Verifying ->
                    Text(
                        "下载完成，正在计算 SHA-256 校验…",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                is ApkDownloadState.Ready ->
                    when (val verification = current.verification) {
                        ApkVerification.Verified -> {
                            Text(
                                "校验一致，可以安装。",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.secondary,
                            )
                            Spacer(Modifier.height(YuanlaiSpacing.s))
                            PrimaryButton(
                                text = "安装",
                                onClick = { install(current.file) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        is ApkVerification.NotPublished -> {
                            Text(
                                "已下载。发布页未公布校验值，未能核对完整性" +
                                    "（本机指纹 ${verification.actual.take(16)}…）。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                            Spacer(Modifier.height(YuanlaiSpacing.s))
                            SecondaryButton(
                                text = "仍要安装",
                                onClick = {
                                    confirmUnverifiedInstall = true
                                },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        is ApkVerification.Mismatch -> {
                            Text(
                                "校验不一致，已拦截安装。文件可能损坏或被替换，" +
                                    "不要安装。\n期望 ${verification.expected}\n" +
                                    "实际 ${verification.actual}",
                                style =
                                    MaterialTheme.typography.bodySmall.copy(
                                        fontFamily = FontFamily.Monospace,
                                    ),
                                color = MaterialTheme.colorScheme.error,
                            )
                            Spacer(Modifier.height(YuanlaiSpacing.s))
                            SecondaryButton(
                                text = "删除已下载文件并重新下载",
                                onClick = {
                                    scope.launch(Dispatchers.IO) {
                                        current.file.delete()
                                    }
                                    state = ApkDownloadState.Idle
                                },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                is ApkDownloadState.Failed -> {
                    Text(
                        current.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                    Spacer(Modifier.height(YuanlaiSpacing.s))
                    SecondaryButton(
                        text = "重新下载",
                        onClick = ::startDownload,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }

    if (confirmUnverifiedInstall) {
        val ready = state as? ApkDownloadState.Ready
        AlertDialog(
            onDismissRequest = { confirmUnverifiedInstall = false },
            title = { Text("未校验，仍要安装？") },
            text = {
                Text(
                    "这个安装包来自 ${fullName.value} 官方发布 $tagName，" +
                        "但发布页未公布 SHA-256 校验值，源来无法核对" +
                        "下载文件是否完整、是否被替换。\n\n" +
                        "只在信任该项目时继续，安装由系统安装器完成。",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmUnverifiedInstall = false
                        ready?.let { install(it.file) }
                    },
                ) {
                    Text("仍要安装")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { confirmUnverifiedInstall = false },
                ) {
                    Text("取消")
                }
            },
        )
    }

    if (showInstallPermissionGuide) {
        AlertDialog(
            onDismissRequest = { showInstallPermissionGuide = false },
            title = { Text("需要允许安装应用") },
            text = {
                Text(
                    "安卓要求每个应用单独获得「安装未知应用」许可。" +
                        "源来只在你点击安装、且校验通过后拉起系统安装器，" +
                        "不会静默安装。\n\n" +
                        "在系统设置中允许源来安装应用后，回来再点安装。",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showInstallPermissionGuide = false
                        val intent =
                            Intent(
                                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                Uri.parse("package:${context.packageName}"),
                            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        runCatching { context.startActivity(intent) }
                    },
                ) {
                    Text("去系统设置")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showInstallPermissionGuide = false },
                ) {
                    Text("取消")
                }
            },
        )
    }
}

private fun archLabel(arch: ApkArch): String =
    when (arch) {
        ApkArch.ARM64 -> "arm64（多数新手机）"
        ApkArch.UNIVERSAL -> "通用包"
        ApkArch.ARM32 -> "arm32（旧手机）"
        ApkArch.X86_64 -> "x86_64"
        ApkArch.X86 -> "x86"
        ApkArch.UNKNOWN -> "未标注架构"
    }

/** 应用专属下载目录：外部专属目录优先，不可用时回退内部目录。 */
private fun apkDirectory(context: Context): File {
    val external =
        context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
    val base = external?.let { File(it, "apk") } ?: File(context.filesDir, "apk")
    if (!base.exists()) base.mkdirs()
    return base
}

private fun apkFile(
    context: Context,
    fullName: RepoFullName,
    tagName: String,
    assetName: String,
): File {
    fun sanitize(value: String): String = value.replace(Regex("[^A-Za-z0-9._-]"), "_")
    val name =
        "${sanitize(fullName.owner)}-${sanitize(fullName.name)}-" +
            "${sanitize(tagName)}-${sanitize(assetName)}"
    return File(apkDirectory(context), name)
}

/**
 * 应用内下载：流式写入 .part 半成品，完成后改名。
 * 取消或失败清理半成品；进度回调在主线程更新界面状态。
 */
private suspend fun downloadApk(
    context: Context,
    fullName: RepoFullName,
    tagName: String,
    candidate: ApkCandidate,
    url: String,
    onProgress: (Long, Long) -> Unit,
): File =
    withContext(Dispatchers.IO) {
        val target = apkFile(context, fullName, tagName, candidate.asset.name)
        val partial = File(target.parentFile, target.name + ".part")
        try {
            val connection =
                (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 30_000
                    readTimeout = 30_000
                    instanceFollowRedirects = true
                    setRequestProperty("Accept", "application/octet-stream")
                }
            try {
                val code = connection.responseCode
                if (code !in 200..299) {
                    throw IllegalStateException("服务器返回 $code")
                }
                val total =
                    connection.contentLengthLong.takeIf { it > 0 }
                        ?: candidate.asset.sizeBytes
                var downloaded = 0L
                var lastReported = 0L
                connection.inputStream.use { input ->
                    partial.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            // 进度回调节流，避免大文件频繁切主线程。
                            if (downloaded - lastReported >= 256 * 1024) {
                                lastReported = downloaded
                                withContext(Dispatchers.Main) {
                                    onProgress(downloaded, total)
                                }
                            }
                        }
                    }
                }
                withContext(Dispatchers.Main) { onProgress(downloaded, total) }
            } finally {
                connection.disconnect()
            }
            if (target.exists()) target.delete()
            if (!partial.renameTo(target)) {
                partial.copyTo(target, overwrite = true)
                partial.delete()
            }
            target
        } catch (e: Exception) {
            partial.delete()
            throw e
        }
    }
