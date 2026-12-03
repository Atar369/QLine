package hk.hkucs.qline

import com.google.firebase.Timestamp
import java.time.ZonedDateTime
import java.util.Date
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QueueFeaturesTest {
    private fun hk(time: String) =
        ZonedDateTime.parse("2025-03-10T${time}:00+08:00[Asia/Hong_Kong]").toInstant().toEpochMilli()

    private val restaurant = Restaurant(
        id = "r", name = "Demo", cuisine = "", address = "", latitude = 0.0, longitude = 0.0,
        isPartner = true, requiresOnSiteReport = false, closingTime = "23:00"
    )

    @Test
    fun walkInsStopOneHourBeforeClosing() {
        assertEquals(QueueAvailabilityStatus.OPEN, QueueSchedule.availability(restaurant, hk("21:59")).status)
        val stopped = QueueSchedule.availability(restaurant, hk("22:00"))
        assertEquals(QueueAvailabilityStatus.STOPPED, stopped.status)
        assertFalse(stopped.acceptsWalkIns)
        assertEquals(QueueAvailabilityStatus.CLOSED, QueueSchedule.availability(restaurant, hk("23:00")).status)
    }

    @Test
    fun restaurantWithoutScheduleIsUnrestricted() {
        val availability = QueueSchedule.availability(restaurant.copy(closingTime = null), hk("23:30"))
        assertTrue(availability.acceptsWalkIns)
        assertNull(availability.message())
    }

    @Test
    fun classifiesSushiAndFallsBackToOther() {
        assertEquals(FoodCategory.SUSHI_JAPANESE, FoodCategory.classify("sushi_restaurant"))
        assertEquals(FoodCategory.SUSHI_JAPANESE, FoodCategory.classify("restaurant", "Genki Sushi"))
        assertEquals(FoodCategory.OTHER, FoodCategory.classify("restaurant"))
    }

    @Test
    fun tuningIgnoresIdleGapsAndBlendsNormalOnes() {
        val now = 400 * 60_000L
        assertEquals(5L, tunedMinutesPerPerson(5, null, now))
        assertEquals(5L, tunedMinutesPerPerson(5, now - 300 * 60_000L, now))
        assertEquals(7L, tunedMinutesPerPerson(5, now - 9 * 60_000L, now))
    }

    @Test
    fun alertsFireOnceWhenNearAndWhenCalled() {
        assertEquals(listOf(QueueAlert.NEAR), dueAlerts(Ticket.WAITING, 10, false, false))
        assertTrue(dueAlerts(Ticket.WAITING, 11, false, false).isEmpty())
        assertTrue(dueAlerts(Ticket.WAITING, 3, true, false).isEmpty())
        assertEquals(listOf(QueueAlert.CALLED), dueAlerts(Ticket.CALLED, 0, true, false))
        assertTrue(dueAlerts(Ticket.CALLED, 0, true, true).isEmpty())
    }

    @Test
    fun dashboardAggregatesTodayAndWeek() {
        val now = hk("15:00")
        fun log(joined: String, called: String, size: Long, dayOffset: Long = 0) = ServiceLog(
            restaurantId = "r", partySize = size,
            joinedAt = Timestamp(Date(hk(joined) - dayOffset * 86_400_000L)),
            calledAt = Timestamp(Date(hk(called) - dayOffset * 86_400_000L))
        )
        val stats = buildDashboardStats(
            listOf(log("12:00", "12:20", 2), log("12:10", "12:40", 4), log("12:00", "12:10", 2, 3), log("12:00", "12:10", 2, 20)),
            now
        )
        assertEquals(2, stats.servedToday)
        assertEquals(3, stats.servedLast7Days)
        assertEquals(25L, stats.averageWaitToday)
        assertEquals(12, stats.busiestHour)
    }

    @Test
    fun accuracyAndRewardsNeedEnoughCheckedReports() {
        assertFalse(ReporterAccuracy(2, 2).isEstablished)
        assertNull(ReportRewards.unlocked(ReporterAccuracy(9, 9), 9))
        assertNotNull(ReportRewards.unlocked(ReporterAccuracy(10, 12), 10))
        assertNull(ReportRewards.unlocked(ReporterAccuracy(10, 20), 10))
    }

    @Test
    fun suspensionExpires() {
        val suspended = UserModeration(suspendedUntil = Timestamp(Date(2_000)))
        assertTrue(suspended.isSuspended(1_000))
        assertFalse(suspended.isSuspended(3_000))
    }
}
