package yuanlai.app.core.common

/**
 * README 与导读的 Markdown 子集解析。纯逻辑、无 Android 依赖，可单测。
 * 支持标题、段落、列表、引用、代码块、表格、分隔线、图片与行内样式；
 * HTML 混排做降级：去掉标签保留文本，禁止原样暴露标签。
 * 不使用 WebView 渲染（实施计划 P-01 回退口径）。
 */
sealed interface MarkdownBlock {
    data class Heading(
        val level: Int,
        val text: String,
    ) : MarkdownBlock

    data class Paragraph(
        val text: String,
    ) : MarkdownBlock

    data class ListBlock(
        val items: List<String>,
        val ordered: Boolean,
    ) : MarkdownBlock

    data class Quote(
        val text: String,
    ) : MarkdownBlock

    data class CodeBlock(
        val language: String?,
        val code: String,
    ) : MarkdownBlock

    data class Table(
        val headers: List<String>,
        val rows: List<List<String>>,
    ) : MarkdownBlock

    data class Image(
        val alt: String,
        val url: String,
    ) : MarkdownBlock

    data object Divider : MarkdownBlock
}

private val headingRegex = Regex("""^(#{1,6})\s+(.*)$""")
private val unorderedRegex = Regex("""^\s*[-*+]\s+(.*)$""")
private val orderedRegex = Regex("""^\s*\d+[.)]\s+(.*)$""")
private val imageRegex = Regex("""!\[([^\]]*)\]\(([^)\s]+)[^)]*\)""")
private val linkRegex = Regex("""\[([^\]]+)\]\(([^)\s]+)[^)]*\)""")
private val htmlTagRegex = Regex("""<[^>]+>""")
private val tableSeparatorRegex = Regex("""^\s*\|?[\s:|-]+\|?\s*$""")

/** 解析 Markdown 全文为块列表。超长文档由调用方截断后传入。 */
fun parseMarkdown(markdown: String): List<MarkdownBlock> {
    val lines = markdown.replace("\r\n", "\n").split("\n")
    val blocks = mutableListOf<MarkdownBlock>()
    var index = 0
    while (index < lines.size) {
        val line = lines[index]
        val trimmed = line.trim()
        when {
            trimmed.isBlank() -> index++
            trimmed.startsWith("```") -> {
                val language = trimmed.removePrefix("```").trim().ifBlank { null }
                val code = StringBuilder()
                index++
                while (index < lines.size && !lines[index].trim().startsWith("```")) {
                    code.appendLine(lines[index])
                    index++
                }
                index++
                blocks += MarkdownBlock.CodeBlock(language, code.toString().trimEnd('\n'))
            }
            headingRegex.matches(trimmed) -> {
                val match = headingRegex.matchEntire(trimmed)!!
                blocks +=
                    MarkdownBlock.Heading(
                        level = match.groupValues[1].length,
                        text = cleanInline(match.groupValues[2]),
                    )
                index++
            }
            trimmed == "---" || trimmed == "***" || trimmed == "___" -> {
                blocks += MarkdownBlock.Divider
                index++
            }
            trimmed.startsWith(">") -> {
                val quote = StringBuilder()
                while (index < lines.size && lines[index].trim().startsWith(">")) {
                    quote.append(lines[index].trim().removePrefix(">").trim()).append(' ')
                    index++
                }
                blocks += MarkdownBlock.Quote(cleanInline(quote.toString().trim()))
            }
            isTableStart(lines, index) -> {
                val headers = splitTableRow(lines[index])
                index += 2
                val rows = mutableListOf<List<String>>()
                while (index < lines.size &&
                    lines[index].contains('|') &&
                    lines[index].isNotBlank()
                ) {
                    rows += splitTableRow(lines[index])
                    index++
                }
                blocks += MarkdownBlock.Table(headers, rows)
            }
            unorderedRegex.matches(line) || orderedRegex.matches(line) -> {
                val ordered = orderedRegex.matches(line)
                val items = mutableListOf<String>()
                while (index < lines.size) {
                    val current = lines[index]
                    val match =
                        unorderedRegex.matchEntire(current)
                            ?: orderedRegex.matchEntire(current)
                            ?: break
                    items += cleanInline(match.groupValues[1])
                    index++
                }
                blocks += MarkdownBlock.ListBlock(items, ordered)
            }
            else -> {
                val paragraph = StringBuilder()
                while (index < lines.size) {
                    val current = lines[index]
                    val currentTrimmed = current.trim()
                    if (currentTrimmed.isBlank() ||
                        headingRegex.matches(currentTrimmed) ||
                        currentTrimmed.startsWith("```") ||
                        currentTrimmed.startsWith(">") ||
                        unorderedRegex.matches(current) ||
                        orderedRegex.matches(current) ||
                        isTableStart(lines, index)
                    ) {
                        break
                    }
                    paragraph.append(currentTrimmed).append(' ')
                    index++
                }
                val text = paragraph.toString().trim()
                val imageMatch = imageRegex.find(text)
                if (imageMatch != null &&
                    text.replace(imageMatch.value, "").trim().isBlank()
                ) {
                    blocks +=
                        MarkdownBlock.Image(
                            alt = imageMatch.groupValues[1],
                            url = imageMatch.groupValues[2],
                        )
                } else if (text.isNotBlank()) {
                    blocks += MarkdownBlock.Paragraph(cleanInline(text))
                }
            }
        }
    }
    return blocks
}

