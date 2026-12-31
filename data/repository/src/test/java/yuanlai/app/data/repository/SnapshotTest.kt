package yuanlai.app.data.repository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import yuanlai.app.core.model.RankKind
import yuanlai.app.core.model.SourceEntry

class SnapshotTest {
    private val validSnapshot =
        """
        {
          "version": 1,
          "batch": "2026-12-27",
          "generatedAtEpochMs": 1766880000000,
          "channels": [{"id": "android", "name": "安卓应用"}],
          "repos": [{
            "fullName": "owner/repo",
            "ownerLogin": "owner",
            "description": "demo",
            "language": "Kotlin",
            "starCount": 1000,
            "forkCount": 10,
            "channelId": "android",
            "isFeatured": true,
            "sortWeight": 100,
            "coverUrl": "https://opengraph.githubassets.com/1/owner/repo",
            "guide": {
              "title": "示例",
              "oneLiner": "一句导读",
              "body": "## 是什么\n正文",
              "source": "HUMAN",
              "writtenAtEpochMs": 1766880000000
            }
          }],
          "ranks": {"TOTAL": ["owner/repo"], "RISING": [], "ACTIVE": ["owner/repo"]}
        }
        """.trimIndent()

    @Test
    fun parsesValidSnapshot() {
        val snapshot = parseSnapshot(validSnapshot)
        assertNotNull(snapshot)
        assertEquals(1, snapshot!!.repos.size)
        assertEquals(
            "示例",
            snapshot.repos
                .single()
                .guide
                ?.title,
        )
    }

    @Test
    fun rejectsBrokenSnapshot() {
        assertNull(parseSnapshot("不是 JSON"))
        assertNull(parseSnapshot(validSnapshot.replace("\"version\": 1", "\"version\": 2")))
        assertNull(
            parseSnapshot(
                validSnapshot.replace(
                    "\"TOTAL\": [\"owner/repo\"]",
                    "\"TOTAL\": [\"ghost/repo\"]",
                ),
            ),
        )
        assertNull(
            parseSnapshot(
                validSnapshot.replace("\"fullName\": \"owner/repo\"", "\"fullName\": \"bad\""),
            ),
        )
    }

    @Test
    fun growthFieldOptionalAndBackwardCompatible() {
        // 旧快照无 growth 字段：正常解析，growth 为空
        val old = parseSnapshot(validSnapshot)
        assertNotNull(old)
        assertNull(old!!.repos.single().growth)
        // 新快照带 growth 与 STAR_GROWTH 榜
        val withGrowth =
            validSnapshot
                .replace(
                    "\"guide\": {",
                    "\"growth\": {\"delta1d\": 10, \"delta3d\": 30, " +
                        "\"delta7d\": 70, \"dataInsufficient\": false}, " +
                        "\"guide\": {",
                ).replace(
                    "\"ACTIVE\": [\"owner/repo\"]",
                    "\"ACTIVE\": [\"owner/repo\"], " +
                        "\"STAR_GROWTH\": [\"owner/repo\"]",
                )
        val parsed = parseSnapshot(withGrowth)
        assertNotNull(parsed)
        assertEquals(
            70,
            parsed!!
                .repos
                .single()
                .growth
                ?.delta7d,
        )
        assertEquals(
            listOf("owner/repo"),
            parsed.ranks["STAR_GROWTH"],
        )
    }

    @Test
    fun rankMethodologyIsExplicit() {
        RankKind.entries.forEach { kind ->
            assertTrue(RankMethodology.of(kind).isNotBlank())
        }
    }

    @Test
    fun sourceEntriesRoundTrip() {
        val entries =
            listOf(
                SourceEntry("src", "src", true, 0),
                SourceEntry("Main.kt", "src/Main.kt", false, 2048),
            )
        assertEquals(entries, decodeSourceEntries(encodeSourceEntries(entries)))
        assertEquals(emptyList<SourceEntry>(), decodeSourceEntries(""))
    }

    @Test
    fun exportParseRejectsWrongVersion() {
        assertNull(parseExport("{}"))
        assertNull(parseExport("""{"version": 99, "exportedAtEpochMs": 0}"""))
        val parsed =
            parseExport(
                """{"version": 1, "exportedAtEpochMs": 0, "likes": ["a/b"]}""",
            )
        assertNotNull(parsed)
        assertEquals(listOf("a/b"), parsed!!.likes)
    }

    @Test
    fun releasesRoundTrip() {
        val releases =
            listOf(
                yuanlai.app.core.model.ReleaseInfo(
                    tagName = "v1.0.0",
                    name = "首版",
                    body = "说明",
                    publishedAtEpochMs = 1766880000000,
                    htmlUrl = "https://github.com/o/r/releases/v1.0.0",
                    isPrerelease = false,
                    assetNames = listOf("app.apk"),
                ),
            )
        assertEquals(releases, decodeReleases(encodeReleases(releases)))
        assertTrue(decodeReleases("坏数据").isEmpty())
    }
}
