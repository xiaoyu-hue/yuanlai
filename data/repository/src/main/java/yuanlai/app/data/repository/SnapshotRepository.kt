package yuanlai.app.data.repository

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import yuanlai.app.core.database.CacheDao
import yuanlai.app.core.database.ContentDao
import yuanlai.app.core.database.FeedItemEntity
import yuanlai.app.core.database.GuideEntity
import yuanlai.app.core.database.RankEntryEntity
import yuanlai.app.core.database.RepoCacheEntity
import yuanlai.app.core.model.Guide
import yuanlai.app.core.model.GuideSource
import yuanlai.app.core.model.RankKind
import yuanlai.app.core.model.RankRow
import yuanlai.app.core.model.RepoCard
import yuanlai.app.core.model.RepoFullName
import yuanlai.app.core.model.RepoSummary

/**
 * 随包快照：冷启动零请求的来源。快照文件由流水线生成（tools/snapshot-pipeline），
 * 格式见 docs/05 数据与内容规范。导入在整批校验通过后替换内容表；
 * 损坏快照被拒绝，旧内容继续可用。
 */
@Serializable
data class SnapshotFile(
    val version: Int,
    val batch: String,
    val generatedAtEpochMs: Long,
    val channels: List<SnapshotChannel> = emptyList(),
    val repos: List<SnapshotRepo> = emptyList(),
    val ranks: Map<String, List<String>> = emptyMap(),
)

@Serializable
data class SnapshotChannel(
    val id: String,
    val name: String,
)

@Serializable
data class SnapshotGuide(
    val title: String,
    val oneLiner: String,
    val body: String,
    val source: String = "HUMAN",
    val writtenAtEpochMs: Long = 0L,
)

@Serializable
data class SnapshotRepo(
    val fullName: String,
    val ownerLogin: String,
    val ownerAvatarUrl: String? = null,
    val description: String? = null,
    val language: String? = null,
    val starCount: Int = 0,
    val forkCount: Int = 0,
    val licenseName: String? = null,
    val topics: List<String> = emptyList(),
    val pushedAtEpochMs: Long? = null,
    val createdAtEpochMs: Long? = null,
    val isArchived: Boolean = false,
    val homepageUrl: String? = null,
    val defaultBranch: String = "main",
    val openIssueCount: Int = 0,
    val channelId: String,
    val isFeatured: Boolean = false,
    val sortWeight: Int = 0,
    val coverUrl: String? = null,
    val guide: SnapshotGuide? = null,
    /** 涨星差分（二期 W2-10）；旧快照无此字段，缺失按数据不足处理。 */
    val growth: SnapshotGrowth? = null,
)

@Serializable
data class SnapshotGrowth(
    val delta1d: Int? = null,
    val delta3d: Int? = null,
    val delta7d: Int? = null,
    val dataInsufficient: Boolean = true,
)

/** 榜单口径文案：与流水线计算口径一致，界面明示。 */
object RankMethodology {
    fun of(kind: RankKind): String =
        when (kind) {
            RankKind.TOTAL -> "按总 Star 数排序，数据来自随包快照"
            RankKind.RISING -> "近两年内创建、Star 不少于 1000 的项目按 Star 排序"
            RankKind.ACTIVE -> "近 90 天内有更新、Star 不少于 5000 的项目按 Star 排序"
            RankKind.STAR_GROWTH -> "候选池内近 7 天 Star 增量，自有快照差分，数据不足不入榜"
        }
}

private val snapshotJson =
    Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

/** 解析并校验快照。任一关键字段不合法返回 null，调用方保留旧内容。 */
fun parseSnapshot(text: String): SnapshotFile? {
    val snapshot =
        runCatching { snapshotJson.decodeFromString<SnapshotFile>(text) }
            .getOrNull() ?: return null
    if (snapshot.version != 1 || snapshot.repos.isEmpty()) return null
    val names = HashSet<String>()
    for (repo in snapshot.repos) {
        if (RepoFullName.parseOrNull(repo.fullName) == null) return null
        if (repo.channelId.isBlank() || repo.ownerLogin.isBlank()) return null
        if (!names.add(repo.fullName)) return null
        val guide = repo.guide
        if (guide != null && (guide.title.isBlank() || guide.oneLiner.isBlank())) {
            return null
        }
    }
    for ((kind, entries) in snapshot.ranks) {
        if (runCatching { RankKind.valueOf(kind) }.isFailure) return null
        if (entries.any { it !in names }) return null
    }
    return snapshot
}

