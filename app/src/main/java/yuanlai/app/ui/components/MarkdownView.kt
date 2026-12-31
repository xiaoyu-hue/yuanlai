package yuanlai.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import yuanlai.app.core.common.CodeTokenKind
import yuanlai.app.core.common.MarkdownBlock
import yuanlai.app.core.common.parseMarkdown
import yuanlai.app.core.common.resolveMarkdownImageUrl
import yuanlai.app.core.common.tokenizeCodeLine
import yuanlai.app.core.designsystem.YuanlaiShapes
import yuanlai.app.core.designsystem.YuanlaiSpacing
import yuanlai.app.preferences.ImageQuality

/**
 * Markdown 原生渲染（Compose）：标题、段落、列表、引用、代码块、表格、图片。
 * 行内粗体、斜体、行内代码与链接用 AnnotatedString 呈现；链接点击打开外部浏览器。
 */
@Composable
fun MarkdownView(
    markdown: String,
    owner: String,
    repo: String,
    branch: String,
    imageQuality: ImageQuality,
    modifier: Modifier = Modifier,
) {
    val blocks = remember(markdown) { parseMarkdown(markdown) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(YuanlaiSpacing.m)) {
        blocks.forEach { block ->
            MarkdownBlockView(block, owner, repo, branch, imageQuality)
        }
    }
}

@Composable
private fun MarkdownBlockView(
    block: MarkdownBlock,
    owner: String,
    repo: String,
    branch: String,
    imageQuality: ImageQuality,
) {
    when (block) {
        is MarkdownBlock.Heading ->
            Text(
                inlineAnnotated(block.text),
                style =
                    when (block.level) {
                        1 -> MaterialTheme.typography.titleLarge
                        2 -> MaterialTheme.typography.titleMedium
                        else -> MaterialTheme.typography.titleSmall
                    },
            )
        is MarkdownBlock.Paragraph ->
            LinkedText(block.text)
        is MarkdownBlock.ListBlock ->
            Column(verticalArrangement = Arrangement.spacedBy(YuanlaiSpacing.xs)) {
                block.items.forEachIndexed { index, item ->
                    Row {
                        Text(
                            if (block.ordered) "${index + 1}. " else "• ",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        LinkedText(item, Modifier.weight(1f))
                    }
                }
            }
        is MarkdownBlock.Quote ->
            Row {
                Box(
                    Modifier
                        .width(3.dp)
                        .height(YuanlaiSpacing.xl)
                        .background(MaterialTheme.colorScheme.tertiary),
                )
                Spacer(Modifier.width(YuanlaiSpacing.m))
                Text(
                    inlineAnnotated(block.text),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontStyle = FontStyle.Italic,
                )
            }
        is MarkdownBlock.CodeBlock ->
            CodeBlockView(block.code)
        is MarkdownBlock.Table ->
            TableView(block)
        is MarkdownBlock.Image -> {
            val url = resolveMarkdownImageUrl(block.url, owner, repo, branch)
            if (imageQuality == ImageQuality.HIGH) {
                AsyncImage(
                    model = url,
                    contentDescription = block.alt.ifBlank { "项目图片" },
                    contentScale = ContentScale.FillWidth,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .clip(YuanlaiShapes.m),
                )
            } else {
                Text(
                    "[图片：${block.alt.ifBlank { "项目图片" }}，省流量模式未加载]",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        MarkdownBlock.Divider ->
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

@Composable
private fun TableView(block: MarkdownBlock.Table) {
    Column(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(YuanlaiSpacing.page)) {
            block.headers.forEach { header ->
                Text(
                    inlineAnnotated(header),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.width(120.dp),
                )
            }
        }
        Spacer(Modifier.height(YuanlaiSpacing.xs))
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        block.rows.forEach { row ->
            Spacer(Modifier.height(YuanlaiSpacing.xs))
            Row(horizontalArrangement = Arrangement.spacedBy(YuanlaiSpacing.page)) {
                row.forEach { cell ->
                    Text(
                        inlineAnnotated(cell),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.width(120.dp),
                    )
                }
            }
        }
    }
}

/** 代码块：等宽字体、三色高亮、横向滚动。 */
@Composable
fun CodeBlockView(
    code: String,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier
            .fillMaxWidth()
            .clip(YuanlaiShapes.m)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .horizontalScroll(rememberScrollState())
            .padding(YuanlaiSpacing.m),
    ) {
        Text(
            codeAnnotated(code),
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace,
        )
    }
}

@Composable
private fun codeAnnotated(code: String): AnnotatedString {
    val comment = MaterialTheme.colorScheme.onSurfaceVariant
    val string = MaterialTheme.colorScheme.tertiary
    val keyword = MaterialTheme.colorScheme.primary
    val number = MaterialTheme.colorScheme.secondary
    return remember(code, comment, string, keyword, number) {
        buildAnnotatedString {
            code.lines().forEachIndexed { index, line ->
                if (index > 0) append('\n')
                tokenizeCodeLine(line).forEach { token ->
                    val color: Color? =
                        when (token.kind) {
                            CodeTokenKind.COMMENT -> comment
                            CodeTokenKind.STRING -> string
                            CodeTokenKind.KEYWORD -> keyword
                            CodeTokenKind.NUMBER -> number
                            CodeTokenKind.PLAIN -> null
                        }
                    if (color == null) {
                        append(token.text)
                    } else {
                        withStyle(SpanStyle(color = color)) { append(token.text) }
                    }
                }
            }
        }
    }
}

@Composable
private fun LinkedText(
    text: String,
    modifier: Modifier = Modifier,
) {
    val linkColor = MaterialTheme.colorScheme.primary
    val annotated =
        remember(text, linkColor) { inlineAnnotated(text, linkColor) }
    Text(
        text = annotated,
        style = MaterialTheme.typography.bodyMedium,
        modifier = modifier,
    )
}

private val inlineRegex =
    Regex(
        """(\*\*[^*]+\*\*|__[^_]+__|\*[^*]+\*|_[^_]+_|`[^`]+`|\[[^\]]+\]\([^)\s]+[^)]*\))""",
    )

/** 行内样式：粗体、斜体、行内代码、链接（带 URL 标注）。 */
fun inlineAnnotated(
    text: String,
    linkColor: Color = Color.Unspecified,
): AnnotatedString =
    buildAnnotatedString {
        var cursor = 0
        for (match in inlineRegex.findAll(text)) {
            if (match.range.first > cursor) {
                append(text.substring(cursor, match.range.first))
            }
            val token = match.value
            when {
                token.startsWith("**") || token.startsWith("__") ->
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                        append(token.drop(2).dropLast(2))
                    }
                token.startsWith("`") ->
                    withStyle(
                        SpanStyle(
                            fontFamily = FontFamily.Monospace,
                            background = Color(0x1F808080),
                        ),
                    ) {
                        append(token.drop(1).dropLast(1))
                    }
                token.startsWith("[") -> {
                    val label = token.substringAfter('[').substringBefore(']')
                    val url =
                        token
                            .substringAfter('(')
                            .substringBefore(')')
                            .substringBefore(' ')
                    withLink(
                        androidx.compose.ui.text.LinkAnnotation.Url(
                            url,
                            androidx.compose.ui.text.TextLinkStyles(
                                style =
                                    SpanStyle(
                                        color = linkColor,
                                        textDecoration = TextDecoration.Underline,
                                    ),
                            ),
                        ),
                    ) {
                        append(label)
                    }
                }
                else ->
                    withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                        append(token.drop(1).dropLast(1))
                    }
            }
            cursor = match.range.last + 1
        }
        if (cursor < text.length) append(text.substring(cursor))
    }
