package yuanlai.app.core.designsystem

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 间距、圆角、字阶、动效令牌，数值与设计系统文档第 2.5-2.9 节及实施计划 5.2 一致。
 * 禁止阶梯外数值进入界面代码。
 */
object YuanlaiSpacing {
    val xs = 4.dp
    val s = 8.dp
    val m = 12.dp
    val page = 16.dp
    val l = 20.dp
    val section = 24.dp
    val xl = 32.dp
    val xxl = 48.dp

    /** 卡片列间距与行间距、卡片内边距。 */
    val cardGap = 12.dp
    val cardPadding = 12.dp

    /** 可点元素最小热区。 */
    val minTouchTarget = 48.dp

    val bottomBarHeight = 64.dp
    val listRowMinHeight = 56.dp
}

object YuanlaiShapes {
    val xs = RoundedCornerShape(4.dp)
    val s = RoundedCornerShape(8.dp)
    val m = RoundedCornerShape(12.dp)
    val l = RoundedCornerShape(16.dp)
    val xl = RoundedCornerShape(24.dp)
    val full = RoundedCornerShape(percent = 50)

    val material =
        Shapes(
            extraSmall = xs,
            small = s,
            medium = m,
            large = l,
            extraLarge = xl,
        )
}

/** 动效时长令牌（毫秒）。弹簧参数为待真机校准的初始值：刚度约 400、阻尼比约 0.8。 */
object YuanlaiMotion {
    const val MICRO_MS = 100
    const val SMALL_MS = 200
    const val MEDIUM_MS = 300
    const val PAGE_MS = 400
    const val EXIT_MS = 200
    const val SPRING_STIFFNESS = 400f
    const val SPRING_DAMPING_RATIO = 0.8f
}

/** 图标可见尺寸阶梯。 */
object YuanlaiIconSize {
    val inline = 16.dp
    val row = 20.dp
    val nav = 24.dp
    val emptyAux = 32.dp
    val emptyMain = 48.dp
}

private fun textStyle(
    size: Int,
    weight: FontWeight,
    lineHeight: Int,
) = TextStyle(
    fontFamily = FontFamily.Default,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = lineHeight.sp,
)

/** 字阶与设计系统文档 2.5 一致；中文行高不低于字号 1.4 倍。 */
val YuanlaiTypography =
    Typography(
        displaySmall = textStyle(28, FontWeight.Bold, 36),
        titleLarge = textStyle(20, FontWeight.SemiBold, 28),
        titleMedium = textStyle(17, FontWeight.SemiBold, 24),
        titleSmall = textStyle(15, FontWeight.SemiBold, 21),
        bodyLarge = textStyle(16, FontWeight.Normal, 26),
        bodyMedium = textStyle(15, FontWeight.Normal, 24),
        bodySmall = textStyle(13, FontWeight.Normal, 19),
        labelLarge = textStyle(14, FontWeight.Medium, 20),
        labelMedium = textStyle(12, FontWeight.Medium, 16),
        labelSmall = textStyle(11, FontWeight.Medium, 14),
    )
