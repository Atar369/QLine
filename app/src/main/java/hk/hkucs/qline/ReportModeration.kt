package hk.hkucs.qline

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import java.text.DateFormat
import java.util.Date

private val firestore get() = FirebaseFirestore.getInstance()

class ReportFlagException(message: String) : Exception(message)

/** A reporter's overall accuracy plus how many confirmed reports count toward this month's reward. */
data class ReporterRecord(val accuracy: ReporterAccuracy, val rewardableThisMonth: Int)

/** Live view of a reporter's verified-accuracy record. */
@Composable
fun rememberReporterAccuracy(reporterId: String?): ReporterAccuracy? {
    var accuracy by remember(reporterId) { mutableStateOf<ReporterAccuracy?>(null) }
    DisposableEffect(reporterId) {
        if (reporterId.isNullOrBlank()) return@DisposableEffect onDispose { }
        val registration = firestore.collection("reportVerdicts")
            .whereEqualTo("reporterId", reporterId)
            .limit(100)
            .addSnapshotListener { snapshot, _ ->
                accuracy = snapshot?.documents
                    ?.mapNotNull { it.toObject(ReportVerdict::class.java) }
                    ?.let(::reporterAccuracy)
            }
        onDispose { registration.remove() }
    }
    return accuracy
}

/** Live accuracy plus the capped, this-month count used for reward tiers. */
@Composable
fun rememberReporterRecord(reporterId: String?): ReporterRecord? {
    var record by remember(reporterId) { mutableStateOf<ReporterRecord?>(null) }
    DisposableEffect(reporterId) {
        if (reporterId.isNullOrBlank()) return@DisposableEffect onDispose { }
        val registration = firestore.collection("reportVerdicts")
            .whereEqualTo("reporterId", reporterId)
            .limit(100)
            .addSnapshotListener { snapshot, _ ->
                record = snapshot?.documents
                    ?.mapNotNull { it.toObject(ReportVerdict::class.java) }
                    ?.let { ReporterRecord(reporterAccuracy(it), rewardableVerdicts(it).size) }
            }
        onDispose { registration.remove() }
    }
    return record
}

@Composable
fun rememberModeration(userId: String?): UserModeration? {
    var moderation by remember(userId) { mutableStateOf<UserModeration?>(null) }
    DisposableEffect(userId) {
        if (userId.isNullOrBlank()) return@DisposableEffect onDispose { }
        val registration = firestore.collection("userModeration").document(userId)
            .addSnapshotListener { snapshot, _ -> moderation = snapshot?.toObject(UserModeration::class.java) }
        onDispose { registration.remove() }
    }
    return moderation
}

fun createVerdictData(previous: QueueReport, newReport: QueueReport, verifierReportId: String) = mapOf(
    "reportId" to previous.id,
    "reporterId" to previous.userId,
    "verifierId" to newReport.userId,
    "verifierReportId" to verifierReportId,
    "restaurantId" to newReport.restaurantId,
    "consistent" to isConsistent(previous, newReport),
    "createdAt" to FieldValue.serverTimestamp()
)

/**
 * Flags a report as fake. Three distinct flaggers suspend the reporter for [SUSPENSION_DAYS] days.
 */
fun flagReport(report: QueueReport, flaggerId: String, callback: (String) -> Unit) {
    val flagRef = firestore.collection("reportFlags").document("${report.id}_$flaggerId")
    val moderationRef = firestore.collection("userModeration").document(report.userId)
    firestore.runTransaction { transaction ->
        val moderation = transaction.get(moderationRef).toObject(UserModeration::class.java) ?: UserModeration()
        if (moderation.isSuspended()) throw ReportFlagException("This reporter is already suspended.")
        if (flaggerId in moderation.flaggerIds) {
            throw ReportFlagException("You already flagged this reporter.")
        }
        val flaggers = moderation.flaggerIds + flaggerId
        val suspend = flaggers.size >= FLAGS_BEFORE_SUSPENSION
        transaction.set(
            flagRef,
            mapOf(
                "reportId" to report.id,
                "reportUserId" to report.userId,
                "flaggerId" to flaggerId,
                "restaurantId" to report.restaurantId,
                "createdAt" to FieldValue.serverTimestamp()
            )
        )
        transaction.set(
            moderationRef,
            mapOf(
                "flaggerIds" to if (suspend) emptyList() else flaggers,
                "strikes" to if (suspend) moderation.strikes + 1 else moderation.strikes,
                "suspendedUntil" to if (suspend) {
                    Timestamp(Date(System.currentTimeMillis() + SUSPENSION_DAYS * 24L * 60 * 60 * 1000))
                } else {
                    moderation.suspendedUntil
                },
                "lastFlagId" to "${report.id}_$flaggerId"
            )
        )
        null
    }.addOnSuccessListener { callback("Thanks. The report was flagged for review.") }
        .addOnFailureListener {
            callback(
                if (it is ReportFlagException) it.message.orEmpty()
                else "Could not flag the report: ${it.localizedMessage ?: "try again."}"
            )
        }
}

@Composable
fun ReporterScoreCard(uid: String) {
    val record = rememberReporterRecord(uid) ?: ReporterRecord(ReporterAccuracy(0, 0), 0)
    val accuracy = record.accuracy
    val unlocked = ReportRewards.unlocked(accuracy, record.rewardableThisMonth)
    val next = ReportRewards.nextTier(record.rewardableThisMonth)
    val moderation = rememberModeration(uid)
    val flagCount = moderation?.flaggerIds?.size ?: 0
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        shape = RoundedCornerShape(18.dp)
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Your reporter score", style = MaterialTheme.typography.titleSmall)
            Text(accuracy.label())
            suspensionMessage(moderation)?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            if (flagCount > 0 && moderation?.isSuspended() != true) {
                Text(
                    "Warning: $flagCount of $FLAGS_BEFORE_SUSPENSION customers have flagged your reports as fake. " +
                        "At $FLAGS_BEFORE_SUSPENSION you can't report for $SUSPENSION_DAYS days. Flags don't expire; " +
                        "only report real queue numbers.",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall
                )
            }
            if ((moderation?.strikes ?: 0L) > 0L) {
                Text("Past suspensions: ${moderation?.strikes}", style = MaterialTheme.typography.bodySmall)
            }
            if (!accuracy.isEstablished) {
                Text(
                    "New reporters need $MIN_JUDGED_FOR_ACCURACY reports checked by other customers " +
                        "before an accuracy score (and rewards) can apply. ${accuracy.judged}/$MIN_JUDGED_FOR_ACCURACY so far.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
            if (record.rewardableThisMonth > 0) {
                Text(
                    "${record.rewardableThisMonth} confirmed reports counted this month",
                    style = MaterialTheme.typography.bodySmall
                )
            }
            unlocked?.let {
                Text(
                    "🎟 ${it.title}: ${ReportRewards.couponCode(uid, it)}",
                    style = MaterialTheme.typography.bodySmall
                )
            }
            next?.let {
                Text(
                    "Next reward: ${it.title} at ${it.requiredVerified} confirmed reports this month " +
                        "(needs ${ReportRewards.MIN_ACCURACY_PERCENT}%+ accuracy). " +
                        "Rewards reset monthly; max HK$20 per month.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}

fun suspensionMessage(moderation: UserModeration?): String? {
    if (moderation?.isSuspended() != true) return null
    val until = DateFormat.getDateInstance(DateFormat.MEDIUM).format(moderation.suspendedUntil!!.toDate())
    return "Reporting is paused until $until after several customers flagged your reports as fake."
}
