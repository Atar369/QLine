package hk.hkucs.qline

import com.google.firebase.Timestamp
import com.google.firebase.firestore.FieldValue

data class Ticket(
    val queueId: String = "",
    val number: Long = 0,
    val userId: String = "",
    val status: String = WAITING,
    val queueLine: String = Queue.DEFAULT_LINE,
    val partySize: Long = 2,
    val joinedAt: Timestamp? = null,
    val calledAt: Timestamp? = null
) {
    fun toMap() = mapOf(
        "queueId" to queueId,
        "number" to number,
        "userId" to userId,
        "status" to status,
        "queueLine" to queueLine,
        "partySize" to partySize,
        "joinedAt" to (joinedAt ?: FieldValue.serverTimestamp())
    )

    // A called ticket stays visible for the grace period; after that the guest must rejoin.
    fun isMissed(nowMillis: Long = System.currentTimeMillis()): Boolean {
        val called = calledAt?.toDate()?.time ?: return false
        return status == CALLED && nowMillis >= called + CALLED_GRACE_MINUTES * 60_000L
    }

    // Tickets reset daily: anything issued before the current business day began (6 AM Hong Kong time) is stale.
    fun isStale(nowMillis: Long = System.currentTimeMillis()): Boolean {
        val joined = joinedAt?.toDate()?.time ?: return false
        val zone = QueueSchedule.HONG_KONG
        val now = java.time.Instant.ofEpochMilli(nowMillis).atZone(zone)
        var dayStart = now.toLocalDate().atTime(BUSINESS_DAY_START_HOUR, 0).atZone(zone)
        if (now.isBefore(dayStart)) dayStart = dayStart.minusDays(1)
        return joined < dayStart.toInstant().toEpochMilli()
    }

    companion object {
        const val BUSINESS_DAY_START_HOUR = 6
        const val WAITING = "WAITING"
        const val CALLED = "CALLED"
        const val DONE = "DONE"
        const val CANCELLED = "CANCELLED"
        const val MIN_PARTY_SIZE = 1L
        const val MAX_PARTY_SIZE = 10L
        const val CALLED_GRACE_MINUTES = 10L
    }
}