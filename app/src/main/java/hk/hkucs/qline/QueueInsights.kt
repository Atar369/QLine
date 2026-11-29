package hk.hkucs.qline

import com.google.firebase.Timestamp
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToLong

private const val MAX_TUNING_GAP_MINUTES = 240.0
private const val MIN_TUNING_GAP_MINUTES = 0.5

/**
 * Blends the previous estimate with the gap since the previous call. Long gaps (the queue sat
 * empty or staff stepped away) are ignored so they do not inflate the estimate.
 */
fun tunedMinutesPerPerson(current: Long, lastCalledAtMillis: Long?, nowMillis: Long): Long {
    if (lastCalledAtMillis == null) return current
    val gapMinutes = (nowMillis - lastCalledAtMillis) / 60_000.0
    if (gapMinutes < MIN_TUNING_GAP_MINUTES || gapMinutes > MAX_TUNING_GAP_MINUTES) return current
    return ((current + gapMinutes) / 2.0).roundToLong().coerceIn(1L, 240L)
}

/** One record per called ticket, written by staff so the dashboard survives ticket reuse. */
data class ServiceLog(
    val restaurantId: String = "",
    val queueLine: String = Queue.DEFAULT_LINE,
    val ticketNumber: Long = 0,
    val partySize: Long = 1,
    val joinedAt: Timestamp? = null,
    val calledAt: Timestamp? = null
) {
    val waitMinutes: Long?
        get() {
            val joined = joinedAt?.toDate()?.time ?: return null
            val called = calledAt?.toDate()?.time ?: return null
            return ((called - joined) / 60_000L).coerceAtLeast(0L)
        }
}

data class DashboardStats(
    val servedToday: Int,
    val servedLast7Days: Int,
    val averageWaitToday: Long?,
    val averageWait7Days: Long?,
    val averagePartySize: Double?,
    val arrivalsByHour: List<Int>,
    val busiestHour: Int?,
    val servedPerDay: List<Pair<LocalDate, Int>>,
    val servedTodayByLine: Map<String, Int>
)

fun buildDashboardStats(
    logs: List<ServiceLog>,
    nowMillis: Long = System.currentTimeMillis(),
    zoneId: ZoneId = QueueSchedule.HONG_KONG
): DashboardStats {
    fun Timestamp.localDate() = Instant.ofEpochMilli(toDate().time).atZone(zoneId).toLocalDate()
    val today = Instant.ofEpochMilli(nowMillis).atZone(zoneId).toLocalDate()
    val weekStart = today.minusDays(6)
    val week = logs.filter { log ->
        log.calledAt?.localDate()?.let { it in weekStart..today } == true
    }
    val todays = week.filter { it.calledAt?.localDate() == today }
    val arrivals = MutableList(24) { 0 }
    week.forEach { log ->
        log.joinedAt?.let { arrivals[Instant.ofEpochMilli(it.toDate().time).atZone(zoneId).hour]++ }
    }
    fun average(values: List<Long>) = values.takeIf { it.isNotEmpty() }?.average()?.roundToLong()
    return DashboardStats(
        servedToday = todays.size,
        servedLast7Days = week.size,
        averageWaitToday = average(todays.mapNotNull { it.waitMinutes }),
        averageWait7Days = average(week.mapNotNull { it.waitMinutes }),
        averagePartySize = week.takeIf { it.isNotEmpty() }?.map { it.partySize }?.average(),
        arrivalsByHour = arrivals,
        busiestHour = arrivals.withIndex().filter { it.value > 0 }.maxByOrNull { it.value }?.index,
        servedPerDay = (0L..6L).map { offset ->
            val day = weekStart.plusDays(offset)
            day to week.count { it.calledAt?.localDate() == day }
        },
        servedTodayByLine = todays.groupingBy { it.queueLine }.eachCount().toSortedMap()
    )
}

const val NEAR_ALERT_THRESHOLD = 10

enum class QueueAlert { NEAR, CALLED }

/** Decides which one-time alerts are due; callers persist which ones were already delivered. */
fun dueAlerts(
    status: String,
    peopleAhead: Int,
    alreadyNear: Boolean,
    alreadyCalled: Boolean
): List<QueueAlert> = buildList {
    if (status == Ticket.CALLED) {
        if (!alreadyCalled) add(QueueAlert.CALLED)
    } else if (status == Ticket.WAITING && peopleAhead <= NEAR_ALERT_THRESHOLD && !alreadyNear) {
        add(QueueAlert.NEAR)
    }
}
