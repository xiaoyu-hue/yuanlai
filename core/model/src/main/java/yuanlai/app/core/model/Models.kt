package yuanlai.app.core.model

// 领域模型：界面与数据层共同语言，不依赖 Android 框架、
// 网络响应模型与数据库实体。转换在数据层完成。

/** 仓库全名，形如 owner/repo，业务主键。 */
@JvmInline
value class RepoFullName(
    val value: String,
) {
    init {
        require(value.count { it == '/' } == 1 && value.none { it.isWhitespace() }) {
            "仓库全名格式不正确：$value"
        }
    }

    val owner: String get() = value.substringBefore('/')
    val name: String get() = value.substringAfter('/')

    companion object {
        fun parseOrNull(raw: String): RepoFullName? {
            val trimmed = raw.trim().removeSuffix(".git")
            val candidate =
                trimmed
                    .removePrefix("https://github.com/")
                    .removePrefix("http://github.com/")
                    .trim('/')
            return runCatching { RepoFullName(candidate) }.getOrNull()
        }
    }
}

data class RepoSummary(
    val fullName: RepoFullName,
    val ownerLogin: String,
    val ownerAvatarUrl: String?,
    val description: String?,
    val language: String?,
    val starCount: Int,
    val forkCount: Int,
    val licenseName: String?,
    val topics: List<String>,
    val pushedAtEpochMs: Long?,
    val isArchived: Boolean,
)

data class RepoDetail(
    val summary: RepoSummary,
    val homepageUrl: String?,
    val defaultBranch: String,
    val openIssueCount: Int,
    val createdAtEpochMs: Long?,
    val updatedAtEpochMs: Long?,
)

/** 导读来源，界面必须明示，禁止无来源导读进入呈现层。 */
enum class GuideSource {
    HUMAN,
    AI_GENERATED,
    MACHINE_TRANSLATION,
}

data class Guide(
    val fullName: RepoFullName,
    val source: GuideSource,
    val title: String,
    val oneLiner: String,
    val body: String,
    val writtenAtEpochMs: Long,
)

enum class RankKind {
    TOTAL,
    RISING,
    ACTIVE,
    STAR_GROWTH,
}

data class RankEntry(
    val kind: RankKind,
    val position: Int,
    val fullName: RepoFullName,
    val metricValue: Long,
    /** 统计口径说明，界面明示，禁止无口径榜单。 */
    val methodology: String,
    val computedAtEpochMs: Long,
)

data class FeedItem(
    val fullName: RepoFullName,
    val channelId: String,
    val isFeatured: Boolean,
    val sortWeight: Int,
    val coverUrl: String?,
    val snapshotBatch: String,
)

data class Favorite(
    val fullName: RepoFullName,
    val favoritedAtEpochMs: Long,
    val groupName: String?,
    val sortOrder: Int,
)

data class Note(
    val fullName: RepoFullName,
    val body: String,
    val updatedAtEpochMs: Long,
)

data class HistoryEntry(
    val fullName: RepoFullName,
    val viewedAtEpochMs: Long,
    val viewCount: Int,
)

/** 兴趣频道：一期六个频道，id 为快照与偏好存储的稳定键。 */
data class Channel(
    val id: String,
    val name: String,
)

object Channels {
    val ALL: List<Channel> =
        listOf(
            Channel("android", "安卓应用"),
            Channel("tools", "效率工具"),
            Channel("devtools", "开发工具"),
            Channel("selfhost", "自托管"),
            Channel("ai", "人工智能"),
            Channel("life", "生活娱乐"),
        )

    fun byId(id: String): Channel? = ALL.firstOrNull { it.id == id }
}

/** 发现流卡片：仓库摘要与中文导读的组合，导读可空（长尾项目）。 */
data class RepoCard(
    val summary: RepoSummary,
    val guide: Guide?,
    val channelId: String?,
    val coverUrl: String?,
    val isFeatured: Boolean,
)

/** 发布版本（详情页版本板块与更新检查共用）。 */
data class ReleaseInfo(
    val tagName: String,
    val name: String?,
    val body: String?,
    val publishedAtEpochMs: Long?,
    val htmlUrl: String?,
    val isPrerelease: Boolean,
    val assetNames: List<String>,
    /** 资产明细（二期 APK 直达）；旧缓存无此字段时为空列表。 */
    val assets: List<ReleaseAsset> = emptyList(),
)

/** 源码目录条目或文件。 */
data class SourceEntry(
    val name: String,
    val path: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
)

/** 作者主页信息。 */
data class AuthorInfo(
    val login: String,
    val name: String?,
    val avatarUrl: String?,
    val bio: String?,
    val publicRepoCount: Int,
    val followerCount: Int,
    val htmlUrl: String?,
)

/** 榜单行：名次、卡片与指标值，口径与数据时间随行携带。 */
data class RankRow(
    val position: Int,
    val card: RepoCard,
    val metricValue: Long,
    val methodology: String,
    val computedAtEpochMs: Long,
)

/** 发布资产：APK 直达识别与校验的输入，digest 形如 sha256:<hex>。 */
data class ReleaseAsset(
    val name: String,
    val sizeBytes: Long,
    val downloadUrl: String?,
    val digest: String?,
)

/** 已连接的 GitHub 账号（只读连接与写入授权共用同一身份）。 */
data class GitHubAccount(
    val login: String,
    val name: String?,
    val avatarUrl: String?,
    val htmlUrl: String?,
    /** 当前令牌实际授予的 scope 集合，界面据此判断是否需要升级授权。 */
    val scopes: Set<String>,
)

/** 关注动态条目：received_events 归一化结果，不携带原始事件载荷。 */
data class ActivityItem(
    val id: String,
    val actorLogin: String,
    val actorAvatarUrl: String?,
    /** 事件类型原文，如 WatchEvent、ReleaseEvent、PushEvent。 */
    val type: String,
    val repoFullName: RepoFullName?,
    /** 一句话大白话描述，界面直接呈现。 */
    val summary: String,
    val createdAtEpochMs: Long?,
)

/** GitHub 通知条目。角标只数未读且与用户相关事项，由数据层过滤口径决定。 */
data class GitHubNotification(
    val id: String,
    val reason: String,
    val isUnread: Boolean,
    val subjectTitle: String,
    val subjectType: String,
    val repoFullName: RepoFullName?,
    val updatedAtEpochMs: Long?,
)

/** 议题摘要。拉取请求在 GitHub 接口中与议题同列，isPullRequest 明示区分。 */
data class IssueSummary(
    val number: Int,
    val title: String,
    val state: String,
    val authorLogin: String,
    val commentCount: Int,
    val labels: List<String>,
    val isPullRequest: Boolean,
    val createdAtEpochMs: Long?,
    val updatedAtEpochMs: Long?,
    val htmlUrl: String?,
)

data class IssueComment(
    val id: Long,
    val authorLogin: String,
    val authorAvatarUrl: String?,
    val body: String,
    val createdAtEpochMs: Long?,
    val htmlUrl: String?,
)

/** 涨星差分：窗口数据不完整时对应增量为 null，dataInsufficient 明示。 */
data class StarGrowth(
    val delta1d: Int?,
    val delta3d: Int?,
    val delta7d: Int?,
    val dataInsufficient: Boolean,
)
