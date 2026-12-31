package yuanlai.app

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okio.Path.Companion.toOkioPath
import yuanlai.app.di.AppContainer

/**
 * 应用入口。默认零遥测：不初始化任何统计或崩溃上报服务。
 * 冷启动只做本地快照装载，零网络请求。
 */
class YuanlaiApp :
    Application(),
    SingletonImageLoader.Factory {
    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        appScope.launch {
            val text =
                runCatching {
                    assets.open(SNAPSHOT_ASSET).bufferedReader().use { it.readText() }
                }.getOrNull()
            if (text != null) {
                container.snapshotRepository.importSnapshot(text)
            }
        }
    }

    /** Coil 图片加载：内存加磁盘缓存上限，省流量模式由界面层决定是否加载。 */
    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader
            .Builder(context)
            .components { add(OkHttpNetworkFetcherFactory()) }
            .memoryCache {
                MemoryCache
                    .Builder()
                    .maxSizePercent(context, 0.2)
                    .build()
            }.diskCache {
                DiskCache
                    .Builder()
                    .directory(cacheDir.resolve("images").toOkioPath())
                    .maxSizeBytes(64L * 1024 * 1024)
                    .build()
            }.crossfade(true)
            .build()

    private companion object {
        const val SNAPSHOT_ASSET = "snapshot.json"
    }
}
