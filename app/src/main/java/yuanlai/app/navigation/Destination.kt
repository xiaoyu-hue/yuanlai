package yuanlai.app.navigation

import androidx.compose.ui.graphics.vector.ImageVector
import yuanlai.app.core.designsystem.icon.YuanlaiIcons

/** 一级目的地：一期四项，发现、热榜、收藏、我的。不预留占位入口。 */
enum class Destination(
    val route: String,
    val label: String,
    val icon: ImageVector,
    val selectedIcon: ImageVector,
) {
    DISCOVER("discover", "发现", YuanlaiIcons.Discover, YuanlaiIcons.DiscoverFilled),
    RANK("rank", "热榜", YuanlaiIcons.Rank, YuanlaiIcons.RankFilled),
    LIBRARY("library", "收藏", YuanlaiIcons.Library, YuanlaiIcons.LibraryFilled),
    PROFILE("profile", "我的", YuanlaiIcons.Profile, YuanlaiIcons.ProfileFilled),
    ;

    companion object {
        val start: Destination = DISCOVER

        fun fromRoute(route: String?): Destination = entries.firstOrNull { it.route == route } ?: DISCOVER
    }
}