private fun isTableStart(
    lines: List<String>,
    index: Int,
): Boolean {
    if (index + 1 >= lines.size) return false
    val header = lines[index]
    val separator = lines[index + 1]
    return header.contains('|') &&
        tableSeparatorRegex.matches(separator) &&
        separator.contains('-')
}

private fun splitTableRow(line: String): List<String> =
    line
        .trim()
        .trim('|')
        .split('|')
        .map { cleanInline(it.trim()) }

/**
 * 行内清理：图片转 [图片：说明]，链接保留文字，HTML 标签去除，
 * 粗体斜体行内代码标记由界面层 AnnotatedString 处理，这里只清 HTML 与图片。
 */
fun cleanInline(text: String): String {
    var result = text
    result =
        imageRegex.replace(result) { match ->
            val alt = match.groupValues[1].ifBlank { "图片" }
            "[图片：$alt]"
        }
    result = htmlTagRegex.replace(result, "")
    return result.replace(Regex("""\s+"""), " ").trim()
}

/** 提取段落中的链接（文字到地址），界面层做可点击与目标识别。 */
fun extractLinks(text: String): List<Pair<String, String>> = linkRegex.findAll(text).map { it.groupValues[1] to it.groupValues[2] }.toList()

/** 相对图片地址补全为 raw 地址；绝对地址原样返回。 */
fun resolveMarkdownImageUrl(
    url: String,
    owner: String,
    repo: String,
    branch: String,
): String =
    when {
        url.startsWith("http://") || url.startsWith("https://") -> url
        url.startsWith("//") -> "https:$url"
        else -> {
            val path = url.removePrefix("./").removePrefix("/")
            "https://raw.githubusercontent.com/$owner/$repo/$branch/$path"
        }
    }

/** 代码高亮分词：注释、字符串、关键字三色区分（实施计划 T-025）。 */
enum class CodeTokenKind {
    PLAIN,
    COMMENT,
    STRING,
    KEYWORD,
    NUMBER,
}

data class CodeToken(
    val text: String,
    val kind: CodeTokenKind,
)

private val keywords =
    setOf(
        "fun",
        "val",
        "var",
        "class",
        "object",
        "interface",
        "if",
        "else",
        "when",
        "for",
        "while",
        "return",
        "import",
        "package",
        "public",
        "private",
        "protected",
        "static",
        "void",
        "int",
        "long",
        "boolean",
        "def",
        "from",
        "None",
        "True",
        "False",
        "function",
        "const",
        "let",
        "new",
        "this",
        "null",
        "true",
        "false",
        "fn",
        "mut",
        "impl",
        "struct",
        "enum",
        "match",
        "async",
        "await",
        "suspend",
        "data",
        "sealed",
        "override",
        "extends",
        "implements",
        "try",
        "catch",
        "throw",
        "throws",
        "final",
        "abstract",
        "type",
        "in",
        "is",
        "as",
    )

private val tokenRegex =
    Regex(
        """(//.*$|/\*.*?\*/)|("(?:\\.|[^"\\])*"|'(?:\\.|[^'\\])*')|(\b\d[\d_]*(?:\.\d+)?\b)|(\b[A-Za-z_][A-Za-z0-9_]*\b)""",
        RegexOption.MULTILINE,
    )

/** 单行代码分词。块注释跨行时按行内片段处理，足够阅读场景。 */
fun tokenizeCodeLine(line: String): List<CodeToken> {
    if (line.trimStart().startsWith("#")) {
        return listOf(CodeToken(line, CodeTokenKind.COMMENT))
    }
    val tokens = mutableListOf<CodeToken>()
    var cursor = 0
    for (match in tokenRegex.findAll(line)) {
        if (match.range.first > cursor) {
            tokens += CodeToken(line.substring(cursor, match.range.first), CodeTokenKind.PLAIN)
        }
        val kind =
            when {
                match.groupValues[1].isNotEmpty() -> CodeTokenKind.COMMENT
                match.groupValues[2].isNotEmpty() -> CodeTokenKind.STRING
                match.groupValues[3].isNotEmpty() -> CodeTokenKind.NUMBER
                match.value in keywords -> CodeTokenKind.KEYWORD
                else -> CodeTokenKind.PLAIN
            }
        tokens += CodeToken(match.value, kind)
        cursor = match.range.last + 1
    }
    if (cursor < line.length) {
        tokens += CodeToken(line.substring(cursor), CodeTokenKind.PLAIN)
    }
    return tokens.ifEmpty { listOf(CodeToken(line, CodeTokenKind.PLAIN)) }
}
