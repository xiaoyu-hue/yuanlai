package yuanlai.app.ui.components

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import yuanlai.app.core.common.formatCount
import yuanlai.app.core.common.formatRelativeTime
import yuanlai.app.core.designsystem.YuanlaiIconSize
import yuanlai.app.core.designsystem.YuanlaiShapes
import yuanlai.app.core.designsystem.YuanlaiSpacing
import yuanlai.app.core.designsystem.components.InfoTag
import yuanlai.app.core.designsystem.icon.YuanlaiIcons
import yuanlai.app.core.model.Channels
import yuanlai.app.core.model.RepoCard
import yuanlai.app.preferences.ImageQuality

/**
 * 发现流卡片五层结构：封面、中文标题、一句导读、元数据行、频道标签。
 * 无导读的长尾项目显示原始简介，不出现空白。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun RepoCardItem(
    card: RepoCard,
    imageQuality: ImageQuality,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
) {
    val summary = card.summary
    val title = card.guide?.title ?: summary.fullName.name
    val oneLiner =
        card.guide?.oneLiner
            ?: summary.description
            ?: "暂无简介，点开看看这个项目。"
    Surface(
        shape = YuanlaiShapes.l,
        color = MaterialTheme.colorScheme.surface,
        border =
            androidx.compose.foundation.BorderStroke(
                1.dp,
                MaterialTheme.colorScheme.outlineVariant,
            ),
        modifier =
            modifier
                .combinedClickable(onClick = onClick, onLongClick = onLongClick)
                .semantics {
                    contentDescription =
                        "$title，$oneLiner，Star ${summary.starCount}"
                },
    ) {
        Column(Modifier.padding(YuanlaiSpacing.cardPadding)) {
            CoverImage(
                coverUrl = card.coverUrl,
                imageQuality = imageQuality,
                contentDescription = "$title 封面",
            )
            Spacer(Modifier.height(YuanlaiSpacing.m))
            Text(
                title,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(YuanlaiSpacing.xs))
            Text(
                oneLiner,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(YuanlaiSpacing.s))
            Row(
                horizontalArrangement = Arrangement.spacedBy(YuanlaiSpacing.m),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(YuanlaiSpacing.xs),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        YuanlaiIcons.Star,
                        contentDescription = null,
                        modifier = Modifier.size(YuanlaiIconSize.inline),
                        tint = MaterialTheme.colorScheme.tertiary,
                    )
                    Text(
                        formatCount(summary.starCount),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                summary.language?.let { language ->
                    Text(
                        language,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
                summary.pushedAtEpochMs?.let { pushedAt ->
                    Text(
                        formatRelativeTime(pushedAt, System.currentTimeMillis()),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
            val channelName = card.channelId?.let { Channels.byId(it)?.name }
            if (channelName != null || card.isFeatured) {
                Spacer(Modifier.height(YuanlaiSpacing.s))
                Row(horizontalArrangement = Arrangement.spacedBy(YuanlaiSpacing.xs)) {
                    if (card.isFeatured) {
                        InfoTag(text = "精选", emphasized = true)
                    }
                    channelName?.let { InfoTag(text = it) }
                }
            }
        }
    }
}

@Composable
fun CoverImage(
    coverUrl: String?,
    imageQuality: ImageQuality,
    contentDescription: String?,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(YuanlaiShapes.m)
                .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        if (coverUrl != null && imageQuality == ImageQuality.HIGH) {
            AsyncImage(
                model = coverUrl,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize(),
            )
        } else {
            Icon(
                YuanlaiIcons.Star,
                contentDescription = null,
                modifier = Modifier.size(YuanlaiIconSize.emptyAux),
                tint = MaterialTheme.colorScheme.tertiary,
            )
        }
    }
}

/** 系统分享：项目名、导读摘要与来源链接。 */
fun shareRepo(
    context: Context,
    card: RepoCard,
) {
    val summary = card.summary
    val title = card.guide?.title ?: summary.fullName.value
    val oneLiner = card.guide?.oneLiner ?: summary.description.orEmpty()
    val text =
        buildString {
            append(title)
            append("（")
            append(summary.fullName.value)
            append("）\n")
            if (oneLiner.isNotBlank()) append(oneLiner).append('\n')
            append("https://github.com/")
            append(summary.fullName.value)
            append("\n—— 经源来分享，项目内容归原作者所有")
        }
    val intent =
        Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_TEXT, text)
        }
    context.startActivity(Intent.createChooser(intent, "分享项目"))
}

/** 外部链接打开：调用方先明示目标，失败静默（无浏览器时不崩溃）。 */
fun openExternalUrl(
    context: Context,
    url: String,
) {
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    }
}
