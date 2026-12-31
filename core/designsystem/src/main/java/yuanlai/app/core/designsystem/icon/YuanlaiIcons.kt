package yuanlai.app.core.designsystem.icon

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * 自有矢量图标集（描边风格，24dp 视口，1.8 描边）。
 * 全应用只用这一套图标，不混用第二套；选中态由填充形态加颜色双重区分。
 */
object YuanlaiIcons {
    private fun icon(
        name: String,
        filled: Boolean = false,
        block: PathBuilder.() -> Unit,
    ): ImageVector =
        ImageVector
            .Builder(
                name = name,
                defaultWidth = 24.dp,
                defaultHeight = 24.dp,
                viewportWidth = 24f,
                viewportHeight = 24f,
            ).apply {
                if (filled) {
                    path(fill = SolidColor(Color.Black), pathFillType = PathFillType.EvenOdd) { block() }
                } else {
                    path(
                        fill = null,
                        stroke = SolidColor(Color.Black),
                        strokeLineWidth = 1.8f,
                        strokeLineCap = StrokeCap.Round,
                        strokeLineJoin = StrokeJoin.Round,
                    ) { block() }
                }
            }.build()

    /** 发现：罗盘。 */
    val Discover: ImageVector =
        icon("discover") {
            moveTo(12f, 3f)
            arcTo(9f, 9f, 0f, false, true, 12f, 21f)
            arcTo(9f, 9f, 0f, false, true, 12f, 3f)
            moveTo(15.5f, 8.5f)
            lineTo(13.2f, 13.2f)
            lineTo(8.5f, 15.5f)
            lineTo(10.8f, 10.8f)
            close()
        }

    val DiscoverFilled: ImageVector =
        icon("discover_filled", filled = true) {
            moveTo(12f, 2.5f)
            arcTo(9.5f, 9.5f, 0f, false, true, 12f, 21.5f)
            arcTo(9.5f, 9.5f, 0f, false, true, 12f, 2.5f)
            moveTo(15.5f, 8.5f)
            lineTo(13.2f, 13.2f)
            lineTo(8.5f, 15.5f)
            lineTo(10.8f, 10.8f)
            close()
        }

    /** 热榜：上升曲线。 */
    val Rank: ImageVector =
        icon("rank") {
            moveTo(4f, 19f)
            lineTo(9f, 13f)
            lineTo(12.5f, 15.5f)
            lineTo(19f, 7f)
            moveTo(14.5f, 6.5f)
            lineTo(19.5f, 6.5f)
            lineTo(19.5f, 11.5f)
        }

    val RankFilled: ImageVector =
        icon("rank_filled", filled = true) {
            moveTo(3f, 20f)
            lineTo(8.5f, 13f)
            lineTo(12f, 15.5f)
            lineTo(17.5f, 8.5f)
            lineTo(15f, 8.5f)
            lineTo(21f, 3f)
            lineTo(21f, 12f)
            lineTo(18.5f, 9.5f)
            lineTo(12.5f, 18f)
            lineTo(9f, 15.5f)
            lineTo(5.5f, 20f)
            close()
        }

    /** 收藏：书签。 */
    val Library: ImageVector =
        icon("library") {
            moveTo(6.5f, 3.5f)
            lineTo(17.5f, 3.5f)
            lineTo(17.5f, 20.5f)
            lineTo(12f, 16.5f)
            lineTo(6.5f, 20.5f)
            close()
        }

    val LibraryFilled: ImageVector =
        icon("library_filled", filled = true) {
            moveTo(6f, 3f)
            lineTo(18f, 3f)
            lineTo(18f, 21f)
            lineTo(12f, 16.8f)
            lineTo(6f, 21f)
            close()
        }

    /** 我的：人物。 */
    val Profile: ImageVector =
        icon("profile") {
            moveTo(12f, 4.5f)
            arcTo(3.5f, 3.5f, 0f, false, true, 12f, 11.5f)
            arcTo(3.5f, 3.5f, 0f, false, true, 12f, 4.5f)
            moveTo(4.5f, 20.5f)
            curveTo(5.5f, 16.5f, 8.5f, 14.5f, 12f, 14.5f)
            curveTo(15.5f, 14.5f, 18.5f, 16.5f, 19.5f, 20.5f)
        }

    val ProfileFilled: ImageVector =
        icon("profile_filled", filled = true) {
            moveTo(12f, 4f)
            arcTo(4f, 4f, 0f, false, true, 12f, 12f)
            arcTo(4f, 4f, 0f, false, true, 12f, 4f)
            moveTo(4f, 21f)
            curveTo(4.8f, 16.8f, 8f, 14f, 12f, 14f)
            curveTo(16f, 14f, 19.2f, 16.8f, 20f, 21f)
            close()
        }

    val Search: ImageVector =
        icon("search") {
            moveTo(11f, 4f)
            arcTo(7f, 7f, 0f, false, true, 11f, 18f)
            arcTo(7f, 7f, 0f, false, true, 11f, 4f)
            moveTo(16.2f, 16.2f)
            lineTo(20.5f, 20.5f)
        }

    /** 星标。 */
    val Star: ImageVector =
        icon("star", filled = true) {
            moveTo(12f, 3f)
            lineTo(14.7f, 8.9f)
            lineTo(21f, 9.7f)
            lineTo(16.4f, 14.1f)
            lineTo(17.6f, 20.4f)
            lineTo(12f, 17.3f)
            lineTo(6.4f, 20.4f)
            lineTo(7.6f, 14.1f)
            lineTo(3f, 9.7f)
            lineTo(9.3f, 8.9f)
            close()
        }

