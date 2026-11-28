package hk.hkucs.qline

import com.google.firebase.Timestamp
import java.util.Date
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QueueReportEstimateTest {
    private val now = 1_000_000_000L

    @Test
    fun rejectsCurrentTicketNumberAfterUsersTicket() {
        assertEquals(false, hasValidQueueReportNumbers(currentTicketNumber = 41, ticketNumber = 40))
    }

    @Test
    fun acceptsCurrentTicketAtOrBeforeUsersTicketWithinSupportedRange() {
        assertEquals(true, hasValidQueueReportNumbers(currentTicketNumber = 40, ticketNumber = 40))
        assertEquals(true, hasValidQueueReportNumbers(currentTicketNumber = 39, ticketNumber = 40))
        assertEquals(false, hasValidQueueReportNumbers(currentTicketNumber = 10_001, ticketNumber = 10_001))
    }

    @Test
    fun requiresResetConfirmationWhenServingNumberRegressesOnSameLine() {
        val reports = listOf(
            report(line = "A", current = 30, ticket = 40, minutesAgo = 10, user = "reporter"),
            report(line = "B", current = 30, ticket = 50, minutesAgo = 5, user = "reporter")
        )

        assertEquals(true, queueReportRequiresReset(reports, "reporter", "a", 29, 40))
        assertEquals(false, queueReportRequiresReset(reports, "reporter", "A", 30, 40))
        assertEquals(false, queueReportRequiresReset(reports, "reporter", "B", 31, 50))
    }

    @Test
    fun requiresResetConfirmationWhenSameUserReportsLowerTicketNumber() {
        val reports = listOf(
            report(line = "A", current = 20, ticket = 40, minutesAgo = 10, user = "reporter")
        )

        assertEquals(true, queueReportRequiresReset(reports, "reporter", "A", 21, 35))
        assertEquals(false, queueReportRequiresReset(reports, "another-user", "A", 21, 35))
    }

    @Test
    fun resetReportStartsFreshWaitEstimateBaseline() {
        val estimate = estimateQueueWait(
            listOf(
                report(line = "A", current = 3, ticket = 15, minutesAgo = 30),
                report(line = "A", current = 8, ticket = 15, minutesAgo = 10)
                    .copy(isQueueReset = true)
            ),
            now
        )

        assertEquals(6L, estimate?.ticketsAhead)
        assertNull(estimate?.waitMinutes)
    }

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
        minutesAgo: Long,
        user: String = ""
    ) = QueueReport(
        queueLine = line,
        userId = user,
        currentTicketNumber = current,
        ticketNumber = ticket,
        createdAt = Timestamp(Date(now - minutesAgo * 60_000L))
    )
}
