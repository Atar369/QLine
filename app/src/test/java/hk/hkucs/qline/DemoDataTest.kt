package hk.hkucs.qline

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DemoDataTest {
    @Test
    fun reportDemoRestaurantDoesNotRequireOnSiteLocation() {
        val restaurant = DemoData.restaurants.single {
            it.id == DemoData.REPORT_DEMO_RESTAURANT_ID
        }

        assertFalse(restaurant.requiresOnSiteReport)
        assertTrue(DemoData.reportsFor(restaurant.id).isEmpty())
    }
}
