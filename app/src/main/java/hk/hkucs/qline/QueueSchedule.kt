package hk.hkucs.qline

import java.time.Instant
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class QueueAvailabilityStatus { UNRESTRICTED, OPEN, STOPPED, CLOSED }

data class QueueAvailability(
    val status: QueueAvailabilityStatus,
    val stopsAt: LocalTime? = null,
    val closesAt: LocalTime? = null,
    val opensAt: LocalTime? = null
) {
    val acceptsWalkIns: Boolean
        get() = status == QueueAvailabilityStatus.UNRESTRICTED || status == QueueAvailabilityStatus.OPEN

    fun message(): String? {
        val stop = stopsAt?.let(::formatClock)
        val close = closesAt?.let(::formatClock)
        return when (status) {
            QueueAvailabilityStatus.UNRESTRICTED -> null
            QueueAvailabilityStatus.OPEN ->
                if (stopsAt == closesAt) "Open ${opensAt?.let { formatClock(it) + " to " } ?: "until "}$close; the queue closes with the restaurant."
                else "Walk-in queue stops at $stop; the restaurant closes at $close."
            QueueAvailabilityStatus.STOPPED ->
                "The walk-in queue stopped at $stop so everyone in line can be seated before closing at $close."
            QueueAvailabilityStatus.CLOSED ->
                "This restaurant is closed right now." +
                    (opensAt?.let { " Hours: ${formatClock(it)} to $close; the queue is unavailable outside them." } ?: "")
        }
    }
}

object QueueSchedule {
    const val DEFAULT_STOP_MINUTES_BEFORE_CLOSE = 60
    private const val EARLY_MORNING_CLOSE_HOUR = 6
    val HONG_KONG: ZoneId = ZoneId.of("Asia/Hong_Kong")

    fun availability(
        restaurant: Restaurant,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = HONG_KONG
    ): QueueAvailability {
        val now = Instant.ofEpochMilli(nowMillis).atZone(zoneId).toLocalDateTime()
        if (restaurant.id == DemoData.LATE_DEMO_RESTAURANT_ID) {
            return demoAvailability(now, DemoData.LATE_DEMO_OPENING_TIME, DemoData.LATE_DEMO_CLOSING_TIME)
        }
        if (restaurant.hasFixedDemoHours) {
            return demoAvailability(now, DemoData.PARTNER_DEMO_OPENING_TIME, DemoData.PARTNER_DEMO_CLOSING_TIME)
        }
        val closeAt = closeDateTime(restaurant, now) ?: return QueueAvailability(QueueAvailabilityStatus.UNRESTRICTED)
        return evaluate(now, closeAt, restaurant.queueStopMinutesBeforeClose)
    }

    // The demo restaurant has fixed hours and its queue runs for exactly those hours.
    private fun demoAvailability(now: LocalDateTime, openRaw: String, closeRaw: String): QueueAvailability {
        val opens = LocalTime.parse(openRaw)
        val closes = LocalTime.parse(closeRaw)
        val time = now.toLocalTime()
        val status = if (time >= opens && time < closes) QueueAvailabilityStatus.OPEN else QueueAvailabilityStatus.CLOSED
        return QueueAvailability(status, stopsAt = closes, closesAt = closes, opensAt = opens)
    }

    private fun evaluate(now: LocalDateTime, closeAt: LocalDateTime, stopMinutes: Int): QueueAvailability {
        val stopAt = closeAt.minusMinutes(stopMinutes.toLong())
        val status = when {
            now >= closeAt -> QueueAvailabilityStatus.CLOSED
            now >= stopAt -> QueueAvailabilityStatus.STOPPED
            else -> QueueAvailabilityStatus.OPEN
        }
        return QueueAvailability(status, stopAt.toLocalTime(), closeAt.toLocalTime())
    }

    // Null means no schedule is known; a time <= now means the restaurant is outside its opening hours.
    private fun closeDateTime(restaurant: Restaurant, now: LocalDateTime): LocalDateTime? {
        restaurant.closingTime?.let { raw ->
            val closes = runCatching { LocalTime.parse(raw) }.getOrNull() ?: return@let
            val earlyClose = closes.hour < EARLY_MORNING_CLOSE_HOUR
            val day = if (earlyClose && now.toLocalTime() >= closes) now.toLocalDate().plusDays(1) else now.toLocalDate()
            return LocalDateTime.of(day, closes)
        }
        if (restaurant.openingPeriods.isEmpty()) return null
        val activeClose = (0L..1L).asSequence().flatMap { daysAgo ->
            val date = now.toLocalDate().minusDays(daysAgo)
            restaurant.openingPeriods.asSequence()
                .filter { it.openDayOfWeek == date.dayOfWeek.value }
                .mapNotNull { period ->
                    val opensAt = LocalDateTime.of(date, minuteOfDay(period.openMinuteOfDay))
                    val closeDays = (period.closeDayOfWeek - period.openDayOfWeek + 7) % 7
                    val closeDate = date.plusDays(
                        if (closeDays == 0 && period.closeMinuteOfDay <= period.openMinuteOfDay) 1 else closeDays.toLong()
                    )
                    val closesAt = LocalDateTime.of(closeDate, minuteOfDay(period.closeMinuteOfDay))
                    closesAt.takeIf { now >= opensAt && now < closesAt }
                }
        }.minOrNull()
        // Outside every opening period: report as closed.
        return activeClose ?: now
    }

    /** Start of the current business day: the restaurant's most recent closing time (6 AM if unknown). */
    fun businessDayStartMillis(
        restaurant: Restaurant?,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = HONG_KONG
    ): Long {
        val now = Instant.ofEpochMilli(nowMillis).atZone(zoneId).toLocalDateTime()
        val dailyClose = when {
            restaurant == null -> null
            restaurant.id == DemoData.LATE_DEMO_RESTAURANT_ID -> DemoData.LATE_DEMO_CLOSING_TIME
            restaurant.hasFixedDemoHours -> DemoData.PARTNER_DEMO_CLOSING_TIME
            else -> restaurant.closingTime
        }?.let { runCatching { LocalTime.parse(it) }.getOrNull() }
        val lastClose = if (dailyClose != null) {
            val today = LocalDateTime.of(now.toLocalDate(), dailyClose)
            if (today > now) today.minusDays(1) else today
        } else {
            restaurant?.openingPeriods.orEmpty().flatMap { period ->
                (0L..8L).map { daysAgo ->
                    val openDate = now.toLocalDate().minusDays(daysAgo)
                    val closeDays = (period.closeDayOfWeek - period.openDayOfWeek + 7) % 7
                    val sameDayWrap = closeDays == 0 && period.closeMinuteOfDay <= period.openMinuteOfDay
                    val closeDate = openDate.plusDays(if (sameDayWrap) 1 else closeDays.toLong())
                    openDate to LocalDateTime.of(closeDate, minuteOfDay(period.closeMinuteOfDay))
                }.filter { (date, close) -> date.dayOfWeek.value == period.openDayOfWeek && close <= now }
                    .map { it.second }
            }.maxOrNull()
        }
        val start = lastClose ?: LocalDateTime.of(now.toLocalDate(), LocalTime.of(Ticket.BUSINESS_DAY_START_HOUR, 0))
            .let { if (now < it) it.minusDays(1) else it }
        return start.atZone(zoneId).toInstant().toEpochMilli()
    }

    private fun minuteOfDay(minutes: Int) = LocalTime.of((minutes / 60) % 24, minutes % 60)
}

internal fun formatClock(time: LocalTime): String =
    time.format(DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH))
