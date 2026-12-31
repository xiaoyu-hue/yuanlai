package yuanlai.app.data.repository

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import yuanlai.app.core.common.YuanlaiError
import yuanlai.app.core.model.Guide
import yuanlai.app.core.model.GuideSource
import yuanlai.app.core.model.RepoFullName
import yuanlai.app.core.network.mapTransportError
import java.time.Instant

/**
 * AI 导读客户端（W2-07）：后端地址可插拔配置，默认空表示未启用。
 * 生成、缓存、成本上限与模型密钥全部在后端，应用内无密钥、不直连模型。
 * 接口契约见 docs/09-PHASE2.md：GET {base}/v1/guides/{owner}/{repo}。
 * 未配置或失败时返回明确降级信号，界面回退人工导读或原文。
 */
sealed interface AiGuideResult {
    data class Available(
        val guide: Guide,
    ) : AiGuideResult

    /** 后端地址未配置：功能未启用，不发请求。 */
    data object NotConfigured : AiGuideResult

    /** 已配置但本次不可用（无此导读、后端错误、网络失败）：降级呈现。 */
    data class Unavailable(
        val error: YuanlaiError,
    ) : AiGuideResult
}

@Serializable
private data class AiGuideDto(
    val fullName: String? = null,
    val title: String? = null,
    val oneLiner: String? = null,
    val body: String? = null,
    /** 来源标注，后端必须返回；缺失时客户端拒绝呈现无来源导读。 */
    val source: String? = null,
    val generatedAt: String? = null,
    val generatedAtEpochMs: Long? = null,
)

private val aiGuideJson =
    Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

class AiGuideClient(
    private val preferences: Phase2Preferences,
    private val httpClient: OkHttpClient = OkHttpClient(),
) {
    suspend fun guide(fullName: RepoFullName): AiGuideResult {
        val baseUrl =
            preferences
                .config()
                .aiGuideBaseUrl
                .trim()
                .trimEnd('/')
        if (baseUrl.isEmpty()) return AiGuideResult.NotConfigured
        if (!baseUrl.startsWith("https://") && !baseUrl.startsWith("http://")) {
            return AiGuideResult.Unavailable(
                YuanlaiError.NotConfigured("AI 导读后端地址"),
            )
        }
        val url = "$baseUrl/v1/guides/${fullName.owner}/${fullName.name}"
        val request =
            Request
                .Builder()
                .url(url)
                .header("Accept", "application/json")
                .build()
        return try {
            withContext(Dispatchers.IO) {
                httpClient.newCall(request).execute().use { response ->
                    when {
                        response.code == 404 ->
                            AiGuideResult.Unavailable(YuanlaiError.NotFound())
                        !response.isSuccessful ->
                            AiGuideResult.Unavailable(
                                YuanlaiError.ServerError(response.code),
                            )
                        else -> {
                            val text = response.body?.string().orEmpty()
                            parseAiGuide(text, fullName)
                                ?.let { AiGuideResult.Available(it) }
                                ?: AiGuideResult.Unavailable(
                                    YuanlaiError.BadData(),
                                )
                        }
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AiGuideResult.Unavailable(mapTransportError(e))
        }
    }
}

/** 解析后端导读响应：字段不完整或无来源标注时拒绝，返回 null 触发降级。 */
internal fun parseAiGuide(
    text: String,
    requested: RepoFullName,
): Guide? {
    val dto =
        runCatching { aiGuideJson.decodeFromString<AiGuideDto>(text) }
            .getOrNull() ?: return null
    val title = dto.title?.takeIf { it.isNotBlank() } ?: return null
    val oneLiner = dto.oneLiner?.takeIf { it.isNotBlank() } ?: return null
    val body = dto.body?.takeIf { it.isNotBlank() } ?: return null
    if (dto.source.isNullOrBlank()) return null
    if (dto.fullName != null &&
        !dto.fullName.equals(requested.value, ignoreCase = true)
    ) {
        return null
    }
    val writtenAt =
        dto.generatedAtEpochMs
            ?: dto.generatedAt?.let {
                runCatching { Instant.parse(it).toEpochMilli() }.getOrNull()
            } ?: return null
    return Guide(
        fullName = requested,
        source = GuideSource.AI_GENERATED,
        title = title,
        oneLiner = oneLiner,
        body = body,
        writtenAtEpochMs = writtenAt,
    )
}
