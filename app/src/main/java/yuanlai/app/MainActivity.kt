package yuanlai.app

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import kotlinx.coroutines.launch
import yuanlai.app.core.designsystem.YuanlaiIconSize
import yuanlai.app.core.designsystem.YuanlaiTheme
import yuanlai.app.core.model.RepoFullName
import yuanlai.app.navigation.Destination
import yuanlai.app.navigation.extractGitHubRepoLink
import yuanlai.app.navigation.parseGitHubRepoLink
import yuanlai.app.preferences.UserPreferences
import yuanlai.app.ui.ActivityScreen
import yuanlai.app.ui.AuthorScreen
import yuanlai.app.ui.DetailScreen
import yuanlai.app.ui.DiscoverScreen
import yuanlai.app.ui.IssueDetailScreen
import yuanlai.app.ui.IssuesScreen
import yuanlai.app.ui.LibraryScreen
import yuanlai.app.ui.LoginScreen
import yuanlai.app.ui.NotificationsScreen
import yuanlai.app.ui.OnboardingScreen
import yuanlai.app.ui.ProfileScreen
import yuanlai.app.ui.RankScreen
import yuanlai.app.ui.SearchScreen
import yuanlai.app.ui.SettingsScreen
import yuanlai.app.ui.SourceScreen
import yuanlai.app.ui.StarSyncScreen
import java.net.URLDecoder
import java.net.URLEncoder

class MainActivity : ComponentActivity() {
    /** 待处理的深链仓库（W2-08），消费后清空，异常链接解析为 null 直接忽略。 */
    private val pendingDeepLink = mutableStateOf<RepoFullName?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pendingDeepLink.value = parseGitHubRepoLink(intent?.dataString)
        enableEdgeToEdge()
        setContent {
            YuanlaiRoot(
                deepLink = pendingDeepLink.value,
                onDeepLinkConsumed = { pendingDeepLink.value = null },
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingDeepLink.value = parseGitHubRepoLink(intent.dataString)
    }
}

@Composable
private fun YuanlaiRoot(
    deepLink: RepoFullName?,
    onDeepLinkConsumed: () -> Unit,
) {
    val context = LocalContext.current
    val container = (context.applicationContext as YuanlaiApp).container
    val preferences by container.preferences.preferences
        .collectAsStateWithLifecycle(initialValue = UserPreferences())
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    // 启动恢复账号连接：无令牌时不发请求，访客冷启动保持零请求；
    // 有令牌时核实身份，失效同步到全部页面。
    LaunchedEffect(Unit) {
        container.accountRepository.restore()
    }

    YuanlaiTheme(mode = preferences.themeMode) {
        CompositionLocalProvider(
            LocalDensity provides
                Density(
                    density = density.density,
                    fontScale = density.fontScale * preferences.fontScale,
                ),
        ) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background,
            ) {
                if (!preferences.onboardingDone) {
                    OnboardingScreen(
                        onDone = { channels ->
                            scope.launch {
                                container.preferences
                                    .setOnboarding(true, channels)
                            }
                        },
                    )
                } else {
                    YuanlaiNavHost(
                        deepLink = deepLink,
                        onDeepLinkConsumed = onDeepLinkConsumed,
                        preferences = preferences,
                        onThemeModeChange = { mode ->
                            scope.launch {
                                container.preferences.setThemeMode(mode)
                            }
                        },
                        onChannelsChange = { channels ->
                            scope.launch {
                                container.preferences
                                    .setSelectedChannels(channels)
                            }
                        },
                    )
                }
            }
        }
    }
}

private object Routes {
    const val SEARCH = "search"
    const val SETTINGS = "settings"
    const val LOGIN = "login?write={write}"
    const val STAR_SYNC = "star-sync"
    const val ACTIVITY = "activity"
    const val NOTIFICATIONS = "notifications"

    fun login(writeAccess: Boolean): String = "login?write=$writeAccess"

    const val DETAIL = "detail/{owner}/{repo}"
    const val AUTHOR = "author/{login}"
    const val ISSUES = "issues/{owner}/{repo}?branch={branch}"
    const val ISSUE =
        "issue/{owner}/{repo}/{number}?title={title}&state={state}" +
            "&author={author}&branch={branch}"
    const val SOURCE = "source/{owner}/{repo}?path={path}"