    /** 喜欢：爱心。 */
    val Heart: ImageVector =
        icon("heart") {
            moveTo(12f, 20f)
            curveTo(6f, 16f, 3.5f, 12.5f, 3.5f, 9f)
            curveTo(3.5f, 6f, 5.8f, 4f, 8.5f, 4f)
            curveTo(10f, 4f, 11.4f, 4.8f, 12f, 6f)
            curveTo(12.6f, 4.8f, 14f, 4f, 15.5f, 4f)
            curveTo(18.2f, 4f, 20.5f, 6f, 20.5f, 9f)
            curveTo(20.5f, 12.5f, 18f, 16f, 12f, 20f)
            close()
        }

    val HeartFilled: ImageVector =
        icon("heart_filled", filled = true) {
            moveTo(12f, 20.5f)
            curveTo(5.5f, 16.2f, 3f, 12.6f, 3f, 9f)
            curveTo(3f, 5.8f, 5.4f, 3.5f, 8.4f, 3.5f)
            curveTo(10f, 3.5f, 11.5f, 4.4f, 12f, 5.7f)
            curveTo(12.5f, 4.4f, 14f, 3.5f, 15.6f, 3.5f)
            curveTo(18.6f, 3.5f, 21f, 5.8f, 21f, 9f)
            curveTo(21f, 12.6f, 18.5f, 16.2f, 12f, 20.5f)
            close()
        }

    /** 返回。 */
    val Back: ImageVector =
        icon("back") {
            moveTo(15f, 5f)
            lineTo(8f, 12f)
            lineTo(15f, 19f)
        }

    /** 分享。 */
    val Share: ImageVector =
        icon("share") {
            moveTo(12f, 3.5f)
            lineTo(12f, 15f)
            moveTo(7.5f, 7f)
            lineTo(12f, 3f)
            lineTo(16.5f, 7f)
            moveTo(5f, 11f)
            lineTo(5f, 20f)
            lineTo(19f, 20f)
            lineTo(19f, 11f)
        }

    /** 笔记。 */
    val Note: ImageVector =
        icon("note") {
            moveTo(6f, 3.5f)
            lineTo(15f, 3.5f)
            lineTo(18.5f, 7f)
            lineTo(18.5f, 20.5f)
            lineTo(6f, 20.5f)
            close()
            moveTo(9f, 11f)
            lineTo(15.5f, 11f)
            moveTo(9f, 15f)
            lineTo(13.5f, 15f)
        }

    /** 历史：时钟。 */
    val History: ImageVector =
        icon("history") {
            moveTo(12f, 3f)
            arcTo(9f, 9f, 0f, false, true, 12f, 21f)
            arcTo(9f, 9f, 0f, false, true, 12f, 3f)
            moveTo(12f, 7.5f)
            lineTo(12f, 12.5f)
            lineTo(15.5f, 14.5f)
        }

    /** 设置：滑杆。 */
    val Settings: ImageVector =
        icon("settings") {
            moveTo(4f, 7f)
            lineTo(20f, 7f)
            moveTo(4f, 12f)
            lineTo(20f, 12f)
            moveTo(4f, 17f)
            lineTo(20f, 17f)
            moveTo(9f, 4.5f)
            lineTo(9f, 9.5f)
            moveTo(15f, 9.5f)
            lineTo(15f, 14.5f)
            moveTo(8f, 14.5f)
            lineTo(8f, 19.5f)
        }

    /** 代码。 */
    val Code: ImageVector =
        icon("code") {
            moveTo(8.5f, 7f)
            lineTo(4f, 12f)
            lineTo(8.5f, 17f)
            moveTo(15.5f, 7f)
            lineTo(20f, 12f)
            lineTo(15.5f, 17f)
        }

    /** 文件夹。 */
    val Folder: ImageVector =
        icon("folder") {
            moveTo(3.5f, 6f)
            lineTo(9.5f, 6f)
            lineTo(11.5f, 8.5f)
            lineTo(20.5f, 8.5f)
            lineTo(20.5f, 18.5f)
            lineTo(3.5f, 18.5f)
            close()
        }

    /** 文件。 */
    val File: ImageVector =
        icon("file") {
            moveTo(6.5f, 3.5f)
            lineTo(14f, 3.5f)
            lineTo(17.5f, 7f)
            lineTo(17.5f, 20.5f)
            lineTo(6.5f, 20.5f)
            close()
            moveTo(14f, 3.5f)
            lineTo(14f, 7.5f)
            lineTo(17.5f, 7.5f)
        }

    /** 右箭头。 */
    val ChevronRight: ImageVector =
        icon("chevron_right") {
            moveTo(9f, 5f)
            lineTo(16f, 12f)
            lineTo(9f, 19f)
        }

    /** 外部链接。 */
    val External: ImageVector =
        icon("external") {
            moveTo(10f, 5f)
            lineTo(5f, 5f)
            lineTo(5f, 19f)
            lineTo(19f, 19f)
            lineTo(19f, 14f)
            moveTo(14f, 5f)
            lineTo(19f, 5f)
            lineTo(19f, 10f)
            moveTo(19f, 5f)
            lineTo(11.5f, 12.5f)
        }

    /** 关闭。 */
    val Close: ImageVector =
        icon("close") {
            moveTo(6f, 6f)
            lineTo(18f, 18f)
            moveTo(18f, 6f)
            lineTo(6f, 18f)
        }
}
