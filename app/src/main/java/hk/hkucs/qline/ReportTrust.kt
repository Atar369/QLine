package hk.hkucs.qline

import com.google.firebase.Timestamp
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.IsoFields
import java.util.Locale
import kotlin.math.roundToInt

internal const val REPORT_VERDICT_WINDOW_MILLIS = 2 * 60 * 60 * 1000L
internal const val FLAGS_BEFORE_SUSPENSION = 3
internal const val SUSPENSION_DAYS = 30L
internal const val MIN_JUDGED_FOR_ACCURACY = 3

// Reward anti-farming caps (counted per calendar month, Hong Kong time).
internal const val MAX_REWARDED_PER_RESTAURANT_PER_DAY = 3
internal const val MAX_REWARDED_PER_VERIFIER_PER_DAY = 2
internal const val MAX_REWARDED_PER_WEEK = 15

private val HK_ZONE: ZoneId = ZoneId.of("Asia/Hong_Kong")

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
 * Consistent verdicts that count toward this month's reward tier. Applies caps so reports from
 * one restaurant, one verifier or one week cannot be farmed:
 *  - max [MAX_REWARDED_PER_RESTAURANT_PER_DAY] per restaurant per day
 *  - max [MAX_REWARDED_PER_VERIFIER_PER_DAY] per verifying customer per day
 *  - max [MAX_REWARDED_PER_WEEK] per ISO week
 * Only verdicts created in the current Hong Kong calendar month are counted.
 */
internal fun rewardableVerdicts(
    verdicts: List<ReportVerdict>,
    nowMillis: Long = System.currentTimeMillis()
): List<ReportVerdict> {
    val thisMonth = YearMonth.from(Instant.ofEpochMilli(nowMillis).atZone(HK_ZONE))
    val perRestaurant = HashMap<Pair<String, LocalDate>, Int>()
    val perVerifier = HashMap<Pair<String, LocalDate>, Int>()
    val perWeek = HashMap<Pair<Int, Int>, Int>()

    return verdicts
        .filter { it.consistent && it.createdAt != null }
        .sortedBy { it.createdAt!!.toDate().time }
        .filter { verdict ->
            val day = Instant.ofEpochMilli(verdict.createdAt!!.toDate().time)
                .atZone(HK_ZONE)
                .toLocalDate()
            if (YearMonth.from(day) != thisMonth) return@filter false

            val restaurantKey = verdict.restaurantId to day
            val verifierKey = verdict.verifierId to day
            val weekKey = day.get(IsoFields.WEEK_BASED_YEAR) to
                day.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)

            if ((perRestaurant[restaurantKey] ?: 0) >= MAX_REWARDED_PER_RESTAURANT_PER_DAY ||
                (perVerifier[verifierKey] ?: 0) >= MAX_REWARDED_PER_VERIFIER_PER_DAY ||
                (perWeek[weekKey] ?: 0) >= MAX_REWARDED_PER_WEEK
            ) {
                return@filter false
            }
            perRestaurant[restaurantKey] = (perRestaurant[restaurantKey] ?: 0) + 1
            perVerifier[verifierKey] = (perVerifier[verifierKey] ?: 0) + 1
            perWeek[weekKey] = (perWeek[weekKey] ?: 0) + 1
            true
        }
}

/**
 * A report is consistent when a later report on the same line, from another customer within two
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

    /**
     * The single highest tier reached this month, so rewards are worth at most HK$20 a month.
     * Accuracy uses all checked reports; [rewardableThisMonth] is the capped monthly count.
     */
    fun unlocked(accuracy: ReporterAccuracy, rewardableThisMonth: Int): RewardTier? =
        if (accuracy.isEstablished && accuracy.percent >= MIN_ACCURACY_PERCENT) {
            tiers.lastOrNull { rewardableThisMonth >= it.requiredVerified }
        } else {
            null
        }

    fun nextTier(rewardableThisMonth: Int): RewardTier? =
        tiers.firstOrNull { rewardableThisMonth < it.requiredVerified }

    fun couponCode(
        userId: String,
        tier: RewardTier,
        month: YearMonth = YearMonth.now(HK_ZONE)
    ): String =
        "QL${tier.requiredVerified}-${userId.takeLast(6).uppercase(Locale.ROOT)}-" +
            "${month.year}${"%02d".format(month.monthValue)}"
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