class SnapshotRepository(
    private val contentDao: ContentDao,
    private val cacheDao: CacheDao,
    private val nowEpochMs: () -> Long = System::currentTimeMillis,
) {
    /**
     * 导入快照：仓库摘要进 repo_cache（详情与卡片共用），
     * 导读、发现流、榜单整批替换。已导入同批次时跳过，冷启动不重复写库。
     * 返回是否实际导入；快照损坏返回 false 且不动旧内容。
     */
    suspend fun importSnapshot(text: String): Boolean {
        val snapshot = parseSnapshot(text) ?: return false
        val existing = contentDao.feedCount()
        if (existing > 0) {
            val currentBatch =
                contentDao.observeAllFeed().firstOrNullBatch()
            if (currentBatch == snapshot.batch) return false
        }
        val now = nowEpochMs()
        val fetchedAt = snapshot.generatedAtEpochMs
        snapshot.repos.forEach { repo ->
            val cached = cacheDao.repo(repo.fullName)
            // 在线详情更新过的数据不被旧快照覆盖：只在缓存缺失或更旧时写入
            if (cached == null || cached.fetchedAtEpochMs <= fetchedAt) {
                cacheDao.upsertRepo(repo.toCacheEntity(fetchedAt, now))
            }
        }
        contentDao.clearGuides()
        contentDao.clearFeed()
        contentDao.clearRanks()
        contentDao.upsertGuides(
            snapshot.repos.mapNotNull { repo ->
                repo.guide?.let { guide ->
                    GuideEntity(
                        fullName = repo.fullName,
                        source = guide.source,
                        title = guide.title,
                        oneLiner = guide.oneLiner,
                        body = guide.body,
                        writtenAtEpochMs = guide.writtenAtEpochMs,
                        createdAtEpochMs = now,
                        updatedAtEpochMs = now,
                    )
                }
            },
        )
        contentDao.upsertFeedItems(
            snapshot.repos.map { repo ->
                FeedItemEntity(
                    fullName = repo.fullName,
                    channelId = repo.channelId,
                    isFeatured = repo.isFeatured,
                    sortWeight = repo.sortWeight,
                    coverUrl = repo.coverUrl,
                    snapshotBatch = snapshot.batch,
                    createdAtEpochMs = now,
                    updatedAtEpochMs = now,
                )
            },
        )
        val byName = snapshot.repos.associateBy { it.fullName }
        snapshot.ranks.forEach { (kind, entries) ->
            val rankKind = RankKind.valueOf(kind)
            contentDao.upsertRankEntries(
                entries.mapIndexed { index, fullName ->
                    RankEntryEntity(
                        kind = kind,
                        position = index + 1,
                        fullName = fullName,
                        metricValue =
                            if (rankKind == RankKind.STAR_GROWTH) {
                                val growth = byName.getValue(fullName).growth
                                (
                                    growth?.delta7d ?: growth?.delta3d
                                        ?: growth?.delta1d ?: 0
                                ).toLong()
                            } else {
                                byName.getValue(fullName).starCount.toLong()
                            },
                        methodology = RankMethodology.of(rankKind),
                        computedAtEpochMs = snapshot.generatedAtEpochMs,
                        createdAtEpochMs = now,
                        updatedAtEpochMs = now,
                    )
                },
            )
        }
        return true
    }

    /** 发现流：channelId 为 null 时全部频道，精选与权重排序。 */
    fun observeFeed(channelId: String?): Flow<List<RepoCard>> {
        val feedFlow =
            if (channelId == null) {
                contentDao.observeAllFeed()
            } else {
                contentDao.observeFeed(channelId)
            }
        return feedFlow.map { items -> items.toCards() }
    }

    fun observeRank(kind: RankKind): Flow<List<RankRow>> =
        contentDao.observeRank(kind.name).map { entries ->
            val cards = entries.map { it.fullName }.toCardsByName()
            entries.mapNotNull { entry ->
                cards[entry.fullName]?.let { card ->
                    RankRow(
                        position = entry.position,
                        card = card,
                        metricValue = entry.metricValue,
                        methodology = entry.methodology,
                        computedAtEpochMs = entry.computedAtEpochMs,
                    )
                }
            }
        }

    /** 单仓导读（详情页）。人工导读优先于机器翻译。 */
    suspend fun guide(fullName: RepoFullName): Guide? {
        val rows = contentDao.guides(fullName.value)
        val row =
            rows.firstOrNull { it.source == GuideSource.HUMAN.name }
                ?: rows.firstOrNull()
                ?: return null
        return row.toGuide()
    }

    /** 同频道相关推荐，来自本地快照，不新增请求。 */
    suspend fun related(
        fullName: RepoFullName,
        limit: Int = 6,
    ): List<RepoCard> {
        val feed = contentDao.observeAllFeed().firstList()
        val channelId = feed.firstOrNull { it.fullName == fullName.value }?.channelId
        val candidates =
            feed
                .filter { it.fullName != fullName.value }
                .sortedWith(
                    compareByDescending<FeedItemEntity> { it.channelId == channelId }
                        .thenByDescending { it.sortWeight },
                ).take(limit)
        return candidates.toCards()
    }

    /** 本地搜索：在快照与缓存中按名称、导读、简介、语言匹配，零请求。 */
    suspend fun searchLocal(query: String): List<RepoCard> {
        val keyword = query.trim().lowercase()
        if (keyword.isBlank()) return emptyList()
        val feed = contentDao.observeAllFeed().firstList()
        val cards = feed.toCards()
        return cards.filter { card ->
            val summary = card.summary
            summary.fullName.value
                .lowercase()
                .contains(keyword) ||
                summary.description?.lowercase()?.contains(keyword) == true ||
                summary.language?.lowercase() == keyword ||
                card.guide?.title?.contains(query.trim()) == true ||
                card.guide?.oneLiner?.contains(query.trim()) == true
        }
    }

    private suspend fun List<FeedItemEntity>.toCards(): List<RepoCard> {
        if (isEmpty()) return emptyList()
        val names = map { it.fullName }
        val repos = cacheDao.repos(names).associateBy { it.fullName }
        val guides = contentDao.allGuides().associateBy { it.fullName }
        return mapNotNull { item ->
            val repo = repos[item.fullName] ?: return@mapNotNull null
            RepoCard(
                summary = repo.toDetail().summary,
                guide = guides[item.fullName]?.toGuide(),
                channelId = item.channelId,
                coverUrl = item.coverUrl,
                isFeatured = item.isFeatured,
            )
        }
    }

    private suspend fun List<String>.toCardsByName(): Map<String, RepoCard> {
        if (isEmpty()) return emptyMap()
        val repos = cacheDao.repos(this).associateBy { it.fullName }
        val guides = contentDao.allGuides().associateBy { it.fullName }
        val feed = contentDao.observeAllFeed().firstList().associateBy { it.fullName }
        return mapNotNull { name ->
            val repo = repos[name] ?: return@mapNotNull null
            name to
                RepoCard(
                    summary = repo.toDetail().summary,
                    guide = guides[name]?.toGuide(),
                    channelId = feed[name]?.channelId,
                    coverUrl = feed[name]?.coverUrl,
                    isFeatured = feed[name]?.isFeatured ?: false,
                )
        }.toMap()
    }
}