    fun detail(fullName: RepoFullName): String = "detail/${fullName.owner}/${fullName.name}"

    fun author(login: String): String = "author/$login"

    fun issues(
        fullName: RepoFullName,
        branch: String,
    ): String =
        "issues/${fullName.owner}/${fullName.name}?branch=" +
            URLEncoder.encode(branch, "UTF-8")

    fun issue(
        fullName: RepoFullName,
        number: Int,
        title: String,
        state: String,
        author: String,
        branch: String,
    ): String =
        "issue/${fullName.owner}/${fullName.name}/$number" +
            "?title=" + URLEncoder.encode(title, "UTF-8") +
            "&state=" + URLEncoder.encode(state, "UTF-8") +
            "&author=" + URLEncoder.encode(author, "UTF-8") +
            "&branch=" + URLEncoder.encode(branch, "UTF-8")

    fun source(
        fullName: RepoFullName,
        path: String,
    ): String =
        "source/${fullName.owner}/${fullName.name}?path=" +
            URLEncoder.encode(path, "UTF-8")
}

@Composable
private fun YuanlaiNavHost(
    deepLink: RepoFullName?,
    onDeepLinkConsumed: () -> Unit,
    preferences: UserPreferences,
    onThemeModeChange: (yuanlai.app.core.designsystem.ThemeMode) -> Unit,
    onChannelsChange: (Set<String>) -> Unit,
) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val current = Destination.fromRoute(currentRoute)
    val showBottomBar =
        Destination.entries.any { it.route == currentRoute }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    fun navigate(destination: Destination) {
        navController.navigate(destination.route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    fun openRepo(fullName: RepoFullName) {
        navController.navigate(Routes.detail(fullName))
    }

    // 深链到达后直达仓库详情，消费即清空，旋转与重组不重复导航。
    LaunchedEffect(deepLink) {
        if (deepLink != null) {
            openRepo(deepLink)
            onDeepLinkConsumed()
        }
    }

    ClipboardHintEffect(
        enabled = preferences.clipboardHintEnabled,
        onRepo = { fullName ->
            scope.launch {
                val result =
                    snackbarHostState.showSnackbar(
                        message = "剪贴板里有仓库链接：${fullName.value}",
                        actionLabel = "打开",
                    )
                if (result == SnackbarResult.ActionPerformed) {
                    openRepo(fullName)
                }
            }
        },
    )

    Scaffold(
        bottomBar = {
            if (showBottomBar) {
                NavigationBar {
                    Destination.entries.forEach { destination ->
                        val selected = current == destination
                        NavigationBarItem(
                            selected = selected,
                            onClick = { navigate(destination) },
                            icon = {
                                Icon(
                                    if (selected) {
                                        destination.selectedIcon
                                    } else {
                                        destination.icon
                                    },
                                    contentDescription = destination.label,
                                    modifier =
                                        Modifier.padding(
                                            YuanlaiIconSize.inline / 4,
                                        ),
                                )
                            },
                            label = { Text(destination.label) },
                            alwaysShowLabel = true,
                        )
                    }
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        Box(Modifier.padding(padding)) {
            NavHost(
                navController = navController,
                startDestination = Destination.start.route,
            ) {
                composable(Destination.DISCOVER.route) {
                    DiscoverScreen(
                        onSearch = { navController.navigate(Routes.SEARCH) },
                        onRepo = ::openRepo,
                    )
                }
                composable(Destination.RANK.route) {
                    RankScreen(onRepo = ::openRepo)
                }
                composable(Destination.LIBRARY.route) {
                    LibraryScreen(
                        onDiscover = { navigate(Destination.DISCOVER) },
                        onRepo = ::openRepo,
                    )
                }
                composable(Destination.PROFILE.route) {
                    ProfileScreen(
                        onOpenLibrary = { navigate(Destination.LIBRARY) },
                        onOpenSettings = {
                            navController.navigate(Routes.SETTINGS)
                        },
                        onOpenLogin = {
                            navController.navigate(Routes.login(false))
                        },
                        onOpenStarSync = {
                            navController.navigate(Routes.STAR_SYNC)
                        },
                        onOpenActivity = {
                            navController.navigate(Routes.ACTIVITY)
                        },
                        onOpenNotifications = {
                            navController.navigate(Routes.NOTIFICATIONS)
                        },
                        onThemeModeChange = onThemeModeChange,
                        onChannelsChange = onChannelsChange,
                    )
                }
                composable(Routes.SEARCH) {
                    SearchScreen(
                        onBack = { navController.popBackStack() },
                        onRepo = ::openRepo,
                    )
                }
                composable(Routes.SETTINGS) {
                    SettingsScreen(onBack = { navController.popBackStack() })
                }
                composable(
                    Routes.LOGIN,
                    arguments =
                        listOf(
                            navArgument("write") {
                                type = NavType.BoolType
                                defaultValue = false
                            },
                        ),
                ) { entry ->
                    LoginScreen(
                        writeAccess =
                            entry.arguments?.getBoolean("write") ?: false,
                        onBack = { navController.popBackStack() },
                        onOpenSettings = {
                            navController.navigate(Routes.SETTINGS)
                        },
                    )
                }
                composable(Routes.STAR_SYNC) {
                    StarSyncScreen(
                        onBack = { navController.popBackStack() },
                        onOpenLogin = {
                            navController.navigate(Routes.login(false))
                        },
                        onOpenWriteLogin = {
                            navController.navigate(Routes.login(true))
                        },
                        onRepo = ::openRepo,
                    )
                }
                composable(Routes.ACTIVITY) {
                    ActivityScreen(
                        onBack = { navController.popBackStack() },
                        onOpenLogin = {
                            navController.navigate(Routes.login(false))
                        },
                        onRepo = ::openRepo,
                        onAuthor = { login ->
                            navController.navigate(Routes.author(login))
                        },
                    )
                }
                composable(Routes.NOTIFICATIONS) {
                    NotificationsScreen(
                        onBack = { navController.popBackStack() },
                        onOpenLogin = {
                            navController.navigate(Routes.login(false))
                        },
                        onRepo = ::openRepo,
                    )
                }
                composable(
                    Routes.DETAIL,
                    arguments =
                        listOf(
                            navArgument("owner") {
                                type = NavType.StringType
                            },
                            navArgument("repo") {
                                type = NavType.StringType
                            },
                        ),
                ) { entry ->
                    val owner = entry.arguments?.getString("owner").orEmpty()
                    val repo = entry.arguments?.getString("repo").orEmpty()
                    val fullName =
                        RepoFullName.parseOrNull("$owner/$repo")
                    if (fullName != null) {
                        DetailScreen(
                            fullName = fullName,
                            onBack = { navController.popBackStack() },
                            onRepo = ::openRepo,
                            onAuthor = { login ->
                                navController.navigate(Routes.author(login))
                            },
                            onSource = { name, path ->
                                navController.navigate(
                                    Routes.source(name, path),
                                )
                            },
                            onOpenLogin = {
                                navController.navigate(Routes.login(false))
                            },
                            onOpenWriteLogin = {
                                navController.navigate(Routes.login(true))
                            },
                            onOpenIssues = { name, branch ->
                                navController.navigate(
                                    Routes.issues(name, branch),
                                )
                            },
                        )
                    }
                }
                composable(
                    Routes.ISSUES,
                    arguments =
                        listOf(
                            navArgument("owner") {
                                type = NavType.StringType
                            },
                            navArgument("repo") {
                                type = NavType.StringType
                            },
                            navArgument("branch") {
                                type = NavType.StringType
                                defaultValue = "main"
                            },
                        ),
                ) { entry ->
                    val owner = entry.arguments?.getString("owner").orEmpty()
                    val repo = entry.arguments?.getString("repo").orEmpty()
                    val branch =
                        URLDecoder.decode(
                            entry.arguments?.getString("branch") ?: "main",
                            "UTF-8",
                        )
                    val fullName = RepoFullName.parseOrNull("$owner/$repo")
                    if (fullName != null) {
                        IssuesScreen(
                            fullName = fullName,
                            onBack = { navController.popBackStack() },
                            onIssue = { issue ->
                                navController.navigate(
                                    Routes.issue(
                                        fullName = fullName,
                                        number = issue.number,
                                        title = issue.title,
                                        state = issue.state,
                                        author = issue.authorLogin,
                                        branch = branch,
                                    ),
                                )
                            },
                        )
                    }
                }
                composable(
                    Routes.ISSUE,
                    arguments =
                        listOf(
                            navArgument("owner") {
                                type = NavType.StringType
                            },
                            navArgument("repo") {
                                type = NavType.StringType
                            },
                            navArgument("number") {
                                type = NavType.IntType
                            },
                            navArgument("title") {
                                type = NavType.StringType
                                defaultValue = ""
                            },
                            navArgument("state") {
                                type = NavType.StringType
                                defaultValue = "open"
                            },
                            navArgument("author") {
                                type = NavType.StringType
                                defaultValue = ""
                            },
                            navArgument("branch") {
                                type = NavType.StringType
                                defaultValue = "main"
                            },
                        ),
                ) { entry ->
                    val owner = entry.arguments?.getString("owner").orEmpty()
                    val repo = entry.arguments?.getString("repo").orEmpty()
                    val fullName = RepoFullName.parseOrNull("$owner/$repo")
                    if (fullName != null) {
                        fun decoded(key: String): String =
                            URLDecoder.decode(
                                entry.arguments?.getString(key).orEmpty(),
                                "UTF-8",
                            )
                        IssueDetailScreen(
                            fullName = fullName,
                            number =
                                entry.arguments?.getInt("number") ?: 0,
                            title = decoded("title"),
                            state = decoded("state").ifBlank { "open" },
                            authorLogin = decoded("author"),
                            branch = decoded("branch").ifBlank { "main" },
                            onBack = { navController.popBackStack() },
                            onOpenLogin = {
                                navController.navigate(Routes.login(false))
                            },
                            onOpenWriteLogin = {
                                navController.navigate(Routes.login(true))
                            },
                        )
                    }
                }
                composable(
                    Routes.AUTHOR,
                    arguments =
                        listOf(
                            navArgument("login") {
                                type = NavType.StringType
                            },
                        ),
                ) { entry ->
                    val login = entry.arguments?.getString("login").orEmpty()
                    AuthorScreen(
                        login = login,
                        onBack = { navController.popBackStack() },
                        onRepo = ::openRepo,
                    )
                }
                composable(
                    Routes.SOURCE,
                    arguments =
                        listOf(
                            navArgument("owner") {
                                type = NavType.StringType
                            },
                            navArgument("repo") {
                                type = NavType.StringType
                            },
                            navArgument("path") {
                                type = NavType.StringType
                                defaultValue = ""
                            },
                        ),
                ) { entry ->
                    val owner = entry.arguments?.getString("owner").orEmpty()
                    val repo = entry.arguments?.getString("repo").orEmpty()
                    val path =
                        URLDecoder.decode(
                            entry.arguments?.getString("path").orEmpty(),
                            "UTF-8",
                        )
                    val fullName =
                        RepoFullName.parseOrNull("$owner/$repo")
                    if (fullName != null) {
                        SourceScreen(
                            fullName = fullName,
                            initialPath = path,
                            onBack = { navController.popBackStack() },
                            onNavigate = { target ->
                                navController.navigate(
                                    Routes.source(fullName, target),
                                )
                            },
                        )
                    }
                }
            }
        }
    }
}

/**
 * 剪贴板识别：回到前台时检查一次，同一链接不重复打扰，可在设置关闭。
 */
@Composable
private fun ClipboardHintEffect(
    enabled: Boolean,
    onRepo: (RepoFullName) -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val lastSeen = remember { mutableStateOf<String?>(null) }
    DisposableEffect(lifecycleOwner, enabled) {
        val observer =
            LifecycleEventObserver { _, event ->
                if (enabled && event == Lifecycle.Event.ON_RESUME) {
                    val clipboard =
                        context.getSystemService(Context.CLIPBOARD_SERVICE)
                            as? ClipboardManager
                    val text =
                        clipboard
                            ?.primaryClip
                            ?.takeIf { it.itemCount > 0 }
                            ?.getItemAt(0)
                            ?.coerceToText(context)
                            ?.toString()
                    if (text != null &&
                        text != lastSeen.value &&
                        text.contains("github.com")
                    ) {
                        lastSeen.value = text
                        extractGitHubRepoLink(text)?.let(onRepo)
                    }
                }
            }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(enabled) {
        if (!enabled) lastSeen.value = null
    }
}
