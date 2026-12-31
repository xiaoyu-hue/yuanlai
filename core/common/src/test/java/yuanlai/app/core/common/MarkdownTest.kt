package yuanlai.app.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownTest {
    @Test
    fun parsesHeadingsParagraphsAndLists() {
        val blocks =
            parseMarkdown(
                """
                # 标题

                一段文字，含 **粗体**。

                - 第一项
                - 第二项

                1. 有序一
                2. 有序二
                """.trimIndent(),
            )
        assertEquals(MarkdownBlock.Heading(1, "标题"), blocks[0])
        assertTrue(blocks[1] is MarkdownBlock.Paragraph)
        val unordered = blocks[2] as MarkdownBlock.ListBlock
        assertEquals(listOf("第一项", "第二项"), unordered.items)
        assertEquals(false, unordered.ordered)
        val ordered = blocks[3] as MarkdownBlock.ListBlock
        assertEquals(true, ordered.ordered)
    }

    @Test
    fun parsesCodeBlockAndTable() {
        val blocks =
            parseMarkdown(
                """
                ```kotlin
                fun main() {}
                ```

                | 名称 | 说明 |
                | --- | --- |
                | 甲 | 一 |
                | 乙 | 二 |
                """.trimIndent(),
            )
        val code = blocks[0] as MarkdownBlock.CodeBlock
        assertEquals("kotlin", code.language)
        assertEquals("fun main() {}", code.code)
        val table = blocks[1] as MarkdownBlock.Table
        assertEquals(listOf("名称", "说明"), table.headers)
        assertEquals(2, table.rows.size)
    }

    @Test
    fun htmlIsDegradedNotExposed() {
        val blocks = parseMarkdown("<p align=\"center\">居中文字</p>")
        val paragraph = blocks.single() as MarkdownBlock.Paragraph
        assertEquals("居中文字", paragraph.text)
    }

    @Test
    fun imageParagraphBecomesImageBlock() {
        val blocks = parseMarkdown("![截图](docs/shot.png)")
        val image = blocks.single() as MarkdownBlock.Image
        assertEquals("截图", image.alt)
        assertEquals("docs/shot.png", image.url)
        assertEquals(
            "https://raw.githubusercontent.com/o/r/main/docs/shot.png",
            resolveMarkdownImageUrl(image.url, "o", "r", "main"),
        )
    }

    @Test
    fun tokenizesCommentStringKeywordNumber() {
        val tokens = tokenizeCodeLine("val x = \"hi\" // 注释 42")
        assertTrue(tokens.any { it.kind == CodeTokenKind.KEYWORD })
        assertTrue(tokens.any { it.kind == CodeTokenKind.STRING })
        assertTrue(tokens.any { it.kind == CodeTokenKind.COMMENT })
        val hashTokens = tokenizeCodeLine("# python 注释")
        assertEquals(CodeTokenKind.COMMENT, hashTokens.single().kind)
    }
}
