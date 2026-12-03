package hk.hkucs.qline

import android.Manifest
import android.content.pm.PackageManager
import android.location.Location
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import java.util.Locale
import java.util.UUID

private const val MAX_LOCATION_AGE_MILLIS = 2 * 60 * 1000L

// Report caps. Keep these in sync with the limits in firestore.rules (validTotalsWrite).
internal const val MAX_REPORTS_PER_DAY = 10L
internal const val MAX_REPORTS_PER_WEEK = 30L
private const val HK_UTC_OFFSET_MILLIS = 8 * 60 * 60 * 1000L
private const val DAY_MILLIS = 24 * 60 * 60 * 1000L

private class QueueReportCooldownException(val minutesRemaining: Long) : Exception()

private class QueueReportLimitException(val period: String) : Exception()

@Composable
fun QueueReportsPanel(restaurant: Restaurant) {
    val context = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val reports = remember(restaurant.id) {
        mutableStateListOf<QueueReport>().apply {
            addAll(DemoData.reportsFor(restaurant.id))
        }
    }
    val liveReports = remember(restaurant.id) { mutableStateListOf<QueueReport>() }
    var reportLoadError by remember(restaurant.id) { mutableStateOf<String?>(null) }
    var reportsLoaded by remember(restaurant.id) { mutableStateOf(false) }
    var queueLine by remember(restaurant.id) { mutableStateOf("") }
    var currentTicketNumber by remember(restaurant.id) { mutableStateOf("") }
    var ticketNumber by remember(restaurant.id) { mutableStateOf("") }
    var partySize by remember(restaurant.id) { mutableStateOf("") }
    var uploadBusy by remember(restaurant.id) { mutableStateOf(false) }
    var message by remember(restaurant.id) { mutableStateOf<String?>(null) }
    var confirmsQueueReset by remember(restaurant.id) { mutableStateOf(false) }
    var reportClockMillis by remember(restaurant.id) {
        mutableLongStateOf(System.currentTimeMillis())
    }
    val locationClient = remember(context) {
        LocationServices.getFusedLocationProviderClient(context)
    }
    val reportUserId = FirebaseAuth.getInstance().currentUser?.uid
    val moderation = rememberModeration(reportUserId)
    val suspension = suspensionMessage(moderation)
    val visibleReports = reportsForCurrentBusinessSession(
        reports,
        restaurant.openingPeriods,
        reportClockMillis
    )
    val visibleLiveReports = reportsForCurrentBusinessSession(
        liveReports,
        restaurant.openingPeriods,
        reportClockMillis
    )
    val enteredCurrentNumber = currentTicketNumber.toLongOrNull()
    val enteredTicketNumber = ticketNumber.toLongOrNull()
    val requiresQueueReset = if (
        reportUserId != null && enteredCurrentNumber != null && enteredTicketNumber != null
    ) {
        queueReportRequiresReset(
            visibleLiveReports,
            reportUserId,
            queueLine,
            enteredCurrentNumber,
            enteredTicketNumber
        )
    } else {
        false
    }

    LaunchedEffect(restaurant.id) {
        reportClockMillis = System.currentTimeMillis()
        while (true) {
            delay(60_000)
            reportClockMillis = System.currentTimeMillis()
        }
    }

    fun saveReport(report: QueueReport) {
        val uid = report.userId
        val isQueueReset = report.isQueueReset
        val reportId = UUID.randomUUID().toString()
        val firestore = FirebaseFirestore.getInstance()
        val reportRef = firestore.collection("queueReports").document(reportId)
        val rateLimitRef = firestore.collection("queueReportRateLimits")
            .document(uid)
            .collection("restaurants")
            .document(restaurant.id)
        val totalsRef = firestore.collection("queueReportRateLimits")
            .document(uid)
            .collection("totals")
            .document("current")
        val verifiedReport = reportToVerify(liveReports.toList(), report, System.currentTimeMillis())
        val verdictRef = verifiedReport?.let { firestore.collection("reportVerdicts").document(it.id) }

        firestore.runTransaction { transaction ->
            val rateLimit = transaction.get(rateLimitRef)
            val existingVerdict = verdictRef?.let(transaction::get)
            val totals = transaction.get(totalsRef)
            val lastReportedAt = rateLimit.getTimestamp("lastReportedAt")
            if (lastReportedAt != null) {
                val remainingMillis =
                    QUEUE_REPORT_COOLDOWN_MILLIS -
                        (System.currentTimeMillis() - lastReportedAt.toDate().time)
                if (remainingMillis > 0) {
                    throw QueueReportCooldownException(
                        (remainingMillis + 59_999L) / 60_000L
                    )
                }
            }

            // Daily and weekly caps, counted by Hong Kong day (must match firestore.rules).
            val hkNowMillis = System.currentTimeMillis() + HK_UTC_OFFSET_MILLIS
            val dayKey = Math.floorDiv(hkNowMillis, DAY_MILLIS)
            val weekKey = Math.floorDiv(dayKey + 3, 7L)
            val dayCount =
                if (totals.getLong("dayKey") == dayKey) (totals.getLong("dayCount") ?: 0L) else 0L
            val weekCount =
                if (totals.getLong("weekKey") == weekKey) (totals.getLong("weekCount") ?: 0L) else 0L
            if (dayCount >= MAX_REPORTS_PER_DAY) throw QueueReportLimitException("today")
            if (weekCount >= MAX_REPORTS_PER_WEEK) throw QueueReportLimitException("this week")

            transaction.set(
                reportRef,
                report.toMap() + ("createdAt" to FieldValue.serverTimestamp())
            )
            if (verifiedReport != null && verdictRef != null && existingVerdict?.exists() == false) {
                transaction.set(verdictRef, createVerdictData(verifiedReport, report, reportId))
            }
            transaction.set(
                rateLimitRef,
                mapOf(
                    "reportId" to reportId,
                    "lastReportedAt" to FieldValue.serverTimestamp()
                )
            )
            transaction.set(
                totalsRef,
                mapOf(
                    "reportId" to reportId,
                    "dayKey" to dayKey,
                    "dayCount" to dayCount + 1,
                    "weekKey" to weekKey,
                    "weekCount" to weekCount + 1
                )
            )
            true
        }.addOnSuccessListener {
            uploadBusy = false
            queueLine = ""
            currentTicketNumber = ""
            ticketNumber = ""
            partySize = ""
            confirmsQueueReset = false
            message = "Queue report shared."
        }.addOnFailureListener { exception ->
            uploadBusy = false
            message = when (exception) {
                is QueueReportCooldownException ->
                    "You can report this restaurant again in about ${exception.minutesRemaining} minutes."
                is QueueReportLimitException ->
                    "You've reached the report limit for ${exception.period}. Try again later."
                else ->
                    "Could not save your report: ${exception.localizedMessage ?: "try again."}"
            }
        }
    }

    fun shareReport(uid: String, isQueueReset: Boolean) {
        val draft = QueueReport(
            restaurantId = restaurant.id,
            userId = uid,
            queueLine = queueLine.trim().uppercase(Locale.ROOT),
            currentTicketNumber = currentTicketNumber.toLongOrNull(),
            ticketNumber = ticketNumber.toLongOrNull(),
            isQueueReset = isQueueReset,
            partySize = partySize.trim().takeIf(String::isNotEmpty)
        )
        scope.launch {
            val verdict = ReportAnomalyChecker.check(BuildConfig.GEMINI_API_KEY, liveReports.toList(), draft)
            if (verdict.suspicious) {
                uploadBusy = false
                message = "This report looks unusual and was not shared. ${verdict.reason.orEmpty()} " +
                    "Check the numbers and try again."
            } else {
                saveReport(draft)
            }
        }
    }
    fun verifyLocationAndShare(isQueueReset: Boolean) {
        val hasFineLocation = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val hasCoarseLocation = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasFineLocation && !hasCoarseLocation) {
            uploadBusy = false
            message = "Allow location access to share a report."
            return
        }

        try {
            locationClient.getCurrentLocation(
                Priority.PRIORITY_HIGH_ACCURACY,
                CancellationTokenSource().token
            ).addOnSuccessListener { location ->
                if (location == null) {
                    uploadBusy = false
                    message = "Could not verify your location. Turn on device location and try again."
                    return@addOnSuccessListener
                }

                val locationAgeMillis = System.currentTimeMillis() - location.time
                if (locationAgeMillis !in 0L..MAX_LOCATION_AGE_MILLIS) {
                    uploadBusy = false
                    message = "Your location is out of date. Try sharing again."
                    return@addOnSuccessListener
                }
                if (!location.hasAccuracy() ||
                    !location.accuracy.isFinite() ||
                    location.accuracy > MAX_QUEUE_REPORT_LOCATION_ACCURACY_METERS
                ) {
                    uploadBusy = false
                    message = "Turn on precise location to verify you are near the restaurant."
                    return@addOnSuccessListener
                }

                val distance = FloatArray(1)
                Location.distanceBetween(
                    location.latitude,
                    location.longitude,
                    restaurant.latitude,
                    restaurant.longitude,
                    distance
                )
                if (!isWithinQueueReportRadius(distance[0].toDouble(), location.accuracy)) {
                    uploadBusy = false
                    message = "You must be within 250 m of the restaurant to share a report."
                    return@addOnSuccessListener
                }

                val uid = FirebaseAuth.getInstance().currentUser?.uid
                if (uid == null) {
                    uploadBusy = false
                    message = "Sign in before sharing a queue report."
                } else {
                    shareReport(uid, isQueueReset)
                }
            }.addOnFailureListener { exception ->
                uploadBusy = false
                message = "Could not verify your location: ${exception.localizedMessage ?: "try again."}"
            }
        } catch (_: SecurityException) {
            uploadBusy = false
            message = "Location permission is needed to share a report."
        }
    }

    var pendingFlag by remember(restaurant.id) { mutableStateOf<QueueReport?>(null) }
    var flagBusy by remember(restaurant.id) { mutableStateOf(false) }

    fun verifyNearAndFlag(report: QueueReport) {
        val uid = FirebaseAuth.getInstance().currentUser?.uid
        if (uid == null) {
            message = "Sign in before flagging a report."
            return
        }
        val granted = listOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ).any { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }
        if (!granted) {
            message = "Allow location access to flag a report."
            return
        }
        flagBusy = true
        try {
            locationClient.getCurrentLocation(
                Priority.PRIORITY_HIGH_ACCURACY,
                CancellationTokenSource().token
            ).addOnSuccessListener { location ->
                val distance = FloatArray(1)
                val near = !restaurant.requiresOnSiteReport || (location != null &&
                    System.currentTimeMillis() - location.time in 0L..MAX_LOCATION_AGE_MILLIS &&
                    location.hasAccuracy() &&
                    location.accuracy <= MAX_QUEUE_REPORT_LOCATION_ACCURACY_METERS &&
                    run {
                        Location.distanceBetween(
                            location.latitude, location.longitude,
                            restaurant.latitude, restaurant.longitude, distance
                        )
                        isWithinQueueReportRadius(distance[0].toDouble(), location.accuracy)
                    })
                if (!near) {
                    flagBusy = false
                    message = "You must be within 250 m of the restaurant to flag a report."
                } else {
                    flagReport(report, uid) { result ->
                        flagBusy = false
                        message = result
                    }
                }
            }.addOnFailureListener {
                flagBusy = false
                message = "Could not verify your location: ${it.localizedMessage ?: "try again."}"
            }
        } catch (_: SecurityException) {
            flagBusy = false
            message = "Location permission is needed to flag a report."
        }
    }

    pendingFlag?.let { report ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { pendingFlag = null },
            title = { Text("Flag this report as fake?") },
            text = {
                Text(
                    "Only flag reports you know are wrong. You must be within ${QUEUE_REPORT_RADIUS_METERS.toInt()} m " +
                        "of the restaurant and must have posted a report here yourself. You can't flag your own report. " +
                        "Flags never expire: three different people flagging the same reporter suspends them for 30 days, " +
                        "so false flags are not allowed."
                )
            },
            confirmButton = {
                TextButton(onClick = { pendingFlag = null; verifyNearAndFlag(report) }) { Text("Flag fake") }
            },
            dismissButton = { TextButton(onClick = { pendingFlag = null }) { Text("Cancel") } }
        )
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        if (permissions.values.any { it }) {
            verifyLocationAndShare(requiresQueueReset)
        } else {
            uploadBusy = false
            message = "Allow location access to share a report."
        }
    }

    DisposableEffect(restaurant.id) {
        val registration = FirebaseFirestore.getInstance().collection("queueReports")
            .whereEqualTo("restaurantId", restaurant.id)
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(30)
            .addSnapshotListener { snapshot, exception ->
                if (exception != null) {
                    reportsLoaded = false
                    reportLoadError = "Could not load queue reports: ${exception.localizedMessage ?: "try again."}"
                } else {
                    reportsLoaded = true
                    reportLoadError = null
                    val realReports = snapshot?.documents?.mapNotNull {
                        it.toObject(QueueReport::class.java)
                    }.orEmpty().filter {
                        it.queueLine.isNotBlank() &&
                            it.currentTicketNumber != null &&
                            it.ticketNumber != null
                    }
                    liveReports.clear()
                    liveReports.addAll(realReports)
                    reports.clear()
                    if (realReports.isNotEmpty()) {
                        reports.addAll(realReports)
                    } else {
                        reports.addAll(DemoData.reportsFor(restaurant.id))
                    }
                }
            }
        onDispose { registration.remove() }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Community queue reports", style = MaterialTheme.typography.titleMedium)
        Text(
            when {
                !restaurant.requiresOnSiteReport ->
                    "Try a report from anywhere. Reports for this demo restaurant are shared live with all signed-in users."
                restaurant.isPartner ->
                    "The live queue is managed by this partner. Share on-site ticket progress for extra context."
                else ->
                    "Reports are customer-submitted ticket updates, not an official queue. You must be near the restaurant to report."
            },
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Column(
            Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                "Selected restaurant",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary)
            Text(restaurant.name, style = MaterialTheme.typography.titleLarge)
        }
        OutlinedTextField(
            value = queueLine,
            onValueChange = {
                queueLine = it.take(24)
                confirmsQueueReset = false
            },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Queue line (e.g. A)") },
            singleLine = true
        )
        OutlinedTextField(
            value = partySize,
            onValueChange = { partySize = it.take(12) },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Party size of this line (optional, e.g. 1-2)") },
            singleLine = true
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(
                value = currentTicketNumber,
                onValueChange = {
                    currentTicketNumber = it.filter(Char::isDigit).take(3)
                    confirmsQueueReset = false
                },
                modifier = Modifier.weight(1f),
                label = { Text("Now serving") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
            )
            OutlinedTextField(
                value = ticketNumber,
                onValueChange = {
                    ticketNumber = it.filter(Char::isDigit).take(3)
                    confirmsQueueReset = false
                },
                modifier = Modifier.weight(1f),
                label = { Text("Your ticket") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
            )
        }
        if (requiresQueueReset) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(
                    checked = confirmsQueueReset,
                    onCheckedChange = { confirmsQueueReset = it }
                )
                Text("A reported number is lower than before; confirm the queue restarted.")
            }
        }
        Button(
            onClick = {
                val uid = FirebaseAuth.getInstance().currentUser?.uid
                val currentNumber = currentTicketNumber.toLongOrNull()
                val ownNumber = ticketNumber.toLongOrNull()
                when {
                    uid == null -> message = "Sign in before sharing a queue report."
                    suspension != null -> message = suspension
                    queueLine.isBlank() -> message = "Enter the queue line, such as A or B."
                    currentNumber == null || ownNumber == null ->
                        message = "Enter both the number now being served and your ticket number."
                    currentNumber > ownNumber ->
                        message = "The number being served cannot be higher than your ticket number."
                    !hasValidQueueReportNumbers(currentNumber, ownNumber) ->
                        message = "Ticket numbers must be 10,000 or less, and your ticket must be at least 1."
                    !reportsLoaded ->
                        message = "Could not check previous queue reports. Try again when reports finish loading."
                    requiresQueueReset && !confirmsQueueReset ->
                        message = "Confirm that the queue restarted before sharing a lower number."
                    else -> {
                        uploadBusy = true
                        message = null
                        if (!restaurant.requiresOnSiteReport) {
                            shareReport(uid, requiresQueueReset)
                        } else {
                            val hasFineLocation = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.ACCESS_FINE_LOCATION
                            ) == PackageManager.PERMISSION_GRANTED
                            val hasCoarseLocation = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.ACCESS_COARSE_LOCATION
                            ) == PackageManager.PERMISSION_GRANTED
                            if (hasFineLocation || hasCoarseLocation) {
                                verifyLocationAndShare(requiresQueueReset)
                            } else {
                                locationPermissionLauncher.launch(
                                    arrayOf(
                                        Manifest.permission.ACCESS_FINE_LOCATION,
                                        Manifest.permission.ACCESS_COARSE_LOCATION
                                    )
                                )
                            }
                        }
                    }
                }
            },
            enabled = !uploadBusy && suspension == null,
            modifier = Modifier.fillMaxWidth()
        ) {
            if (uploadBusy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            else Text("Share queue report")
        }
        Text(
            if (restaurant.requiresOnSiteReport) {
                "Reports require location within 250 m. Share the same queue-line label as other customers. " +
                    "One report per restaurant every 15 minutes, up to $MAX_REPORTS_PER_DAY a day and " +
                    "$MAX_REPORTS_PER_WEEK a week."
            } else {
                "No location check for this demo restaurant. Wait estimates need two recent reports on the same queue line."
            },
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall
        )
        suspension?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        message?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        reportUserId?.let { ReporterScoreCard(it) }
        reportLoadError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        if (visibleReports.isEmpty() && reportLoadError == null) {
            Text("No customer reports yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        val estimates = estimateQueueWaits(visibleReports)
        if (estimates.isEmpty()) {
            Text("No recent queue reports to estimate from.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        estimates.forEach { estimate ->
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                shape = RoundedCornerShape(18.dp)
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "LINE ${estimate.queueLine}" +
                                (estimate.partySize?.let { " ($it guests)" } ?: "") + " · TICKETS AHEAD",
                            style = MaterialTheme.typography.labelSmall
                        )
                        Text(
                            estimate.ticketsAhead.toString(),
                            style = MaterialTheme.typography.displayMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                    Column(Modifier.weight(1f)) {
                        Text("EXPECTED WAIT", style = MaterialTheme.typography.labelSmall)
                        Text(
                            estimate.waitMinutes?.let { "~$it min" } ?: "—",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Text(
                            if (estimate.waitMinutes == null) {
                                "Need another report showing progress"
                            } else {
                                "Estimated from ticket progress"
                            },
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }
        if (visibleReports.isNotEmpty()) {
            Text("Recent reports", style = MaterialTheme.typography.titleSmall)
            visibleReports.forEach { report ->
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            report.createdAt?.let { timestamp ->
                                val relativeTime = DateUtils.getRelativeTimeSpanString(
                                    timestamp.toDate().time,
                                    System.currentTimeMillis(),
                                    DateUtils.MINUTE_IN_MILLIS
                                )
                                "Sent $relativeTime"
                            } ?: "Just sent",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            "Line ${report.queueLine}${report.partySize?.takeIf(String::isNotBlank)?.let { " ($it guests)" } ?: ""} · Now serving #${report.currentTicketNumber} · Your ticket #${report.ticketNumber}",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall
                        )
                        if (report.id.isNotBlank()) {
                            Text(
                                (rememberReporterAccuracy(report.userId)?.label() ?: "New reporter") +
                                    (if (rememberReporterAccuracy(report.userId)?.isEstablished == true) "" else " (needs $MIN_JUDGED_FOR_ACCURACY checked reports)"),
                                color = MaterialTheme.colorScheme.primary,
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                    if (report.id.isNotBlank() && reportUserId != null && report.userId != reportUserId) {
                        TextButton(enabled = !flagBusy, onClick = { pendingFlag = report }) {
                            Text("Flag fake")
                        }
                    }
                }
            }
        }
    }
}