private suspend fun <T> Flow<List<T>>.firstList(): List<T> = first()

private suspend fun Flow<List<FeedItemEntity>>.firstOrNullBatch(): String? = firstList().firstOrNull()?.snapshotBatch

internal fun GuideEntity.toGuide(): Guide =
    Guide(
        fullName = RepoFullName(fullName),
        source =
            runCatching { GuideSource.valueOf(source) }
                .getOrDefault(GuideSource.HUMAN),
        title = title,
        oneLiner = oneLiner,
        body = body,
        writtenAtEpochMs = writtenAtEpochMs,
    )

internal fun SnapshotRepo.toCacheEntity(
    fetchedAt: Long,
    now: Long,
): RepoCacheEntity =
    RepoCacheEntity(
        fullName = fullName,
        ownerLogin = ownerLogin,
        ownerAvatarUrl = ownerAvatarUrl,
        description = description,
        language = language,
        starCount = starCount,
        forkCount = forkCount,
        licenseName = licenseName,
        topicsCsv = topics.joinToString(","),
        pushedAtEpochMs = pushedAtEpochMs,
        isArchived = isArchived,
        homepageUrl = homepageUrl,
        defaultBranch = defaultBranch,
        openIssueCount = openIssueCount,
        repoCreatedAtEpochMs = createdAtEpochMs,
        repoUpdatedAtEpochMs = pushedAtEpochMs,
        fetchedAtEpochMs = fetchedAt,
        etag = null,
        createdAtEpochMs = now,
        updatedAtEpochMs = now,
    )

/** 卡片组合：摘要加导读加封面，收藏页与搜索结果共用。 */
fun RepoSummary.toCard(
    guide: Guide? = null,
    channelId: String? = null,
    coverUrl: String? = null,
    isFeatured: Boolean = false,
): RepoCard =
    RepoCard(
        summary = this,
        guide = guide,
        channelId = channelId,
        coverUrl = coverUrl ?: "https://opengraph.githubassets.com/1/${fullName.value}",
        isFeatured = isFeatured,
    )
