package yuanlai.app.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/** 用户资产 DAO：收藏、喜欢、笔记、历史。离线可用，界面单一数据源。 */
@Dao
interface LibraryDao {
    @Query("SELECT * FROM favorite ORDER BY sortOrder ASC, favoritedAtEpochMs DESC")
    fun observeFavorites(): Flow<List<FavoriteEntity>>

    @Query("SELECT EXISTS(SELECT 1 FROM favorite WHERE fullName = :fullName)")
    fun observeIsFavorite(fullName: String): Flow<Boolean>

    @Upsert
    suspend fun upsertFavorite(entity: FavoriteEntity)

    @Query("DELETE FROM favorite WHERE fullName = :fullName")
    suspend fun deleteFavorite(fullName: String)

    @Query("SELECT * FROM `like` ORDER BY likedAtEpochMs DESC")
    fun observeLikes(): Flow<List<LikeEntity>>

    @Query("SELECT EXISTS(SELECT 1 FROM `like` WHERE fullName = :fullName)")
    fun observeIsLiked(fullName: String): Flow<Boolean>

    @Upsert
    suspend fun upsertLike(entity: LikeEntity)

    @Query("DELETE FROM `like` WHERE fullName = :fullName")
    suspend fun deleteLike(fullName: String)

    @Query("SELECT * FROM note ORDER BY updatedAtEpochMs DESC")
    fun observeNotes(): Flow<List<NoteEntity>>

    @Query("SELECT * FROM note WHERE fullName = :fullName")
    fun observeNote(fullName: String): Flow<NoteEntity?>

    @Upsert
    suspend fun upsertNote(entity: NoteEntity)

    @Query("DELETE FROM note WHERE fullName = :fullName")
    suspend fun deleteNote(fullName: String)

    @Query("SELECT * FROM history ORDER BY viewedAtEpochMs DESC LIMIT :limit")
    fun observeHistory(limit: Int = HISTORY_LIMIT): Flow<List<HistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertHistory(entity: HistoryEntity)

    @Query(
        "DELETE FROM history WHERE fullName NOT IN " +
            "(SELECT fullName FROM history ORDER BY viewedAtEpochMs DESC LIMIT :limit)",
    )
    suspend fun trimHistory(limit: Int = HISTORY_LIMIT)

    @Query("DELETE FROM history")
    suspend fun clearHistory()

    @Query("SELECT * FROM history WHERE fullName = :fullName")
    suspend fun historyEntry(fullName: String): HistoryEntity?

    @Query("SELECT * FROM favorite")
    suspend fun allFavorites(): List<FavoriteEntity>

    @Query("SELECT * FROM `like`")
    suspend fun allLikes(): List<LikeEntity>

    @Query("SELECT * FROM note")
    suspend fun allNotes(): List<NoteEntity>

    @Query("SELECT * FROM history ORDER BY viewedAtEpochMs DESC")
    suspend fun allHistory(): List<HistoryEntity>

    companion object {
        /** 历史保留最近 200 条，超限自动淘汰最旧记录。 */
        const val HISTORY_LIMIT = 200
    }
}

/** 接口缓存 DAO：详情、搜索、README、源码。清理只动本组表。 */
@Dao
interface CacheDao {
    @Query("SELECT * FROM repo_cache WHERE fullName = :fullName")
    suspend fun repo(fullName: String): RepoCacheEntity?

    @Query("SELECT * FROM repo_cache WHERE fullName IN (:fullNames)")
    suspend fun repos(fullNames: List<String>): List<RepoCacheEntity>

    @Upsert
    suspend fun upsertRepo(entity: RepoCacheEntity)

    @Query("UPDATE repo_cache SET fetchedAtEpochMs = :now WHERE fullName = :fullName")
    suspend fun touchRepo(
        fullName: String,
        now: Long,
    )

    @Query("SELECT * FROM search_cache WHERE queryKey = :queryKey")
    suspend fun search(queryKey: String): SearchCacheEntity?

    @Upsert
    suspend fun upsertSearch(entity: SearchCacheEntity)

    @Query("SELECT * FROM readme_cache WHERE fullName = :fullName AND ref = :ref")
    suspend fun readme(
        fullName: String,
        ref: String,
    ): ReadmeCacheEntity?

    @Upsert
    suspend fun upsertReadme(entity: ReadmeCacheEntity)

