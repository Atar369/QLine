package hk.hkucs.qline

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DemoDataTest {
    @Test
    fun restaurantDemoIsAnOfficialQueuePartner() {
        val restaurant = DemoData.restaurants.single {
            it.id == DemoData.PARTNER_DEMO_RESTAURANT_ID
        }

        assertTrue(restaurant.isPartner)
        assertTrue(restaurant.name.contains("Demo"))
    }

    @Test
    fun reportDemoRestaurantDoesNotRequireOnSiteLocation() {
        val restaurant = DemoData.restaurants.single {
            it.id == DemoData.REPORT_DEMO_RESTAURANT_ID
        }

        assertFalse(restaurant.requiresOnSiteReport)
        assertTrue(DemoData.reportsFor(restaurant.id).isEmpty())
    }

    @Test
    fun demoReportsProvideTicketProgressForOneQueueLine() {
        val reports = DemoData.reportsFor("demo-tim-ho-wan")

        assertTrue(reports.all { it.queueLine == "A" })
        assertTrue(reports.all {
            it.currentTicketNumber != null && it.ticketNumber == 50L
        })
        assertTrue(estimateQueueWait(reports)!!.waitMinutes != null)
    }
}
