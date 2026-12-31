package yuanlai.app.di

import android.content.Context
import yuanlai.app.core.database.YuanlaiDatabase
import yuanlai.app.core.network.AccessTokenHolder
import yuanlai.app.core.network.NetworkClient
import yuanlai.app.data.repository.AccountRepository
import yuanlai.app.data.repository.AiGuideClient
import yuanlai.app.data.repository.DataStorePhase2Preferences
import yuanlai.app.data.repository.DataStoreTokenStore
import yuanlai.app.data.repository.LibraryRepository
import yuanlai.app.data.repository.RepoRepository
import yuanlai.app.data.repository.SnapshotRepository
import yuanlai.app.preferences.AppPreferences

/**
 * 手工依赖组装。一期依赖图简单，不引入依赖注入框架；
 * 出现多实现替换或测试替身需求时再评估。
 */
class AppContainer(
    context: Context,
) {
    private val appContext: Context = context.applicationContext

    private val database: YuanlaiDatabase by lazy {
        YuanlaiDatabase.create(appContext)
    }

    /** 令牌持有者：账号层写入，认证拦截器读取；401 回调由账号仓库注册。 */
    private val tokenHolder = AccessTokenHolder()
    private val networkClient: NetworkClient by lazy {
        NetworkClient.create(tokenHolder = tokenHolder)
    }

    val preferences: AppPreferences by lazy { AppPreferences(appContext) }

    val libraryRepository: LibraryRepository by lazy {
        LibraryRepository(
            database.libraryDao(),
            database.cacheDao(),
            database.extraDao(),
        )
    }
    val repoRepository: RepoRepository by lazy {
        RepoRepository(
            api = networkClient.api,
            cacheDao = database.cacheDao(),
            rateLimitTracker = networkClient.rateLimitTracker,
            extraDao = database.extraDao(),
        )
    }
    val snapshotRepository: SnapshotRepository by lazy {
        SnapshotRepository(database.contentDao(), database.cacheDao())
    }

    /** 二期偏好：OAuth client_id 覆盖、AI 导读后端地址、忽略版本。 */
    val phase2Preferences: DataStorePhase2Preferences by lazy {
        DataStorePhase2Preferences(appContext)
    }

    val accountRepository: AccountRepository by lazy {
        AccountRepository(
            api = networkClient.api,
            rateLimitTracker = networkClient.rateLimitTracker,
            tokenStore = DataStoreTokenStore(appContext),
            preferences = phase2Preferences,
            tokenHolder = tokenHolder,
            libraryDao = database.libraryDao(),
            accountCacheDao = database.accountCacheDao(),
        )
    }

    val aiGuideClient: AiGuideClient by lazy {
        AiGuideClient(phase2Preferences)
    }

    val rateLimitState get() = networkClient.rateLimitTracker.state
}
