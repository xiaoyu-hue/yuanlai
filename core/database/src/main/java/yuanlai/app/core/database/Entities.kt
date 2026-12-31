package yuanlai.app.core.database

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

// 本地数据库实体。一期建表子集：用户资产 4 表、缓存 5 表、内容 3 表。
// 二期增建 account_cache（关注动态/通知/Star 列表缓存），随账号功能落地。
// 用户资产表与缓存表分离，清理缓存永不触碰用户资产。
// 全部表带创建与更新时间；缓存表另带获取时间与 ETag。

// ---------- 用户资产 ----------

@Entity(tableName = "favorite")
data class FavoriteEntity(
    @PrimaryKey val fullName: String,
    val favoritedAtEpochMs: Long,
    val groupName: String?,
    val sortOrder: Int,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
)

@Entity(tableName = "like")
data class LikeEntity(
    @PrimaryKey val fullName: String,
    val likedAtEpochMs: Long,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
)

@Entity(tableName = "note")
data class NoteEntity(
    @PrimaryKey val fullName: String,
    val body: String,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
)

@Entity(tableName = "history", indices = [Index("viewedAtEpochMs")])
data class HistoryEntity(
    @PrimaryKey val fullName: String,
    val viewedAtEpochMs: Long,
    val viewCount: Int,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
)

// ---------- 接口缓存 ----------

@Entity(tableName = "repo_cache")
data class RepoCacheEntity(
    @PrimaryKey val fullName: String,
    val ownerLogin: String,
    val ownerAvatarUrl: String?,
    val description: String?,
    val language: String?,
    val starCount: Int,
    val forkCount: Int,
    val licenseName: String?,
    /** 主题列表以逗号连接存储，读取时拆分；主题本身不含逗号。 */
    val topicsCsv: String,
    val pushedAtEpochMs: Long?,
    val isArchived: Boolean,
    val homepageUrl: String?,
    val defaultBranch: String,
    val openIssueCount: Int,
    val repoCreatedAtEpochMs: Long?,
    val repoUpdatedAtEpochMs: Long?,
    val fetchedAtEpochMs: Long,
    val etag: String?,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
)

@Entity(tableName = "search_cache")
data class SearchCacheEntity(
    @PrimaryKey val queryKey: String,
    /** 结果仓库全名列表以换行连接存储。 */
    val fullNamesJoined: String,
    val totalCount: Int,
    val fetchedAtEpochMs: Long,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
)

@Entity(tableName = "readme_cache", primaryKeys = ["fullName", "ref"])
data class ReadmeCacheEntity(
    val fullName: String,
    val ref: String,
    val markdown: String,
    val fetchedAtEpochMs: Long,
    val etag: String?,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
)

@Entity(tableName = "source_cache", primaryKeys = ["fullName", "ref", "path"])
data class SourceCacheEntity(
    val fullName: String,
    val ref: String,
    val path: String,
    /** dir 或 file。 */
    val type: String,
    /** 目录条目列表或文件原文，二选一。 */
    val content: String,
    val fetchedAtEpochMs: Long,
    val etag: String?,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
)

// ---------- 快照内容 ----------

@Entity(tableName = "guide", primaryKeys = ["fullName", "source"])
data class GuideEntity(
    val fullName: String,
    /** GuideSource 枚举名。 */
    val source: String,
    val title: String,
    val oneLiner: String,
    val body: String,
    val writtenAtEpochMs: Long,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
)

@Entity(
    tableName = "feed_item",
    primaryKeys = ["fullName", "channelId"],
    indices = [Index("channelId")],
)
data class FeedItemEntity(
    val fullName: String,
    val channelId: String,
    val isFeatured: Boolean,
    val sortWeight: Int,
    val coverUrl: String?,
    val snapshotBatch: String,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
)

@Entity(
    tableName = "rank_entry",
    primaryKeys = ["kind", "position"],
    indices = [Index("kind")],
)
data class RankEntryEntity(
    /** RankKind 枚举名。 */
    val kind: String,
    val position: Int,
    val fullName: String,
    val metricValue: Long,
    val methodology: String,
    val computedAtEpochMs: Long,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
)

/** 发布版本缓存：整表 JSON 存一仓的版本列表，详情页离线可看。 */
@Entity(tableName = "release_cache")
data class ReleaseCacheEntity(
    @PrimaryKey val fullName: String,
    /** ReleaseInfo 列表的 JSON 序列化文本，格式由数据层定义。 */
    val releasesJson: String,
    val fetchedAtEpochMs: Long,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
)

/** 搜索历史：用户资产，清理缓存不触碰。 */
@Entity(tableName = "search_history")
data class SearchHistoryEntity(
    @PrimaryKey val query: String,
    val searchedAtEpochMs: Long,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
)

/**
 * 账号数据缓存：关注动态、通知、Star 列表以 JSON 整存，键含账号登录名。
 * 账号切换或断开时整表清理，禁止串号；与本机收藏等用户资产分离。
 */
@Entity(tableName = "account_cache")
data class AccountCacheEntity(
    @PrimaryKey val cacheKey: String,
    val payloadJson: String,
    val fetchedAtEpochMs: Long,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
)
