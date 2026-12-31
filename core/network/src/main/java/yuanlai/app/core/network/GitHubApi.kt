package yuanlai.app.core.network

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.Field
import retrofit2.http.FormUrlEncoded
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query

/**
 * GitHub REST 接口定义。请求与响应模型只在本模块内可见，
 * 转换到领域模型在数据层完成，禁止网络模型穿透到界面层。
 * 二期增加设备授权登录、Star 同步、关注动态、通知与议题接口；
 * 写入接口调用前由数据层校验 scope，未授权不发请求。
 */
interface GitHubApi {
    @GET("repos/{owner}/{repo}")
    suspend fun repo(
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Header("If-None-Match") etag: String? = null,
    ): Response<RepoDto>

    @GET("search/repositories")
    suspend fun searchRepos(
        @Query("q") query: String,
        @Query("sort") sort: String? = null,
        @Query("order") order: String? = null,
        @Query("per_page") perPage: Int = 30,
        @Query("page") page: Int = 1,
    ): Response<SearchResponseDto>

    @GET("repos/{owner}/{repo}/readme")
    suspend fun readme(
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Query("ref") ref: String? = null,
        @Header("If-None-Match") etag: String? = null,
    ): Response<ContentDto>

    @GET("repos/{owner}/{repo}/contents/{path}")
    suspend fun contents(
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Path(value = "path", encoded = true) path: String,
        @Query("ref") ref: String? = null,
        @Header("If-None-Match") etag: String? = null,
    ): Response<List<ContentItemDto>>

    /** 单个文件内容（源码浏览）。目录用 contents，文件用本接口。 */
    @GET("repos/{owner}/{repo}/contents/{path}")
    suspend fun fileContent(
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Path(value = "path", encoded = true) path: String,
        @Query("ref") ref: String? = null,
        @Header("If-None-Match") etag: String? = null,
    ): Response<ContentDto>

    @GET("repos/{owner}/{repo}/releases")
    suspend fun releases(
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Query("per_page") perPage: Int = 10,
    ): Response<List<ReleaseDto>>

    @GET("users/{login}")
    suspend fun user(
        @Path("login") login: String,
    ): Response<UserDto>

    @GET("users/{login}/repos")
    suspend fun userRepos(
        @Path("login") login: String,
        @Query("sort") sort: String = "updated",
        @Query("per_page") perPage: Int = 30,
    ): Response<List<RepoDto>>
    // ---------- 二期：账号与同步 ----------

    /** 设备授权第一步：申请设备码与用户码。github.com 域名，不带令牌、无密钥。 */
    @FormUrlEncoded
    @POST("https://github.com/login/device/code")
    suspend fun deviceCode(
        @Field("client_id") clientId: String,
        @Field("scope") scope: String,
    ): Response<DeviceCodeDto>

    /** 设备授权轮询与 refresh_token 续期共用令牌端点。 */
    @FormUrlEncoded
    @POST("https://github.com/login/oauth/access_token")
    suspend fun accessToken(
        @Field("client_id") clientId: String,
        @Field("device_code") deviceCode: String? = null,
        @Field("grant_type") grantType: String,
        @Field("refresh_token") refreshToken: String? = null,
    ): Response<AccessTokenDto>

    @GET("user")
    suspend fun currentUser(): Response<UserDto>

    @GET("user/starred")
    suspend fun starred(
        @Query("per_page") perPage: Int = 100,
        @Query("page") page: Int = 1,
    ): Response<List<RepoDto>>

    /** 查单个仓库是否已 Star：204 已 Star，404 未 Star。详情页状态用，避免拉全量列表。 */
    @GET("user/starred/{owner}/{repo}")
    suspend fun checkStarred(
        @Path("owner") owner: String,
        @Path("repo") repo: String,
    ): Response<Unit>

    /** 加 Star：204 成功。需要 public_repo 写入 scope。 */
    @PUT("user/starred/{owner}/{repo}")
    suspend fun star(
        @Path("owner") owner: String,
        @Path("repo") repo: String,
    ): Response<Unit>

    /** 取消 Star：204 成功。只动 GitHub 侧，不删本机收藏。 */
    @DELETE("user/starred/{owner}/{repo}")
    suspend fun unstar(
        @Path("owner") owner: String,
        @Path("repo") repo: String,
    ): Response<Unit>

    @GET("user/following")
    suspend fun following(
        @Query("per_page") perPage: Int = 100,
        @Query("page") page: Int = 1,
    ): Response<List<UserDto>>

    @GET("users/{login}/received_events")
    suspend fun receivedEvents(
        @Path("login") login: String,
        @Query("per_page") perPage: Int = 30,
        @Query("page") page: Int = 1,
    ): Response<List<EventDto>>

    @GET("notifications")
    suspend fun notifications(
        @Query("all") all: Boolean = false,
        @Query("per_page") perPage: Int = 50,
        @Query("page") page: Int = 1,
    ): Response<List<NotificationDto>>

    /** 标记单条通知已读：205 成功。 */
    @PATCH("notifications/threads/{id}")
    suspend fun markNotificationRead(
        @Path("id") id: String,
    ): Response<Unit>

    @GET("repos/{owner}/{repo}/issues")
    suspend fun issues(
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Query("state") state: String = "open",
        @Query("per_page") perPage: Int = 30,
        @Query("page") page: Int = 1,
    ): Response<List<IssueDto>>

    @GET("repos/{owner}/{repo}/issues/{number}/comments")
    suspend fun issueComments(
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Path("number") number: Int,
        @Query("per_page") perPage: Int = 50,
        @Query("page") page: Int = 1,
    ): Response<List<IssueCommentDto>>

