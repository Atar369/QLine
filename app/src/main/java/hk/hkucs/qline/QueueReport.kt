package hk.hkucs.qline

import com.google.firebase.Timestamp
import java.util.Locale

data class QueueReport(
    val restaurantId: String = "",
    val userId: String = "",
    val queueLine: String = "",
    val currentTicketNumber: Long? = null,
    val ticketNumber: Long? = null,
    val createdAt: Timestamp? = null
) {
    fun toMap() = mapOf(
        "restaurantId" to restaurantId,
        "userId" to userId,
        "queueLine" to queueLine,
        "currentTicketNumber" to currentTicketNumber,
        "ticketNumber" to ticketNumber,
        "createdAt" to createdAt
    )
}

data class QueueWaitEstimate(
    val queueLine: String,
    val ticketsAhead: Long,
    val waitMinutes: Long?
)

private const val MAX_QUEUE_REPORT_AGE_MILLIS = 2 * 60 * 60 * 1000L

internal fun estimateQueueWait(
    reports: List<QueueReport>,
    nowMillis: Long = System.currentTimeMillis()
): QueueWaitEstimate? {
    val recentReports = reports.mapNotNull { report ->
        val timestamp = report.createdAt?.toDate()?.time ?: return@mapNotNull null
        val currentTicket = report.currentTicketNumber ?: return@mapNotNull null
        val ticket = report.ticketNumber ?: return@mapNotNull null
        val line = report.queueLine.trim().uppercase(Locale.ROOT)
        if (line.isEmpty() || timestamp !in (nowMillis - MAX_QUEUE_REPORT_AGE_MILLIS)..nowMillis) {
            return@mapNotNull null
        }
        report to Triple(timestamp, currentTicket, ticket)
    }.sortedByDescending { it.second.first }

    val (latest, latestValues) = recentReports.firstOrNull() ?: return null
    val (latestTimestamp, latestCurrentTicket, latestTicket) = latestValues
    val queueLine = latest.queueLine.trim().uppercase(Locale.ROOT)
    val ticketsAhead = (latestTicket - latestCurrentTicket - 1).coerceAtLeast(0L)

    val previousValues = recentReports.drop(1)
        .firstOrNull { (report, values) ->
            report.queueLine.trim().uppercase(Locale.ROOT) == queueLine &&
                values.first < latestTimestamp &&
                values.second < latestCurrentTicket
        }?.second

    val waitMinutes = when {
        previousValues == null -> null
        ticketsAhead == 0L -> 0L
        else -> {
            val elapsedMillis = latestTimestamp - previousValues.first
            val ticketsAdvanced = latestCurrentTicket - previousValues.second
            val estimatedMinutes =
                ticketsAhead.toDouble() * elapsedMillis / ticketsAdvanced / 60_000.0
            kotlin.math.ceil(estimatedMinutes).toLong()
        }
    }

    return QueueWaitEstimate(
        queueLine = queueLine,
        ticketsAhead = ticketsAhead,
        waitMinutes = waitMinutes
    )
}

internal fun estimateQueueWaits(
    reports: List<QueueReport>,
    nowMillis: Long = System.currentTimeMillis()
): List<QueueWaitEstimate> =
    reports.map { it.queueLine.trim().uppercase(Locale.ROOT) }
        .filter(String::isNotEmpty)
        .distinct()
        .sorted()
        .mapNotNull { queueLine ->
            estimateQueueWait(
                reports.filter { it.queueLine.trim().uppercase(Locale.ROOT) == queueLine },
                nowMillis
            )
        }
