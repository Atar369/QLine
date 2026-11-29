package hk.hkucs.qline

import com.google.firebase.Timestamp
import java.util.Locale
import kotlin.math.roundToInt

internal const val REPORT_VERDICT_WINDOW_MILLIS = 4 * 60 * 60 * 1000L
internal const val FLAGS_BEFORE_SUSPENSION = 3
internal const val SUSPENSION_DAYS = 30L
internal const val MIN_JUDGED_FOR_ACCURACY = 3

/** A later report by another customer that confirmed (or contradicted) an earlier one. */
data class ReportVerdict(
    val reportId: String = "",
    val reporterId: String = "",
    val verifierId: String = "",
    val verifierReportId: String = "",
    val restaurantId: String = "",
    val consistent: Boolean = false,
    val createdAt: Timestamp? = null
)

data class ReporterAccuracy(val consistent: Int, val judged: Int) {
    val percent: Int get() = if (judged == 0) 0 else (consistent * 100.0 / judged).roundToInt()
    val isEstablished: Boolean get() = judged >= MIN_JUDGED_FOR_ACCURACY

    fun label(): String =
        if (isEstablished) "$percent% accurate · $judged checked" else "New reporter"
}

fun reporterAccuracy(verdicts: List<ReportVerdict>) =
    ReporterAccuracy(verdicts.count { it.consistent }, verdicts.size)

/**
 * A report is consistent when a later report on the same line, from another customer within four
 * hours, shows the queue at the same number or further along. Restart reports cannot be judged.
 */
internal fun isEligibleForVerdict(
    earlier: QueueReport,
    later: QueueReport,
    laterMillis: Long
): Boolean {
    val earlierMillis = earlier.createdAt?.toDate()?.time ?: return false
    return earlier.userId != later.userId &&
        earlier.restaurantId == later.restaurantId &&
        normalizedLine(earlier.queueLine) == normalizedLine(later.queueLine) &&
        !later.isQueueReset &&
        earlier.currentTicketNumber != null &&
        later.currentTicketNumber != null &&
        laterMillis - earlierMillis in 0 until REPORT_VERDICT_WINDOW_MILLIS
}

internal fun isConsistent(earlier: QueueReport, later: QueueReport): Boolean =
    (later.currentTicketNumber ?: 0L) >= (earlier.currentTicketNumber ?: Long.MAX_VALUE)

internal fun reportToVerify(
    recentReports: List<QueueReport>,
    newReport: QueueReport,
    nowMillis: Long
): QueueReport? = recentReports
    .filter { it.id.isNotBlank() && isEligibleForVerdict(it, newReport, nowMillis) }
    .maxByOrNull { it.createdAt?.toDate()?.time ?: Long.MIN_VALUE }

private fun normalizedLine(line: String) = line.trim().uppercase(Locale.ROOT)

data class RewardTier(val requiredVerified: Int, val title: String)

object ReportRewards {
    const val MIN_ACCURACY_PERCENT = 70
    val tiers = listOf(
        RewardTier(10, "HK$5 dining coupon"),
        RewardTier(30, "HK$10 dining coupon"),
        RewardTier(60, "HK$20 dining coupon")
    )

    fun unlocked(accuracy: ReporterAccuracy): List<RewardTier> =
        if (accuracy.isEstablished && accuracy.percent >= MIN_ACCURACY_PERCENT) {
            tiers.filter { accuracy.consistent >= it.requiredVerified }
        } else {
            emptyList()
        }

    fun nextTier(accuracy: ReporterAccuracy): RewardTier? =
        tiers.firstOrNull { accuracy.consistent < it.requiredVerified }

    fun couponCode(userId: String, tier: RewardTier): String =
        "QL${tier.requiredVerified}-${userId.takeLast(6).uppercase(Locale.ROOT)}"
}

data class UserModeration(
    val flaggerIds: List<String> = emptyList(),
    val strikes: Long = 0,
    val suspendedUntil: Timestamp? = null,
    val lastFlagId: String = ""
) {
    fun isSuspended(nowMillis: Long = System.currentTimeMillis()): Boolean =
        suspendedUntil?.toDate()?.time?.let { it > nowMillis } ?: false
}
