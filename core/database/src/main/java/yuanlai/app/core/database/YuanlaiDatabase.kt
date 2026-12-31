package yuanlai.app.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * 本地数据库，结构化数据真源。版本 3：1 到 2 新增发布缓存与搜索历史表，
 * 2 到 3 新增 account_cache 账号缓存表。
 * 迁移纪律：显式迁移脚本加迁移测试，禁止破坏性迁移作为正式路径；
 * 新增版本时在 MIGRATIONS 登记并补迁移测试，schema 导出随仓保存。
 */
@Database(
    entities = [
        FavoriteEntity::class,
        LikeEntity::class,
        NoteEntity::class,
        HistoryEntity::class,
        RepoCacheEntity::class,
        SearchCacheEntity::class,
        ReadmeCacheEntity::class,
        SourceCacheEntity::class,
        GuideEntity::class,
        FeedItemEntity::class,
        RankEntryEntity::class,
        ReleaseCacheEntity::class,
        SearchHistoryEntity::class,
        AccountCacheEntity::class,
    ],
    version = 3,
    exportSchema = true,
)
abstract class YuanlaiDatabase : RoomDatabase() {
    abstract fun libraryDao(): LibraryDao

    abstract fun cacheDao(): CacheDao

    abstract fun contentDao(): ContentDao

    abstract fun extraDao(): ExtraDao

    abstract fun accountCacheDao(): AccountCacheDao

    companion object {
        const val NAME = "yuanlai.db"

        /** 版本 1 到 2：新增 release_cache 与 search_history 两表，不动既有数据。 */
        val MIGRATION_1_2: Migration =
            object : Migration(1, 2) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS `release_cache` (" +
                            "`fullName` TEXT NOT NULL, `releasesJson` TEXT NOT NULL, " +
                            "`fetchedAtEpochMs` INTEGER NOT NULL, " +
                            "`createdAtEpochMs` INTEGER NOT NULL, " +
                            "`updatedAtEpochMs` INTEGER NOT NULL, PRIMARY KEY(`fullName`))",
                    )
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS `search_history` (" +
                            "`query` TEXT NOT NULL, `searchedAtEpochMs` INTEGER NOT NULL, " +
                            "`createdAtEpochMs` INTEGER NOT NULL, " +
                            "`updatedAtEpochMs` INTEGER NOT NULL, PRIMARY KEY(`query`))",
                    )
                }
            }

        /** 版本 2 到 3：新增 account_cache 表，不动既有数据。 */
        val MIGRATION_2_3: Migration =
            object : Migration(2, 3) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS `account_cache` (" +
                            "`cacheKey` TEXT NOT NULL, `payloadJson` TEXT NOT NULL, " +
                            "`fetchedAtEpochMs` INTEGER NOT NULL, " +
                            "`createdAtEpochMs` INTEGER NOT NULL, " +
                            "`updatedAtEpochMs` INTEGER NOT NULL, " +
                            "PRIMARY KEY(`cacheKey`))",
                    )
                }
            }

        val MIGRATIONS: Array<Migration> = arrayOf(MIGRATION_1_2, MIGRATION_2_3)

        fun create(context: Context): YuanlaiDatabase =
            Room
                .databaseBuilder(context, YuanlaiDatabase::class.java, NAME)
                .addMigrations(*MIGRATIONS)
                .build()
    }
}