    @Query(
        "UPDATE readme_cache SET fetchedAtEpochMs = :now " +
            "WHERE fullName = :fullName AND ref = :ref",
    )
    suspend fun touchReadme(
        fullName: String,
        ref: String,
        now: Long,
    )

    @Query(
        "SELECT * FROM source_cache " +
            "WHERE fullName = :fullName AND ref = :ref AND path = :path",
    )
    suspend fun source(
        fullName: String,
        ref: String,
        path: String,
    ): SourceCacheEntity?

    @Upsert
    suspend fun upsertSource(entity: SourceCacheEntity)

    /** 清理全部接口缓存。禁止在此添加用户资产表。 */
    @Query("DELETE FROM repo_cache")
    suspend fun clearRepoCache()

    @Query("DELETE FROM search_cache")
    suspend fun clearSearchCache()

    @Query("DELETE FROM readme_cache")
    suspend fun clearReadmeCache()

    @Query("DELETE FROM source_cache")
    suspend fun clearSourceCache()
}

/** 快照内容 DAO：导读、发现流、榜单。快照导入在事务中整批替换。 */
@Dao
interface ContentDao {
    @Query("SELECT * FROM guide WHERE fullName = :fullName ORDER BY source ASC")
    suspend fun guides(fullName: String): List<GuideEntity>

    @Upsert
    suspend fun upsertGuides(entities: List<GuideEntity>)

    @Query(
        "SELECT * FROM feed_item WHERE channelId = :channelId " +
            "ORDER BY sortWeight DESC, fullName ASC",
    )
    fun observeFeed(channelId: String): Flow<List<FeedItemEntity>>

    @Upsert
    suspend fun upsertFeedItems(entities: List<FeedItemEntity>)

    @Query("DELETE FROM feed_item WHERE snapshotBatch != :batch")
    suspend fun deleteFeedItemsExceptBatch(batch: String)

    @Query("SELECT * FROM rank_entry WHERE kind = :kind ORDER BY position ASC")
    fun observeRank(kind: String): Flow<List<RankEntryEntity>>

    @Upsert
    suspend fun upsertRankEntries(entities: List<RankEntryEntity>)

    @Query("DELETE FROM rank_entry WHERE kind = :kind")
    suspend fun deleteRank(kind: String)

    @Query("SELECT * FROM guide")
    suspend fun allGuides(): List<GuideEntity>

    @Query("SELECT * FROM feed_item ORDER BY sortWeight DESC, fullName ASC")
    fun observeAllFeed(): Flow<List<FeedItemEntity>>

    @Query("SELECT COUNT(*) FROM feed_item")
    suspend fun feedCount(): Int

    @Query("DELETE FROM guide")
    suspend fun clearGuides()

    @Query("DELETE FROM feed_item")
    suspend fun clearFeed()

    @Query("DELETE FROM rank_entry")
    suspend fun clearRanks()
}

/** 发布版本与搜索历史 DAO。 */
@Dao
interface ExtraDao {
    @Query("SELECT * FROM release_cache WHERE fullName = :fullName")
    suspend fun releases(fullName: String): ReleaseCacheEntity?

    @Upsert
    suspend fun upsertReleases(entity: ReleaseCacheEntity)

    @Query("DELETE FROM release_cache")
    suspend fun clearReleaseCache()

    @Query("SELECT * FROM search_history ORDER BY searchedAtEpochMs DESC LIMIT :limit")
    fun observeSearchHistory(limit: Int = 20): Flow<List<SearchHistoryEntity>>

    @Upsert
    suspend fun upsertSearchHistory(entity: SearchHistoryEntity)

    @Query("DELETE FROM search_history WHERE query = :query")
    suspend fun deleteSearchHistory(query: String)

    @Query("DELETE FROM search_history")
    suspend fun clearSearchHistory()
}

/** 账号缓存 DAO：只存接口响应归一化后的 JSON，清理不触碰用户资产。 */
@Dao
interface AccountCacheDao {
    @Query("SELECT * FROM account_cache WHERE cacheKey = :cacheKey")
    suspend fun entry(cacheKey: String): AccountCacheEntity?

    @Upsert
    suspend fun upsert(entry: AccountCacheEntity)

    @Query("DELETE FROM account_cache WHERE cacheKey = :cacheKey")
    suspend fun delete(cacheKey: String)

    @Query("DELETE FROM account_cache")
    suspend fun clearAll()
}
