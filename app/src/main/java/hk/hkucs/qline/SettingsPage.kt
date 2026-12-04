package hk.hkucs.qline

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
private fun SettingsSection(title: String, lines: List<String>, highlight: Boolean = false) {
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (highlight) MaterialTheme.colorScheme.secondaryContainer
            else MaterialTheme.colorScheme.surfaceVariant
        ),
        shape = RoundedCornerShape(18.dp)
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            lines.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) }
        }
    }
}

/** Settings and rules page for both customers and restaurant staff. Values come from the real constants. */
@Composable
fun SettingsPage(email: String?, isStaff: Boolean, onSignOut: () -> Unit) {
    val context = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("Settings & rules", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        SettingsSection(
            "Account",
            listOf(
                "Signed in as ${if (email.isNullOrBlank()) "demo account" else email}",
                if (isStaff) "Role: restaurant staff" else "Role: customer"
            )
        )
        if (isStaff) {
            SettingsSection(
                "Queue rules (restaurant)",
                listOf(
                    "Staff simply call the next ticket; there is no no-show button.",
                    "A called customer should arrive within ${Ticket.SEAT_HOLD_MINUTES} minutes to keep their seat.",
                    "A called ticket expires ${Ticket.CALLED_GRACE_MINUTES} minutes after the call and the guest must rejoin.",
                    "New walk-in tickets stop ${QueueSchedule.DEFAULT_STOP_MINUTES_BEFORE_CLOSE} minutes before closing.",
                    "Tickets reset when the restaurant closes; numbers go up to ${Ticket.MAX_TICKET_NUMBER}.",
                    "Minutes per guest is tuned automatically from how quickly you call tickets."
                )
            )
        }
        SettingsSection(
            "How reporting works",
            listOf(
                "Share the number being served and your own ticket while within ${QUEUE_REPORT_RADIUS_METERS.toInt()} m of the restaurant.",
                "One report per restaurant every ${QUEUE_REPORT_COOLDOWN_MILLIS / 60_000L} minutes; " +
                    "max $MAX_REPORTS_PER_DAY a day and $MAX_REPORTS_PER_WEEK a week.",
                "If a number goes backwards you must confirm the queue restarted.",
                "Your location is checked on your phone and is not stored."
            )
        )
        SettingsSection(
            "How your marks are counted",
            listOf(
                "A later report from a different customer on the same line within ${REPORT_VERDICT_WINDOW_MILLIS / 3_600_000L} hours " +
                    "checks yours. If it is the same number or further along, yours counts as consistent.",
                "Accuracy = consistent reports / checked reports. It needs $MIN_JUDGED_FOR_ACCURACY checked reports to start.",
                "Only consistent reports from this calendar month count towards rewards.",
                "Anti-farming caps: $MAX_REWARDED_PER_RESTAURANT_PER_DAY per restaurant per day, " +
                    "$MAX_REWARDED_PER_VERIFIER_PER_DAY per verifying customer per day, $MAX_REWARDED_PER_WEEK per week."
            )
        )
        SettingsSection(
            "Reward tiers",
            ReportRewards.tiers.map { "${it.requiredVerified} confirmed reports in a month: ${it.title}" } +
                listOf(
                    "You need ${ReportRewards.MIN_ACCURACY_PERCENT}%+ accuracy to unlock a tier.",
                    "Only your highest tier counts, so rewards are at most HK$20 a month, and reset monthly."
                ),
            highlight = true
        )
        SettingsSection(
            "Fake and abnormal reports",
            listOf(
                "Reports are screened before saving. Impossible jumps (the serving number moving faster than about " +
                    "${MAX_PLAUSIBLE_TICKETS_PER_MINUTE.toInt()} tickets a minute) or a queue over " +
                    "$MAX_PLAUSIBLE_QUEUE_LENGTH tickets long are blocked.",
                "When an AI key is configured, Gemini also checks each report against recent ones. " +
                    "If the AI is unavailable, your report is still accepted.",
                "Customers near a restaurant can flag a report as fake. $FLAGS_BEFORE_SUSPENSION different flags suspend " +
                    "the reporter for $SUSPENSION_DAYS days. Flags don't expire."
            ),
            highlight = true
        )
        SettingsSection(
            "About ratings",
            listOf("Star ratings come from Google Places. QLine does not collect its own ratings.")
        )
        SettingsSection(
            "Restaurant partnership",
            listOf(
                "Partners are onboarded by the QLine team, not self-registered.",
                "Email us your restaurant name, address, opening hours, the party-size lines you want " +
                    "(A/B/C), average minutes per party and a staff contact email. We create your staff account."
            )
        )
        OutlinedButton(
            onClick = {
                val body = "Restaurant name:\nAddress:\nOpening hours:\nParty-size lines (A/B/C ranges):\n" +
                    "Average minutes per party:\nStaff contact email:\n"
                val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:")).apply {
                    putExtra(Intent.EXTRA_EMAIL, arrayOf("qline@example.com"))
                    putExtra(Intent.EXTRA_SUBJECT, "QLine partnership request")
                    putExtra(Intent.EXTRA_TEXT, body)
                }
                runCatching { context.startActivity(intent) }
            },
            Modifier.fillMaxWidth()
        ) { Text("Become a partner (email us)") }
        OutlinedButton(onClick = onSignOut, Modifier.fillMaxWidth()) { Text("Sign out") }
    }
}