    /** 回复议题：201 成功。需要 public_repo 写入 scope。 */
    @POST("repos/{owner}/{repo}/issues/{number}/comments")
    suspend fun createIssueComment(
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Path("number") number: Int,
        @Body body: CreateCommentDto,
    ): Response<IssueCommentDto>
}

@Serializable
data class OwnerDto(
    val login: String,
    @SerialName("avatar_url") val avatarUrl: String? = null,
)

@Serializable
data class LicenseDto(
    val name: String? = null,
    @SerialName("spdx_id") val spdxId: String? = null,
)

@Serializable
data class RepoDto(
    @SerialName("full_name") val fullName: String,
    val owner: OwnerDto,
    val description: String? = null,
    val language: String? = null,
    @SerialName("stargazers_count") val starCount: Int = 0,
    @SerialName("forks_count") val forkCount: Int = 0,
    val license: LicenseDto? = null,
    val topics: List<String> = emptyList(),
    @SerialName("pushed_at") val pushedAt: String? = null,
    val archived: Boolean = false,
    val homepage: String? = null,
    @SerialName("default_branch") val defaultBranch: String = "main",
    @SerialName("open_issues_count") val openIssueCount: Int = 0,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
)

@Serializable
data class SearchResponseDto(
    @SerialName("total_count") val totalCount: Int = 0,
    val items: List<RepoDto> = emptyList(),
)

@Serializable
data class ContentDto(
    val name: String = "",
    val path: String = "",
    val type: String = "file",
    /** base64 编码正文，解码在数据层完成并做大小上限检查。 */
    val content: String? = null,
    val encoding: String? = null,
    val size: Long = 0,
)

@Serializable
data class ContentItemDto(
    val name: String,
    val path: String,
    /** dir 或 file。 */
    val type: String,
    val size: Long = 0,
)

@Serializable
data class ReleaseAssetDto(
    val name: String = "",
    val size: Long = 0,
    @SerialName("browser_download_url") val downloadUrl: String? = null,
    val digest: String? = null,
)

@Serializable
data class ReleaseDto(
    @SerialName("tag_name") val tagName: String = "",
    val name: String? = null,
    val body: String? = null,
    @SerialName("published_at") val publishedAt: String? = null,
    @SerialName("html_url") val htmlUrl: String? = null,
    val prerelease: Boolean = false,
    val assets: List<ReleaseAssetDto> = emptyList(),
)

@Serializable
data class UserDto(
    val login: String,
    val name: String? = null,
    @SerialName("avatar_url") val avatarUrl: String? = null,
    val bio: String? = null,
    @SerialName("public_repos") val publicRepos: Int = 0,
    val followers: Int = 0,
    @SerialName("html_url") val htmlUrl: String? = null,
)

@Serializable
data class DeviceCodeDto(
    @SerialName("device_code") val deviceCode: String? = null,
    @SerialName("user_code") val userCode: String? = null,
    @SerialName("verification_uri") val verificationUri: String? = null,
    @SerialName("expires_in") val expiresInSeconds: Long = 900,
    val interval: Long = 5,
    val error: String? = null,
    @SerialName("error_description") val errorDescription: String? = null,
)

/**
 * 令牌端点响应。轮询未完成时 GitHub 以 200 返回 error 字段
 * （authorization_pending / slow_down / expired_token / access_denied）。
 * expires_in 与 refresh_token 仅在 OAuth App 开启令牌过期时出现。
 */
@Serializable
data class AccessTokenDto(
    @SerialName("access_token") val accessToken: String? = null,
    @SerialName("token_type") val tokenType: String? = null,
    val scope: String? = null,
    @SerialName("expires_in") val expiresInSeconds: Long? = null,
    @SerialName("refresh_token") val refreshToken: String? = null,
    @SerialName("refresh_token_expires_in") val refreshTokenExpiresInSeconds: Long? = null,
    val error: String? = null,
    @SerialName("error_description") val errorDescription: String? = null,
)

@Serializable
data class EventRepoDto(
    val name: String? = null,
)

@Serializable
data class EventPayloadDto(
    val action: String? = null,
    val ref: String? = null,
    @SerialName("ref_type") val refType: String? = null,
    val release: ReleaseDto? = null,
    val issue: IssueDto? = null,
    val size: Int? = null,
)

@Serializable
data class EventDto(
    val id: String = "",
    val type: String = "",
    val actor: OwnerDto? = null,
    val repo: EventRepoDto? = null,
    val payload: EventPayloadDto? = null,
    @SerialName("created_at") val createdAt: String? = null,
)

@Serializable
data class NotificationSubjectDto(
    val title: String = "",
    val type: String = "",
    val url: String? = null,
)

@Serializable
data class NotificationDto(
    val id: String = "",
    val reason: String = "",
    val unread: Boolean = false,
    @SerialName("updated_at") val updatedAt: String? = null,
    val subject: NotificationSubjectDto = NotificationSubjectDto(),
    val repository: RepoDto? = null,
)

@Serializable
data class LabelDto(
    val name: String = "",
)

@Serializable
data class PullRequestRefDto(
    val url: String? = null,
)

@Serializable
data class IssueDto(
    val number: Int = 0,
    val title: String = "",
    val state: String = "open",
    val user: OwnerDto? = null,
    val comments: Int = 0,
    val labels: List<LabelDto> = emptyList(),
    @SerialName("pull_request") val pullRequest: PullRequestRefDto? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
    @SerialName("html_url") val htmlUrl: String? = null,
)

@Serializable
data class IssueCommentDto(
    val id: Long = 0,
    val user: OwnerDto? = null,
    val body: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("html_url") val htmlUrl: String? = null,
)

@Serializable
data class CreateCommentDto(
    val body: String,
)
