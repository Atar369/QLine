package hk.hkucs.qline

import com.google.firebase.Timestamp
import java.util.Date
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReportAnomalyTest {
    private val now = 10_000_000_000L

    private fun report(serving: Long, ticket: Long, minutesAgo: Long = 0, reset: Boolean = false) = QueueReport(
        restaurantId = "r", userId = "u", queueLine = "A", currentTicketNumber = serving, ticketNumber = ticket,
        createdAt = Timestamp(Date(now - minutesAgo * 60_000L)), isQueueReset = reset
    )

    @Test
    fun normalProgressIsAccepted() {
        val verdict = ruleBasedAnomaly(listOf(report(10, 20, 30)), report(18, 25), now)
        assertFalse(verdict.suspicious)
    }

    @Test
    fun impossibleJumpIsFlagged() {
        val verdict = ruleBasedAnomaly(listOf(report(10, 20, 5)), report(200, 210), now)
        assertTrue(verdict.suspicious)
    }

    @Test
    fun hugeQueueIsFlagged() {
        assertTrue(ruleBasedAnomaly(emptyList(), report(5, 500), now).suspicious)
    }

    @Test
    fun restartReportsSkipJumpCheck() {
        assertFalse(ruleBasedAnomaly(listOf(report(90, 95, 5)), report(1, 3, reset = true), now).suspicious)
    }
}
