package yuanlai.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import yuanlai.app.YuanlaiApp
import yuanlai.app.core.common.DataResult
import yuanlai.app.core.common.YuanlaiError
import yuanlai.app.core.designsystem.YuanlaiShapes
import yuanlai.app.core.designsystem.YuanlaiSpacing
import yuanlai.app.core.designsystem.components.PrimaryButton
import yuanlai.app.core.designsystem.components.SecondaryButton
import yuanlai.app.data.repository.AccountState
import yuanlai.app.data.repository.DeviceAuthorization
import yuanlai.app.ui.components.Phase2Scaffold
import yuanlai.app.ui.components.openExternalUrl
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * GitHub 连接页（W2-01、W2-02）：设备授权流程。
 * 只读连接与写入升级共用本页，权限范围先以大白话说明再申请；
 * client_id 未配置时给出配置引导，不发请求。
 */
@Composable
fun LoginScreen(
    writeAccess: Boolean,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val context = LocalContext.current
    val container = (context.applicationContext as YuanlaiApp).container
    val repository = container.accountRepository
    val accountState by repository.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    var clientIdConfigured by remember { mutableStateOf<Boolean?>(null) }
    var authorization by remember { mutableStateOf<DeviceAuthorization?>(null) }
    var starting by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var pollingJob by remember { mutableStateOf<Job?>(null) }

    LaunchedEffect(Unit) {
        clientIdConfigured =
            container.phase2Preferences
                .config()
                .githubClientId
                .isNotBlank()
    }
    DisposableEffect(Unit) {
        onDispose { pollingJob?.cancel() }
    }

    fun startLogin() {
        if (starting || pollingJob?.isActive == true) return
        starting = true
        errorMessage = null
        scope.launch {
            when (val result = repository.beginLogin(writeAccess)) {
                is DataResult.Success -> {
                    authorization = result.value
                    starting = false
                    pollingJob =
                        scope.launch {
                            when (val awaited = repository.awaitLogin(result.value)) {
                                is DataResult.Success -> onBack()
                                is DataResult.Failure -> {
                                    authorization = null
                                    errorMessage = awaited.error.message
                                }
                            }
                        }
                }
                is DataResult.Failure -> {
                    starting = false
                    if (result.error is YuanlaiError.NotConfigured) {
                        clientIdConfigured = false
                    } else {
                        errorMessage = result.error.message
                    }
                }
            }
        }
    }

    fun cancelLogin() {
        pollingJob?.cancel()
        pollingJob = null
        authorization = null
        errorMessage = null
    }

    val connected = accountState as? AccountState.Connected
    val alreadyDone =
        connected != null && (!writeAccess || repository.hasWriteAccess())

    Phase2Scaffold(
        title = if (writeAccess) "授权写入权限" else "连接 GitHub",
        onBack = {
            cancelLogin()
            onBack()
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = YuanlaiSpacing.page),
        ) {
            Spacer(Modifier.height(YuanlaiSpacing.page))
            when {
                alreadyDone -> {
                    Text(
                        if (writeAccess) {
                            "写入权限已授权，账号 ${connected.account.login}。"
                        } else {
                            "已连接账号 ${connected.account.login}。"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(Modifier.height(YuanlaiSpacing.page))
                    PrimaryButton(
                        text = "返回",
                        onClick = onBack,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                clientIdConfigured == false ->
                    ClientIdGuide(onOpenSettings = onOpenSettings)
                authorization != null ->
                    WaitingAuthorization(
                        authorization = authorization!!,
                        onOpenBrowser = {
                            openExternalUrl(
                                context,
                                authorization!!.verificationUri,
                            )
                        },
                        onCopyCode = {
                            val clipboard =
                                context.getSystemService(
                                    Context.CLIPBOARD_SERVICE,
                                ) as? ClipboardManager
                            clipboard?.setPrimaryClip(
                                ClipData.newPlainText(
                                    "GitHub 用户码",
                                    authorization!!.userCode,
                                ),
                            )
                        },
                        onCancel = ::cancelLogin,
                    )
                else -> {
                    PermissionExplanation(writeAccess = writeAccess)
                    errorMessage?.let { message ->
                        Spacer(Modifier.height(YuanlaiSpacing.page))
                        Text(
                            message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    Spacer(Modifier.height(YuanlaiSpacing.section))
                    PrimaryButton(
                        text =
                            when {
                                starting -> "正在申请用户码…"
                                errorMessage != null -> "重新开始连接"
                                writeAccess -> "开始授权"
                                else -> "开始连接"
                            },
                        onClick = ::startLogin,
                        enabled = !starting && clientIdConfigured == true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(YuanlaiSpacing.m))
                    Text(
                        "连接使用 GitHub 官方设备授权：源来显示一个用户码，" +
                            "你在浏览器登录 GitHub 输入用户码确认，" +
                            "密码不会经过源来。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(YuanlaiSpacing.xxl))
        }
    }
}

@Composable
private fun PermissionExplanation(writeAccess: Boolean) {
    SectionTitle(if (writeAccess) "为什么需要单独授权" else "连接后能做什么")
    Text(
        if (writeAccess) {
            "加 Star、取消 Star、回复议题属于写入操作，GitHub 要求单独授权。\n\n" +
                "实际权限范围：GitHub 把这项权限（public_repo）定义为" +
                "可读写你的公开仓库相关数据。\n" +
                "源来实际用途：只有两件——加或取消 Star、回复议题评论。" +
                "不会修改你的代码，不会删除仓库，不会以你的名义创建项目。\n" +
                "撤销路径：GitHub 设置的 Applications 页面随时撤销授权；" +
                "在源来断开连接只清除本机凭据。\n\n" +
                "拒绝授权不影响只读功能：浏览、Star 同步预览、动态与通知照常可用。"
        } else {
            "只读连接申请的权限：读取你的公开个人资料（用户名、头像）、" +
                "你 Star 的项目、你关注的人、关注动态与通知，" +
                "并可把通知标记为已读。\n\n" +
                "不会修改你的仓库，不会以你的名义发内容。" +
                "加 Star、回复议题等写入权限，首次使用时再单独申请并说明。\n\n" +
                "登录凭据加密保存在本机，不上传、不进备份。" +
                "断开连接只清除本机凭据与账号缓存，本机收藏与笔记保留。"
        },
        style = MaterialTheme.typography.bodyMedium,
    )
}

@Composable
private fun WaitingAuthorization(
    authorization: DeviceAuthorization,
    onOpenBrowser: () -> Unit,
    onCopyCode: () -> Unit,
    onCancel: () -> Unit,
) {
    val expiresText =
        remember(authorization.expiresAtEpochMs) {
            SimpleDateFormat("HH:mm", Locale.getDefault())
                .format(Date(authorization.expiresAtEpochMs))
        }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            "在浏览器输入这个用户码",
            style = MaterialTheme.typography.titleMedium,
        )
        Spacer(Modifier.height(YuanlaiSpacing.m))
        Surface(
            shape = YuanlaiShapes.l,
            color = MaterialTheme.colorScheme.surface,
            border =
                BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                Modifier.padding(YuanlaiSpacing.page),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                SelectionContainer {
                    Text(
                        authorization.userCode,
                        style =
                            MaterialTheme.typography.displaySmall.copy(
                                fontFamily = FontFamily.Monospace,
                                letterSpacing = 4.sp,
                            ),
                    )
                }
                Spacer(Modifier.height(YuanlaiSpacing.s))
                Text(
                    "授权地址：${authorization.verificationUri}\n" +
                        "用户码有效期至 $expiresText，过期后重新开始即可。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(YuanlaiSpacing.page))
        PrimaryButton(
            text = "打开 GitHub 授权页",
            onClick = onOpenBrowser,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(YuanlaiSpacing.s))
        SecondaryButton(
            text = "复制用户码",
            onClick = onCopyCode,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(YuanlaiSpacing.section))
        CircularProgressIndicator()
        Spacer(Modifier.height(YuanlaiSpacing.m))
        Text(
            "正在等待授权完成。在浏览器确认后，源来会自动完成连接。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(YuanlaiSpacing.page))
        SecondaryButton(
            text = "取消连接",
            onClick = onCancel,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun ClientIdGuide(onOpenSettings: () -> Unit) {
    val context = LocalContext.current
    SectionTitle("还差一步配置")
    Text(
        "连接 GitHub 需要先准备一个 OAuth App 的 client_id 并填入设置。" +
            "client_id 不是密钥，不要填写 client_secret，源来不需要它。\n\n" +
            "步骤摘要：\n" +
            "1. 打开 GitHub 的开发者设置，新建一个 OAuth App" +
            "（名称任意，主页与回调地址填任意自己的页面，设备授权不走回调）。\n" +
            "2. 创建后在该应用设置中勾选 Enable Device Flow（启用设备授权）。\n" +
            "3. 复制页面上的 Client ID，填到源来设置页的二期配置区。\n\n" +
            "配置只保存在本机，不进入应用包。",
        style = MaterialTheme.typography.bodyMedium,
    )
    Spacer(Modifier.height(YuanlaiSpacing.section))
    SecondaryButton(
        text = "打开 GitHub 开发者设置",
        onClick = {
            openExternalUrl(context, "https://github.com/settings/developers")
        },
        modifier = Modifier.fillMaxWidth(),
    )
    Spacer(Modifier.height(YuanlaiSpacing.s))
    PrimaryButton(
        text = "去设置填写 client_id",
        onClick = onOpenSettings,
        modifier = Modifier.fillMaxWidth(),
    )
}
