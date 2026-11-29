package hk.hkucs.qline

import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

class DemoQueueRulesTest {
    private val demo = DemoData.restaurants.first { it.id == DemoData.PARTNER_DEMO_RESTAURANT_ID }

    private fun statusAt(hour: Int, minute: Int = 0) = QueueSchedule.availability(
        demo,
        LocalDateTime.of(2026, 11, 30, hour, minute).atZone(QueueSchedule.HONG_KONG).toInstant().toEpochMilli()
    ).status

    @Test
    fun partySizeMapsToLine() {
        assertEquals(listOf("A", "A", "B", "B", "B", "C", "C"), (1L..7L).map(PartySizeLines::lineFor))
    }

    @Test
    fun everyPartnerUsesPartySizeLinesButOnlyTwoDemosHaveFixedHours() {
        val always = DemoData.restaurants.first { it.id == DemoData.ALWAYS_OPEN_DEMO_RESTAURANT_ID }
        assertEquals(true, always.usesPartySizeLines)
        assertEquals(false, always.hasFixedDemoHours)
        assertEquals(QueueAvailabilityStatus.UNRESTRICTED, QueueSchedule.availability(always).status)
    }

    @Test
    fun demoQueueRunsExactlySevenToEleven() {
        assertEquals(QueueAvailabilityStatus.CLOSED, statusAt(6, 59))
        assertEquals(QueueAvailabilityStatus.OPEN, statusAt(7))
        assertEquals(QueueAvailabilityStatus.OPEN, statusAt(22, 59))
        assertEquals(QueueAvailabilityStatus.CLOSED, statusAt(23))
    }

    @Test
    fun lateDemoIsClosedInTheMorning() {
        val late = DemoData.restaurants.first { it.id == DemoData.LATE_DEMO_RESTAURANT_ID }
        fun at(h: Int) = QueueSchedule.availability(
            late, LocalDateTime.of(2026, 11, 30, h, 0).atZone(QueueSchedule.HONG_KONG).toInstant().toEpochMilli()
        ).status
        assertEquals(QueueAvailabilityStatus.CLOSED, at(9))
        assertEquals(QueueAvailabilityStatus.OPEN, at(21))
    }
}
