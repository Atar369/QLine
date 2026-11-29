package hk.hkucs.qline

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FirebaseFirestore
import java.time.format.TextStyle
import java.util.Locale

@Composable
fun StaffDashboard(restaurantId: String) {
    var logs by remember(restaurantId) { mutableStateOf<List<ServiceLog>>(emptyList()) }
    var error by remember(restaurantId) { mutableStateOf<String?>(null) }
    DisposableEffect(restaurantId) {
        val since = Timestamp(java.util.Date(System.currentTimeMillis() - 8L * 24 * 60 * 60 * 1000))
        val registration = FirebaseFirestore.getInstance().collection("serviceLogs")
            .whereEqualTo("restaurantId", restaurantId)
            .addSnapshotListener { snapshot, exception ->
                if (exception != null) {
                    error = "Could not load dashboard: ${exception.localizedMessage ?: "try again."}"
                } else {
                    error = null
                    logs = snapshot?.documents?.mapNotNull { it.toObject(ServiceLog::class.java) }
                        ?.filter { log -> log.calledAt?.let { it >= since } == true }.orEmpty()
                }
            }
        onDispose { registration.remove() }
    }
    val stats = buildDashboardStats(logs)

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("Dashboard", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatCard("SERVED TODAY", stats.servedToday.toString(), Modifier.weight(1f))
            StatCard("LAST 7 DAYS", stats.servedLast7Days.toString(), Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatCard("AVG WAIT TODAY", stats.averageWaitToday?.let { "$it min" } ?: "—", Modifier.weight(1f))
            StatCard("AVG WAIT 7 DAYS", stats.averageWait7Days?.let { "$it min" } ?: "—", Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatCard("AVG PARTY SIZE", stats.averagePartySize?.let { "%.1f".format(it) } ?: "—", Modifier.weight(1f))
            StatCard(
                "BUSIEST HOUR",
                stats.busiestHour?.let { "%02d:00".format(it) } ?: "—",
                Modifier.weight(1f)
            )
        }
        BarChartCard(
            "Arrivals by hour (7 days)",
            stats.arrivalsByHour.withIndex().filter { it.index in 8..23 }
                .map { (if (it.index % 3 == 0) "%02d".format(it.index) else "") to it.value }
        )
        BarChartCard(
            "Guests called per day",
            stats.servedPerDay.map { (day, count) ->
                day.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.ENGLISH).take(2) to count
            }
        )
        if (stats.servedTodayByLine.size > 1) {
            Text(
                "Today by line: " + stats.servedTodayByLine.entries.joinToString(" · ") { "Line ${it.key} ${it.value}" },
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun StatCard(label: String, value: String, modifier: Modifier) {
    Column(
        modifier.background(Color.White, RoundedCornerShape(16.dp)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = Color(0xFF79776F))
        Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun BarChartCard(title: String, bars: List<Pair<String, Int>>) {
    val max = (bars.maxOfOrNull { it.second } ?: 0).coerceAtLeast(1)
    Card(colors = CardDefaults.cardColors(containerColor = Color(0xFFFFFCF7)), shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            Row(
                Modifier.fillMaxWidth().height(110.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                bars.forEach { (_, value) ->
                    Box(
                        Modifier.weight(1f)
                            .height((100f * value / max).coerceAtLeast(if (value > 0) 4f else 1f).dp)
                            .background(Color(0xFF28664E), RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                    )
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                bars.forEach { (label, _) ->
                    Text(label, Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = Color(0xFF79776F), maxLines = 1, softWrap = false)
                }
            }
        }
    }
}
