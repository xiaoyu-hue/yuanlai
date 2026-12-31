package yuanlai.app.core.database

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 数据库宿主机测试（Robolectric 内存库）。
 * 覆盖用户资产读写、历史淘汰、清理缓存不伤资产、迁移登记基线。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DatabaseTest {
    private lateinit var db: YuanlaiDatabase

    @Before
    fun setUp() {
        db =
            Room
                .inMemoryDatabaseBuilder(
                    ApplicationProvider.getApplicationContext(),
                    YuanlaiDatabase::class.java,
                ).allowMainThreadQueries()
                .build()
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun `favorite like note round trip`() =
        runTest {
            val dao = db.libraryDao()
            dao.upsertFavorite(FavoriteEntity("a/b", 100, null, 0, 100, 100))
            dao.upsertLike(LikeEntity("a/b", 100, 100, 100))
            dao.upsertNote(NoteEntity("a/b", "笔记正文", 100, 100))
            assertTrue(dao.observeIsFavorite("a/b").first())
            assertTrue(dao.observeIsLiked("a/b").first())
            assertEquals("笔记正文", dao.observeNote("a/b").first()?.body)
            dao.deleteFavorite("a/b")
            assertEquals(false, dao.observeIsFavorite("a/b").first())
        }

    @Test
    fun `history trimmed to limit`() =
        runTest {
            val dao = db.libraryDao()
            repeat(205) { i ->
                dao.upsertHistory(
                    HistoryEntity("o/r$i", 1000L + i, 1, 1000L + i, 1000L + i),
                )
            }
            dao.trimHistory()
            val rows = dao.observeHistory(limit = 500).first()
            assertEquals(LibraryDao.HISTORY_LIMIT, rows.size)
            assertEquals("o/r204", rows.first().fullName)
        }

    @Test
    fun `clearing cache keeps user assets`() =
        runTest {
            val library = db.libraryDao()
            val cache = db.cacheDao()
            library.upsertFavorite(FavoriteEntity("a/b", 100, null, 0, 100, 100))
            library.upsertNote(NoteEntity("a/b", "保留", 100, 100))
            cache.upsertRepo(repoEntity())
            cache.upsertSearch(SearchCacheEntity("q=x", "a/b", 1, 100, 100, 100))
            cache.clearRepoCache()
            cache.clearSearchCache()
            cache.clearReadmeCache()
            cache.clearSourceCache()
            assertNull(cache.repo("a/b"))
            assertNull(cache.search("q=x"))
            assertTrue(library.observeIsFavorite("a/b").first())
            assertEquals("保留", library.observeNote("a/b").first()?.body)
        }

    @Test
    fun `migration registry baseline`() {
        // 版本 3：登记 1 到 2、2 到 3 两段迁移
        assertEquals(2, YuanlaiDatabase.MIGRATIONS.size)
        assertEquals(1, YuanlaiDatabase.MIGRATIONS[0].startVersion)
        assertEquals(2, YuanlaiDatabase.MIGRATIONS[0].endVersion)
        assertEquals(2, YuanlaiDatabase.MIGRATIONS[1].startVersion)
        assertEquals(3, YuanlaiDatabase.MIGRATIONS[1].endVersion)
    }

    @Test
    fun `release cache and search history round trip`() =
        runTest {
            val dao = db.extraDao()
            dao.upsertReleases(ReleaseCacheEntity("a/b", "[]", 100, 100, 100))
            assertEquals("[]", dao.releases("a/b")?.releasesJson)
            dao.upsertSearchHistory(SearchHistoryEntity("kotlin", 100, 100, 100))
            assertEquals(
                listOf("kotlin"),
                dao.observeSearchHistory().first().map { it.query },
            )
            dao.clearReleaseCache()
            assertNull(dao.releases("a/b"))
            // 清理发布缓存不触碰搜索历史（用户资产）
            assertEquals(1, dao.observeSearchHistory().first().size)
        }

    @Test
    fun `account cache round trip and clear`() =
        runTest {
            val dao = db.accountCacheDao()
            dao.upsert(AccountCacheEntity("activity:alice", "[]", 100, 100, 100))
            assertEquals("[]", dao.entry("activity:alice")?.payloadJson)
            dao.clearAll()
            assertNull(dao.entry("activity:alice"))
        }

    private fun repoEntity() =
        RepoCacheEntity(
            fullName = "a/b",
            ownerLogin = "a",
            ownerAvatarUrl = null,
            description = "desc",
            language = "Kotlin",
            starCount = 10,
            forkCount = 1,
            licenseName = "MIT",
            topicsCsv = "android",
            pushedAtEpochMs = 100,
            isArchived = false,
            homepageUrl = null,
            defaultBranch = "main",
            openIssueCount = 0,
            repoCreatedAtEpochMs = 100,
            repoUpdatedAtEpochMs = 100,
            fetchedAtEpochMs = 100,
            etag = "W/\"abc\"",
            createdAtEpochMs = 100,
            updatedAtEpochMs = 100,
        )
}
