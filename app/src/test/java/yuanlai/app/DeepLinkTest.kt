package yuanlai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import yuanlai.app.core.model.RepoFullName
import yuanlai.app.navigation.extractGitHubRepoLink
import yuanlai.app.navigation.parseGitHubRepoLink

class DeepLinkTest {
    @Test
    fun plainRepoLink() {
        assertEquals(
            RepoFullName("owner/repo"),
            parseGitHubRepoLink("https://github.com/owner/repo"),
        )
        assertEquals(
            RepoFullName("owner/repo"),
            parseGitHubRepoLink("http://www.github.com/owner/repo/"),
        )
        assertEquals(
            RepoFullName("owner/repo"),
            parseGitHubRepoLink("github.com/owner/repo"),
        )
    }

    @Test
    fun subPathsDowngradeToRepoDetail() {
        val expected = RepoFullName("owner/repo")
        assertEquals(
            expected,
            parseGitHubRepoLink("https://github.com/owner/repo/issues/12"),
        )
        assertEquals(
            expected,
            parseGitHubRepoLink(
                "https://github.com/owner/repo/releases/tag/v1.0",
            ),
        )
        assertEquals(
            expected,
            parseGitHubRepoLink(
                "https://github.com/owner/repo/tree/main/app/src",
            ),
        )
        assertEquals(
            expected,
            parseGitHubRepoLink(
                "https://github.com/owner/repo?tab=readme#install",
            ),
        )
        assertEquals(
            expected,
            parseGitHubRepoLink("https://github.com/owner/repo.git"),
        )
    }

    @Test
    fun reservedAndIncompletePathsRejected() {
        assertNull(parseGitHubRepoLink("https://github.com/settings/profile"))
        assertNull(parseGitHubRepoLink("https://github.com/orgs/some-org"))
        assertNull(parseGitHubRepoLink("https://github.com/topics/android"))
        assertNull(parseGitHubRepoLink("https://github.com/owner"))
        assertNull(parseGitHubRepoLink("https://github.com/"))
        assertNull(parseGitHubRepoLink("https://github.com"))
    }

    @Test
    fun foreignAndMalformedLinksRejected() {
        assertNull(parseGitHubRepoLink("https://example.com/owner/repo"))
        assertNull(
            parseGitHubRepoLink("https://github.com.evil.com/owner/repo"),
        )
        assertNull(parseGitHubRepoLink("https://evilgithub.com/owner/repo"))
        assertNull(parseGitHubRepoLink("owner/repo"))
        assertNull(parseGitHubRepoLink(""))
        assertNull(parseGitHubRepoLink(null))
        assertNull(parseGitHubRepoLink("https://github.com/-bad/repo"))
        assertNull(parseGitHubRepoLink("https://github.com/owner/re po"))
        assertNull(parseGitHubRepoLink("not a link at all"))
    }

    @Test
    fun extractFromClipboardText() {
        assertEquals(
            RepoFullName("owner/repo"),
            extractGitHubRepoLink(
                "看看这个项目 https://github.com/owner/repo/issues/3 很有用",
            ),
        )
        assertNull(extractGitHubRepoLink("没有链接的一段话"))
        assertNull(
            extractGitHubRepoLink("https://github.com/settings/profile"),
        )
        assertNull(extractGitHubRepoLink(null))
    }
}
