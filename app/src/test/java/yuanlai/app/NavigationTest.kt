package yuanlai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import yuanlai.app.navigation.Destination

class NavigationTest {
    @Test
    fun fourDestinationsInOrder() {
        assertEquals(
            listOf("发现", "热榜", "收藏", "我的"),
            Destination.entries.map { it.label },
        )
        assertEquals(Destination.DISCOVER, Destination.start)
    }

    @Test
    fun routesAreUniqueAndResolvable() {
        val routes = Destination.entries.map { it.route }
        assertEquals(routes.size, routes.toSet().size)
        Destination.entries.forEach { assertEquals(it, Destination.fromRoute(it.route)) }
        assertEquals(Destination.DISCOVER, Destination.fromRoute(null))
        assertEquals(Destination.DISCOVER, Destination.fromRoute("不存在的路由"))
    }

    @Test
    fun everyDestinationHasIconAndLabel() {
        Destination.entries.forEach {
            assertTrue(it.label.isNotBlank())
            assertTrue(it.icon.name.isNotBlank())
            assertTrue(it.selectedIcon.name.isNotBlank())
        }
    }
}
