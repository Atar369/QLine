package hk.hkucs.qline

import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.Locale

internal const val MAX_QUEUE_REPORT_TICKET_NUMBER = Ticket.MAX_TICKET_NUMBER

data class QueueReport(
    @DocumentId val id: String = "",
    val restaurantId: String = "",
    val userId: String = "",
    val queueLine: String = "",
    val currentTicketNumber: Long? = null,
    val ticketNumber: Long? = null,
    val createdAt: Timestamp? = null,
    val isQueueReset: Boolean = false,
    val partySize: String? = null
) {
    fun toMap() = mapOf(
        "restaurantId" to restaurantId,
        "userId" to userId,
        "queueLine" to queueLine,
        "currentTicketNumber" to currentTicketNumber,
        "ticketNumber" to ticketNumber,
        "createdAt" to createdAt,
        "isQueueReset" to isQueueReset
    ) + (partySize?.takeIf(String::isNotBlank)?.let { mapOf("partySize" to it) } ?: emptyMap())
}

data class QueueWaitEstimate(
    val queueLine: String,
    val ticketsAhead: Long,
    val waitMinutes: Long?,
    val partySize: String? = null
)

internal fun reportsForCurrentBusinessSession(
    reports: List<QueueReport>,
    openingPeriods: List<RestaurantOpeningPeriod>,
    nowMillis: Long = System.currentTimeMillis(),
    zoneId: ZoneId = ZoneId.systemDefault()
): List<QueueReport> {
    if (openingPeriods.isEmpty()) return reports

    val now = java.time.Instant.ofEpochMilli(nowMillis).atZone(zoneId).toLocalDateTime()
    val today = now.toLocalDate()
    val activeOpening = (0L..7L).asSequence()
        .flatMap { daysAgo ->
            val date = today.minusDays(daysAgo)
            openingPeriods.asSequence()
                .filter { it.openDayOfWeek == date.dayOfWeek.value }
                .mapNotNull { period ->
                    val closeDaysAfterOpen =
                        (period.closeDayOfWeek - period.openDayOfWeek + 7) % 7
                    val closeDate = date.plusDays(
                        if (closeDaysAfterOpen == 0 &&
                            period.closeMinuteOfDay <= period.openMinuteOfDay
                        ) {
                            1
                        } else {
                            closeDaysAfterOpen.toLong()
                        }
                    )
                    val opensAt = LocalDateTime.of(
                        date,
                        LocalTime.of(
                            period.openMinuteOfDay / 60,
                            period.openMinuteOfDay % 60
                        )
                    )
                    val closesAt = LocalDateTime.of(
                        closeDate,
                        LocalTime.of(
                            period.closeMinuteOfDay / 60,
                            period.closeMinuteOfDay % 60
                        )
                    )
                    if (now >= opensAt && now < closesAt) opensAt else null
                }
        }
        .maxOrNull()
        ?: return emptyList()

    return reports.filter { report ->
        val timestamp = report.createdAt?.toDate()?.time ?: return@filter false
        java.time.Instant.ofEpochMilli(timestamp).atZone(zoneId).toLocalDateTime() >= activeOpening
    }
}

internal fun hasValidQueueReportNumbers(currentTicketNumber: Long, ticketNumber: Long): Boolean =
    currentTicketNumber in 0L..MAX_QUEUE_REPORT_TICKET_NUMBER &&
        ticketNumber in 1L..MAX_QUEUE_REPORT_TICKET_NUMBER &&
        currentTicketNumber <= ticketNumber

internal fun queueReportRequiresReset(
    reports: List<QueueReport>,
    userId: String,
    queueLine: String,
    currentTicketNumber: Long,
    ticketNumber: Long
): Boolean {
    val normalizedLine = queueLine.trim().uppercase(Locale.ROOT)
    if (normalizedLine.isEmpty()) return false

    val lineReports = reports.filter {
        it.queueLine.trim().uppercase(Locale.ROOT) == normalizedLine
    }
    val latestServingNumber = lineReports
        .mapNotNull { report ->
            val current = report.currentTicketNumber ?: return@mapNotNull null
            (report.createdAt?.toDate()?.time ?: Long.MIN_VALUE) to current
        }
        .maxByOrNull { it.first }
        ?.second
    val latestUserTicketNumber = lineReports
        .asSequence()
        .filter { it.userId == userId }
        .mapNotNull { report ->
            val ticket = report.ticketNumber ?: return@mapNotNull null
            (report.createdAt?.toDate()?.time ?: Long.MIN_VALUE) to ticket
        }
        .maxByOrNull { it.first }
        ?.second

    return (latestServingNumber != null && currentTicketNumber < latestServingNumber) ||
        (latestUserTicketNumber != null && ticketNumber < latestUserTicketNumber)
}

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

    val latest = recentReports.firstOrNull()?.first ?: return null
    val queueLine = latest.queueLine.trim().uppercase(Locale.ROOT)
    val lineReports = recentReports.filter {
        it.first.queueLine.trim().uppercase(Locale.ROOT) == queueLine
    }
    val latestResetTimestamp = lineReports.firstOrNull { it.first.isQueueReset }
        ?.second?.first
    val activeReports = if (latestResetTimestamp == null) {
        lineReports
    } else {
        lineReports.filter { it.second.first >= latestResetTimestamp }
    }
    val latestValues = activeReports.firstOrNull()?.second ?: return null
    val (latestTimestamp, latestCurrentTicket, latestTicket) = latestValues
    val ticketsAhead = (latestTicket - latestCurrentTicket - 1).coerceAtLeast(0L)

    val previousValues = activeReports.drop(1).firstOrNull { (_, values) ->
        values.first < latestTimestamp && values.second < latestCurrentTicket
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
        waitMinutes = waitMinutes,
        partySize = activeReports.firstNotNullOfOrNull { it.first.partySize?.takeIf(String::isNotBlank) }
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
