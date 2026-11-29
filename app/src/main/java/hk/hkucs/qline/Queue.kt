package hk.hkucs.qline

import com.google.firebase.Timestamp

data class Queue(
    val name: String = "",
    val currentTicketNumber: Long = 0,
    val nextTicketNumber: Long = 1,
    val minutesPerPerson: Long = 5,
    val isOpen: Boolean = true,
    val waitingNumbers: List<Long> = emptyList(),
    val restaurantId: String = "",
    val queueLine: String = DEFAULT_LINE,
    val lastCalledAt: Timestamp? = null
) {
    fun peopleAheadOf(ticketNumber: Long) =
        waitingNumbers.count { it > currentTicketNumber && it < ticketNumber }

    fun toMap() = mapOf(
        "name" to name,
        "currentTicketNumber" to currentTicketNumber,
        "nextTicketNumber" to nextTicketNumber,
        "minutesPerPerson" to minutesPerPerson,
        "isOpen" to isOpen,
        "waitingNumbers" to waitingNumbers,
        "restaurantId" to restaurantId,
        "queueLine" to queueLine
    )

    companion object {
        const val DEFAULT_LINE = "A"
        val SUPPORTED_LINES = listOf("A", "B", "C")

        fun seed(name: String) = Queue(name = name)
        fun seed(name: String, restaurantId: String, line: String) =
            Queue(name = name, restaurantId = restaurantId, queueLine = line)

        fun documentId(restaurantId: String, line: String): String {
            require(line in SUPPORTED_LINES)
            return if (line == DEFAULT_LINE) restaurantId else "${restaurantId}_$line"
        }

        fun supportedLines(lines: List<String>): List<String> =
            SUPPORTED_LINES.filter { it in lines }.ifEmpty { listOf(DEFAULT_LINE) }
    }
}