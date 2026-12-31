package yuanlai.app.data.repository

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import yuanlai.app.core.database.CacheDao
import yuanlai.app.core.database.ExtraDao
import yuanlai.app.core.database.FavoriteEntity
import yuanlai.app.core.database.HistoryEntity
import yuanlai.app.core.database.LibraryDao
import yuanlai.app.core.database.LikeEntity
import yuanlai.app.core.database.NoteEntity
import yuanlai.app.core.database.SearchHistoryEntity
import yuanlai.app.core.model.Favorite
import yuanlai.app.core.model.HistoryEntry
import yuanlai.app.core.model.Note
import yuanlai.app.core.model.RepoFullName

/**
 * 个人资产仓库：收藏、喜欢、笔记、历史以本机数据库为单一数据源，
 * 读写不依赖网络。清理缓存只动接口缓存表，永不触碰个人资产。
 */
class LibraryRepository(
    private val libraryDao: LibraryDao,
    private val cacheDao: CacheDao,
    private val extraDao: ExtraDao? = null,
    private val nowEpochMs: () -> Long = System::currentTimeMillis,
) {
    fun observeFavorites(): Flow<List<Favorite>> =
        libraryDao.observeFavorites().map { rows ->
            rows.map {
                Favorite(
                    fullName = RepoFullName(it.fullName),
                    favoritedAtEpochMs = it.favoritedAtEpochMs,
                    groupName = it.groupName,
                    sortOrder = it.sortOrder,
                )
            }
        }

    fun observeIsFavorite(fullName: RepoFullName): Flow<Boolean> = libraryDao.observeIsFavorite(fullName.value)

    suspend fun setFavorite(
        fullName: RepoFullName,
        favorite: Boolean,
    ) {
        if (favorite) {
            val now = nowEpochMs()
            libraryDao.upsertFavorite(
                FavoriteEntity(
                    fullName = fullName.value,
                    favoritedAtEpochMs = now,
                    groupName = null,
                    sortOrder = 0,
                    createdAtEpochMs = now,
                    updatedAtEpochMs = now,
                ),
            )
        } else {
            libraryDao.deleteFavorite(fullName.value)
        }
    }

    fun observeIsLiked(fullName: RepoFullName): Flow<Boolean> = libraryDao.observeIsLiked(fullName.value)

    suspend fun setLiked(
        fullName: RepoFullName,
        liked: Boolean,
    ) {
        if (liked) {
            val now = nowEpochMs()
            libraryDao.upsertLike(
                LikeEntity(
                    fullName = fullName.value,
                    likedAtEpochMs = now,
                    createdAtEpochMs = now,
                    updatedAtEpochMs = now,
                ),
            )
        } else {
            libraryDao.deleteLike(fullName.value)
        }
    }

    fun observeNote(fullName: RepoFullName): Flow<Note?> =
        libraryDao.observeNote(fullName.value).map { row ->
            row?.let {
                Note(
                    fullName = RepoFullName(it.fullName),
                    body = it.body,
                    updatedAtEpochMs = it.updatedAtEpochMs,
                )
            }
        }

    suspend fun saveNote(
        fullName: RepoFullName,
        body: String,
    ) {
        if (body.isBlank()) {
            libraryDao.deleteNote(fullName.value)
            return
        }
        val now = nowEpochMs()
        libraryDao.upsertNote(
            NoteEntity(
                fullName = fullName.value,
                body = body,
                createdAtEpochMs = now,
                updatedAtEpochMs = now,
            ),
        )
    }

    fun observeHistory(): Flow<List<HistoryEntry>> =
        libraryDao.observeHistory().map { rows ->
            rows.map {
                HistoryEntry(
                    fullName = RepoFullName(it.fullName),
                    viewedAtEpochMs = it.viewedAtEpochMs,
                    viewCount = it.viewCount,
                )
            }
        }

    suspend fun recordView(
        fullName: RepoFullName,
        previousViewCount: Int = 0,
    ) {
        val now = nowEpochMs()
        libraryDao.upsertHistory(
            HistoryEntity(
                fullName = fullName.value,
                viewedAtEpochMs = now,
                viewCount = previousViewCount + 1,
                createdAtEpochMs = now,
                updatedAtEpochMs = now,
            ),
        )
        libraryDao.trimHistory()
    }

    suspend fun clearHistory() = libraryDao.clearHistory()

    fun observeLikes(): Flow<List<RepoFullName>> =
        libraryDao.observeLikes().map { rows ->
            rows.map { RepoFullName(it.fullName) }
        }

    fun observeNotes(): Flow<List<Note>> =
        libraryDao.observeNotes().map { rows ->
            rows.map {
                Note(
                    fullName = RepoFullName(it.fullName),
                    body = it.body,
                    updatedAtEpochMs = it.updatedAtEpochMs,
                )
            }
        }

    /** 记录浏览：次数在既有记录上递增。 */
    suspend fun recordView(fullName: RepoFullName) {
        val previous = libraryDao.historyEntry(fullName.value)?.viewCount ?: 0
        recordView(fullName, previous)
    }

    fun observeSearchHistory(): Flow<List<String>> =
        extraDao?.observeSearchHistory()?.map { rows -> rows.map { it.query } }
            ?: kotlinx.coroutines.flow.flowOf(emptyList())

    suspend fun recordSearch(query: String) {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return
        val now = nowEpochMs()
        extraDao?.upsertSearchHistory(
            SearchHistoryEntity(
                query = trimmed,
                searchedAtEpochMs = now,
                createdAtEpochMs = now,
                updatedAtEpochMs = now,
            ),
        )
    }

    suspend fun deleteSearchHistory(query: String) {
        extraDao?.deleteSearchHistory(query)
    }

    suspend fun clearSearchHistory() {
        extraDao?.clearSearchHistory()
    }

    /** 导出个人资产为 JSON 文本：收藏、喜欢、笔记、历史，含版本字段。 */
    suspend fun exportJson(): String {
        val data =
            ExportData(
                version = EXPORT_VERSION,
                exportedAtEpochMs = nowEpochMs(),
                favorites =
                    libraryDao.allFavorites().map {
                        ExportFavorite(it.fullName, it.favoritedAtEpochMs, it.groupName)
                    },
                likes = libraryDao.allLikes().map { it.fullName },
                notes =
                    libraryDao.allNotes().map {
                        ExportNote(it.fullName, it.body, it.updatedAtEpochMs)
                    },
                history =
                    libraryDao.allHistory().map {
                        ExportHistory(it.fullName, it.viewedAtEpochMs, it.viewCount)
                    },
            )
        return exportJsonCodec.encodeToString(data)
    }

    /**
     * 导入预览：解析并统计将新增的条数，不写库。
     * 损坏文件返回 null，现有数据不受影响。
     */
    suspend fun previewImport(text: String): ImportPreview? {
        val data = parseExport(text) ?: return null
        val existingFavorites =
            libraryDao.allFavorites().map { it.fullName }.toSet()
        val existingNotes = libraryDao.allNotes().map { it.fullName }.toSet()
        return ImportPreview(
            favorites = data.favorites.count { it.fullName !in existingFavorites },
            likes = data.likes.size,
            notes = data.notes.count { it.fullName !in existingNotes },
            history = data.history.size,
        )
    }

    /** 执行导入：合并写入，不删除现有资产。损坏文件返回 false。 */
    suspend fun importJson(text: String): Boolean {
        val data = parseExport(text) ?: return false
        val now = nowEpochMs()
        data.favorites.forEach { item ->
            if (RepoFullName.parseOrNull(item.fullName) != null) {
                libraryDao.upsertFavorite(
                    FavoriteEntity(
                        fullName = item.fullName,
                        favoritedAtEpochMs = item.favoritedAtEpochMs,
                        groupName = item.groupName,
                        sortOrder = 0,
                        createdAtEpochMs = now,
                        updatedAtEpochMs = now,
                    ),
                )
            }
        }
        data.likes.forEach { fullName ->
            if (RepoFullName.parseOrNull(fullName) != null) {
                libraryDao.upsertLike(
                    LikeEntity(
                        fullName = fullName,
                        likedAtEpochMs = now,
                        createdAtEpochMs = now,
                        updatedAtEpochMs = now,
                    ),
                )
            }
        }
        data.notes.forEach { item ->
            if (RepoFullName.parseOrNull(item.fullName) != null &&
                item.body.isNotBlank()
            ) {
                libraryDao.upsertNote(
                    NoteEntity(
                        fullName = item.fullName,
                        body = item.body,
                        createdAtEpochMs = now,
                        updatedAtEpochMs = item.updatedAtEpochMs,
                    ),
                )
            }
        }
        data.history.forEach { item ->
            if (RepoFullName.parseOrNull(item.fullName) != null) {
                libraryDao.upsertHistory(
                    HistoryEntity(
                        fullName = item.fullName,
                        viewedAtEpochMs = item.viewedAtEpochMs,
                        viewCount = item.viewCount,
                        createdAtEpochMs = now,
                        updatedAtEpochMs = now,
                    ),
                )
            }
        }
        libraryDao.trimHistory()
        return true
    }

    /** 清理接口缓存。个人资产表不在此列，清理后收藏笔记历史完好。 */
    suspend fun clearCache() {
        cacheDao.clearRepoCache()
        cacheDao.clearSearchCache()
        cacheDao.clearReadmeCache()
        cacheDao.clearSourceCache()
        extraDao?.clearReleaseCache()
    }
}

const val EXPORT_VERSION = 1

data class ImportPreview(
    val favorites: Int,
    val likes: Int,
    val notes: Int,
    val history: Int,
)

@Serializable
internal data class ExportFavorite(
    val fullName: String,
    val favoritedAtEpochMs: Long,
    val groupName: String? = null,
)

@Serializable
internal data class ExportNote(
    val fullName: String,
    val body: String,
    val updatedAtEpochMs: Long,
)

@Serializable
internal data class ExportHistory(
    val fullName: String,
    val viewedAtEpochMs: Long,
    val viewCount: Int,
)

@Serializable
internal data class ExportData(
    val version: Int,
    val exportedAtEpochMs: Long,
    val favorites: List<ExportFavorite> = emptyList(),
    val likes: List<String> = emptyList(),
    val notes: List<ExportNote> = emptyList(),
    val history: List<ExportHistory> = emptyList(),
)

private val exportJsonCodec =
    Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        prettyPrint = true
    }

internal fun parseExport(text: String): ExportData? {
    val data =
        runCatching { exportJsonCodec.decodeFromString<ExportData>(text) }
            .getOrNull() ?: return null
    if (data.version != EXPORT_VERSION) return null
    return data
}
