package hk.hkucs.qline

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QueueTest {
    @Test
    fun calledTicketIsMissedOnlyAfterGracePeriod() {
        val calledAt = 1_000_000L
        val ticket = Ticket(status = Ticket.CALLED, calledAt = com.google.firebase.Timestamp(java.util.Date(calledAt)))
        val graceMillis = Ticket.CALLED_GRACE_MINUTES * 60_000L

        assertEquals(false, ticket.isMissed(calledAt + graceMillis - 1))
        assertEquals(true, ticket.isMissed(calledAt + graceMillis))
        assertEquals(false, ticket.copy(status = Ticket.WAITING).isMissed(calledAt + graceMillis))
    }

    @Test
    fun ticketsResetAtRestaurantClosingTime() {
        val zone = QueueSchedule.HONG_KONG
        fun millis(day: Int, hour: Int) = java.time.ZonedDateTime.of(2026, 11, day, hour, 0, 0, 0, zone).toInstant().toEpochMilli()
        val restaurant = Restaurant(id = "r", name = "R", cuisine = "", address = "", latitude = 0.0, longitude = 0.0, isPartner = false, closingTime = "22:00")
        fun ticketAt(m: Long) = Ticket(joinedAt = com.google.firebase.Timestamp(java.util.Date(m)))

        assertEquals(true, ticketAt(millis(29, 21)).isStale(restaurant, millis(30, 9)))
        assertEquals(false, ticketAt(millis(30, 12)).isStale(restaurant, millis(30, 20)))
        assertEquals(true, ticketAt(millis(30, 21)).isStale(restaurant, millis(30, 23)))
    }

    @Test
    fun newRestaurantQueueStartsOpen() {
        val queue = Queue.seed("Harbour Grill")

        assertTrue(queue.isOpen)
        assertEquals(true, queue.toMap()["isOpen"])
    }

    @Test
    fun pausedStateIsPersisted() {
        val queue = Queue.seed("Harbour Grill").copy(isOpen = false)

        assertEquals(false, queue.toMap()["isOpen"])
    }

    @Test
    fun waitingNumbersArePersistedForCustomerPositionUpdates() {
        val queue = Queue.seed("Harbour Grill").copy(waitingNumbers = listOf(1L, 2L))

        assertEquals(listOf(1L, 2L), queue.toMap()["waitingNumbers"])
    }

    @Test
    fun estimatedServiceTimeIsPersistedForCustomerEtas() {
        val queue = Queue.seed("Harbour Grill").copy(minutesPerPerson = 7)

        assertEquals(7L, queue.toMap()["minutesPerPerson"])
    }

    @Test
    fun peopleAheadCountsOnlyWaitingNumbersAfterCurrentTicket() {
        val queue = Queue.seed("Harbour Grill").copy(
            currentTicketNumber = 2,
            waitingNumbers = listOf(1, 3, 5, 6)
        )

        assertEquals(2, queue.peopleAheadOf(6))
    }

    @Test
    fun queueLinesUseIndependentDocumentsAndKeepLegacyLineAPath() {
        assertEquals("restaurant-1", Queue.documentId("restaurant-1", "A"))
        assertEquals("restaurant-1_B", Queue.documentId("restaurant-1", "B"))
        assertEquals("restaurant-1_C", Queue.documentId("restaurant-1", "C"))
    }

    @Test
    fun unsupportedQueueLinesAreRemovedAndLineAIsAlwaysAvailable() {
        assertEquals(listOf("A", "B"), Queue.supportedLines(listOf("B", "invalid", "A")))
        assertEquals(listOf("A"), Queue.supportedLines(listOf("invalid")))
    }

    @Test
    fun ticketPersistsItsSelectedQueueLine() {
        assertEquals("C", Ticket(queueLine = "C").toMap()["queueLine"])
    }

    @Test
    fun queuePersistsRestaurantAndLineForFirestoreAuthorization() {
        val queue = Queue.seed("Harbour Noodle Demo", "restaurant-1", "B").toMap()

        assertEquals("restaurant-1", queue["restaurantId"])
        assertEquals("B", queue["queueLine"])
    }
}
