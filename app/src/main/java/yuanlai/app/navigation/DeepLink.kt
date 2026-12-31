package yuanlai.app.navigation

import yuanlai.app.core.model.RepoFullName

// GitHub 仓库深链解析（W2-08）：与搜索直达、剪贴板提示共用同一解析，
// 最终统一走 RepoFullName 校验。子路径（议题、发布、源码等）降级到仓库详情；
// 异常链接、保留路径与非 github.com 主机一律返回 null，安全降级不崩溃。

/** GitHub 站点保留路径首段，不是用户名，形如 github.com/settings/profile。 */
private val RESERVED_OWNERS =
    setOf(
        "about",
        "account",
        "actions",
        "apps",
        "blog",
        "codespaces",
        "collections",
        "contact",
        "copilot",
        "customer-stories",
        "dashboard",
        "enterprise",
        "events",
        "explore",
        "features",
        "gist",
        "gists",
        "issues",
        "join",
        "login",
        "logout",
        "marketplace",
        "new",
        "notifications",
        "orgs",
        "pricing",
        "pulls",
        "readme",
        "search",
        "security",
        "settings",
        "sponsors",
        "team",
        "topics",
        "trending",
        "users",
    )

private val OWNER_PATTERN = Regex("[A-Za-z0-9](?:[A-Za-z0-9-]{0,37}[A-Za-z0-9])?")
private val REPO_PATTERN = Regex("[A-Za-z0-9._-]{1,100}")

/**
 * 解析 github.com 仓库链接，接受带或不带协议头、www 子域、
 * 查询串与锚点、.git 后缀和任意子路径。非仓库链接返回 null。
 */
fun parseGitHubRepoLink(raw: String?): RepoFullName? {
    val text = raw?.trim()?.trim('<', '>', '"', '\'') ?: return null
    if (text.isEmpty() || text.any { it.isWhitespace() }) return null

    val withoutScheme =
        when {
            text.startsWith("https://", ignoreCase = true) ->
                text.substring("https://".length)
            text.startsWith("http://", ignoreCase = true) ->
                text.substring("http://".length)
            else -> text
        }
    val host = withoutScheme.substringBefore('/').lowercase()
    if (host != "github.com" && host != "www.github.com") return null

    val path =
        withoutScheme
            .substringAfter('/', missingDelimiterValue = "")
            .substringBefore('?')
            .substringBefore('#')
    val segments = path.split('/').filter { it.isNotEmpty() }
    if (segments.size < 2) return null

    val owner = segments[0]
    val repo = segments[1].removeSuffix(".git")
    if (owner.lowercase() in RESERVED_OWNERS) return null
    if (!OWNER_PATTERN.matches(owner)) return null
    if (!REPO_PATTERN.matches(repo) || repo == "." || repo == "..") {
        return null
    }
    return RepoFullName.parseOrNull("$owner/$repo")
}

/**
 * 从一段文本（如剪贴板内容）中提取第一个 GitHub 仓库链接。
 * 找不到或不是仓库链接时返回 null。
 */
fun extractGitHubRepoLink(text: String?): RepoFullName? {
    if (text.isNullOrBlank()) return null
    val tokens = text.split(Regex("\\s+"))
    for (token in tokens) {
        if (!token.contains("github.com", ignoreCase = true)) continue
        val cleaned =
            token.trim('<', '>', '(', ')', '[', ']', '"', '\'', ',', '。', '，')
        parseGitHubRepoLink(cleaned)?.let { return it }
    }
    return null
}
