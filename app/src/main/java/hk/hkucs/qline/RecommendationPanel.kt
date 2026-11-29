package hk.hkucs.qline

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.google.android.gms.maps.model.LatLng
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

private val DistanceChoices = listOf(500, 1_000, 2_000, 4_000)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RecommendationPanel(
    restaurants: List<Restaurant>,
    center: LatLng,
    onRestaurantSelected: (Restaurant) -> Unit
) {
    var request by remember { mutableStateOf(RecommendationRequest()) }
    var loading by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<RecommendationResult?>(null) }
    var partners by remember { mutableStateOf<List<Recommendation>>(emptyList()) }
    val scope = rememberCoroutineScope()
    val cuisineOptions = restaurants.map { it.foodCategory }.distinct().sortedBy { it.ordinal }

    Card(
        colors = CardDefaults.cardColors(containerColor = Color(0xFFFFFCF7)),
        shape = RoundedCornerShape(20.dp)
    ) {
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("✨ Picked for you", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text("Tell us what you feel like and AI will pick from restaurants around the map centre.", color = Color(0xFF79776F))
            Text("Cuisines", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                cuisineOptions.forEach { category ->
                    FilterChip(
                        selected = category.label in request.cuisines,
                        onClick = {
                            request = request.copy(
                                cuisines = if (category.label in request.cuisines) request.cuisines - category.label
                                else request.cuisines + category.label
                            )
                        },
                        label = { Text(category.displayLabel) }
                    )
                }
            }
            Text("Distance", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DistanceChoices.forEach { meters ->
                    FilterChip(
                        selected = request.maxDistanceMeters == meters,
                        onClick = { request = request.copy(maxDistanceMeters = meters) },
                        label = { Text(if (meters < 1_000) "$meters m" else "${meters / 1_000} km") }
                    )
                }
            }
            Text("Budget", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(1 to "$", 2 to "$$", 3 to "$$$", 4 to "Any").forEach { (level, label) ->
                    FilterChip(
                        selected = request.maxPriceLevel == level,
                        onClick = { request = request.copy(maxPriceLevel = level) },
                        label = { Text(label) }
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Avoid crowds / short wait", Modifier.weight(1f))
                Switch(
                    checked = request.preferShortWait,
                    onCheckedChange = { request = request.copy(preferShortWait = it) }
                )
            }
            OutlinedTextField(
                value = request.notes,
                onValueChange = { request = request.copy(notes = it.take(200)) },
                label = { Text("Anything else? (e.g. quiet, spicy, with kids)") },
                modifier = Modifier.fillMaxWidth()
            )
            Button(
                onClick = {
                    loading = true
                    scope.launch {
                        val candidates = buildCandidates(restaurants, center)
                        val outcome = AiRecommender.recommend(BuildConfig.GEMINI_API_KEY, candidates, request)
                        result = outcome
                        // Partners get their own labelled section, separate from the AI picks.
                        partners = partnerPicks(
                            candidates,
                            request,
                            excludeIds = outcome.items.map { it.restaurant.id }.toSet()
                        )
                        loading = false
                    }
                },
                enabled = !loading,
                modifier = Modifier.fillMaxWidth().height(50.dp),
                shape = RoundedCornerShape(16.dp)
            ) {
                if (loading) CircularProgressIndicator(Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
                else Text("Recommend for me", fontWeight = FontWeight.SemiBold)
            }
            result?.let { outcome ->
                if (outcome.items.isEmpty()) {
                    Text("Nothing matches within that distance and budget. Try widening them.", color = Color(0xFF79776F))
                } else {
                    outcome.items.forEachIndexed { index, item ->
                        Card(
                            onClick = { onRestaurantSelected(item.restaurant) },
                            colors = CardDefaults.cardColors(containerColor = Color(0xFFE4EFE4)),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Column(Modifier.fillMaxWidth().padding(14.dp)) {
                                Text(
                                    "${index + 1}. ${item.restaurant.name}",
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF292C27)
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(item.reason, color = Color(0xFF292C27))
                            }
                        }
                    }
                    Text(
                        if (outcome.usedAi) "Recommended by Gemini AI"
                        else "Smart suggestions (AI unavailable). Gemini isn't available in some regions such as Hong Kong; try turning on a VPN and refresh.",
                        color = Color(0xFF79776F),
                        style = MaterialTheme.typography.labelSmall
                    )
                    if (partners.isNotEmpty()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "QLine partners near you",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            "Official queues with live tickets. Shown separately from the AI picks.",
                            color = Color(0xFF79776F),
                            style = MaterialTheme.typography.labelSmall
                        )
                        partners.forEach { item ->
                            Card(
                                onClick = { onRestaurantSelected(item.restaurant) },
                                colors = CardDefaults.cardColors(containerColor = Color(0xFFFFF1DC)),
                                shape = RoundedCornerShape(16.dp)
                            ) {
                                Column(Modifier.fillMaxWidth().padding(14.dp)) {
                                    Text(
                                        "PARTNER · OFFICIAL QUEUE",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF8A4B00),
                                        modifier = Modifier
                                            .background(Color(0xFFFFD9A0), RoundedCornerShape(8.dp))
                                            .padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        item.restaurant.name,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF292C27)
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(item.reason, color = Color(0xFF292C27))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Adds distance and live queue length (official partners only) to each restaurant. */
private suspend fun buildCandidates(restaurants: List<Restaurant>, center: LatLng): List<RecommendationCandidate> =
    kotlinx.coroutines.coroutineScope {
        restaurants.map { restaurant ->
            async {
                val distance = haversineMeters(center, LatLng(restaurant.latitude, restaurant.longitude)).toInt()
                val queue = if (restaurant.isPartner) fetchQueue(restaurant) else null
                RecommendationCandidate(
                    restaurant = restaurant,
                    distanceMeters = distance,
                    estimatedWaitMinutes = queue?.let { it.waitingNumbers.size * it.minutesPerPerson.toInt() },
                    peopleWaiting = queue?.waitingNumbers?.size
                )
            }
        }.awaitAll()
    }

private suspend fun fetchQueue(restaurant: Restaurant): Queue? = suspendCancellableCoroutine { continuation ->
    FirebaseFirestore.getInstance().collection("queues")
        .document(Queue.documentId(restaurant.id, restaurant.queueLines.first()))
        .get()
        .addOnSuccessListener { continuation.resume(it.toObject(Queue::class.java)) }
        .addOnFailureListener { continuation.resume(null) }
}
