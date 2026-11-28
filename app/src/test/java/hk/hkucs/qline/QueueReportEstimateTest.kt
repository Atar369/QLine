package hk.hkucs.qline

import com.google.firebase.Timestamp
import java.util.Date
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QueueReportEstimateTest {
    private val now = 1_000_000_000L

    @Test
    fun estimatesWaitFromProgressOnTheSameQueueLine() {
        val estimates = estimateQueueWaits(
            listOf(
                report(line = "a", current = 16, ticket = 20, minutesAgo = 10),
                report(line = "B", current = 40, ticket = 41, minutesAgo = 15),
                report(line = "A", current = 10, ticket = 20, minutesAgo = 40)
            ),
            now
        )
        val estimate = estimates.single { it.queueLine == "A" }

        assertEquals(2, estimates.size)
        assertEquals("A", estimate.queueLine)
        assertEquals(3L, estimate.ticketsAhead)
        assertEquals(15L, estimate.waitMinutes)
        assertNull(estimates.single { it.queueLine == "B" }.waitMinutes)
    }

    @Test
    fun doesNotEstimateWithoutTwoRecentReportsForTheSameLine() {
        val estimate = estimateQueueWait(
            listOf(
                report(line = "A", current = 16, ticket = 20, minutesAgo = 10),
                report(line = "B", current = 10, ticket = 20, minutesAgo = 40)
            ),
            now
        )

        assertEquals(3L, estimate?.ticketsAhead)
        assertNull(estimate?.waitMinutes)
    }

    @Test
    fun doesNotEstimateWhenTheServingNumberHasNotAdvanced() {
        val estimate = estimateQueueWait(
            listOf(
                report(line = "A", current = 16, ticket = 20, minutesAgo = 10),
                report(line = "A", current = 16, ticket = 20, minutesAgo = 40)
            ),
            now
        )

        assertNull(estimate?.waitMinutes)
    }

    @Test
    fun ignoresReportsOlderThanTwoHours() {
        val estimate = estimateQueueWait(
            listOf(report(line = "A", current = 10, ticket = 20, minutesAgo = 121)),
            now
        )

        assertNull(estimate)
    }

    private fun report(
        line: String,
        current: Long,
        ticket: Long,
        minutesAgo: Long
    ) = QueueReport(
        queueLine = line,
        currentTicketNumber = current,
        ticketNumber = ticket,
        createdAt = Timestamp(Date(now - minutesAgo * 60_000L))
    )
}
