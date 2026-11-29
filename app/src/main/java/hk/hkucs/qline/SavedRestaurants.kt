package hk.hkucs.qline

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import java.text.DateFormat

/** Snapshot of a restaurant kept under users/{uid}/favorites or users/{uid}/history. */
data class SavedRestaurant(
    @DocumentId val id: String = "",
    val name: String = "",
    val cuisine: String = "",
    val address: String = "",
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    val isPartner: Boolean = false,
    val queueLines: List<String> = listOf(Queue.DEFAULT_LINE),
    val closingTime: String? = null,
    val savedAt: Timestamp? = null
) {
    fun toRestaurant() = Restaurant(
        id = id,
        name = name,
        cuisine = cuisine,
        address = address,
        latitude = latitude,
        longitude = longitude,
        isPartner = isPartner,
        requiresOnSiteReport = id != DemoData.REPORT_DEMO_RESTAURANT_ID,
        queueLines = Queue.supportedLines(queueLines),
        photoPlaceId = id.takeUnless { it.startsWith("demo-") },
        closingTime = closingTime
    )
}

private val db get() = FirebaseFirestore.getInstance()

private fun savedCollection(uid: String, name: String) =
    db.collection("users").document(uid).collection(name)

private fun Restaurant.toSavedMap() = mapOf(
    "name" to name.take(120),
    "cuisine" to cuisine.take(80),
    "address" to address.take(240),
    "latitude" to latitude,
    "longitude" to longitude,
    "isPartner" to isPartner,
    "queueLines" to queueLines,
    "closingTime" to closingTime,
    "savedAt" to FieldValue.serverTimestamp()
)

fun setFavorite(uid: String, restaurant: Restaurant, favorite: Boolean) {
    val ref = savedCollection(uid, "favorites").document(restaurant.id)
    if (favorite) ref.set(restaurant.toSavedMap()) else ref.delete()
}

fun recordQueueHistory(uid: String, restaurant: Restaurant) {
    savedCollection(uid, "history").document(restaurant.id).set(restaurant.toSavedMap())
}

@Composable
fun FavoriteButton(uid: String, restaurant: Restaurant) {
    var saved by remember(restaurant.id, uid) { mutableStateOf(false) }
    DisposableEffect(restaurant.id, uid) {
        val registration = savedCollection(uid, "favorites").document(restaurant.id)
            .addSnapshotListener { snapshot, _ -> saved = snapshot?.exists() == true }
        onDispose { registration.remove() }
    }
    OutlinedButton(onClick = { setFavorite(uid, restaurant, !saved) }) {
        Text(if (saved) "★ Saved" else "☆ Save")
    }
}

@Composable
fun SavedRestaurantsPanel(uid: String, onRestaurantSelected: (Restaurant) -> Unit) {
    val favorites = remember(uid) { mutableStateListOf<SavedRestaurant>() }
    val history = remember(uid) { mutableStateListOf<SavedRestaurant>() }
    var showHistory by remember(uid) { mutableStateOf(false) }

    DisposableEffect(uid) {
        val favoriteRegistration = savedCollection(uid, "favorites")
            .orderBy("savedAt", Query.Direction.DESCENDING)
            .addSnapshotListener { snapshot, _ ->
                favorites.clear()
                snapshot?.documents?.mapNotNullTo(favorites) { it.toObject(SavedRestaurant::class.java) }
            }
        val historyRegistration = savedCollection(uid, "history")
            .orderBy("savedAt", Query.Direction.DESCENDING)
            .limit(10)
            .addSnapshotListener { snapshot, _ ->
                history.clear()
                snapshot?.documents?.mapNotNullTo(history) { it.toObject(SavedRestaurant::class.java) }
            }
        onDispose { favoriteRegistration.remove(); historyRegistration.remove() }
    }
    if (favorites.isEmpty() && history.isEmpty()) return

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(22.dp)
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (showHistory || favorites.isEmpty()) "Recently queued" else "Your favourites",
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium
                )
                if (favorites.isNotEmpty() && history.isNotEmpty()) {
                    TextButton(onClick = { showHistory = !showHistory }) {
                        Text(if (showHistory) "Show favourites" else "Show history")
                    }
                }
            }
            val shown = if (showHistory || favorites.isEmpty()) history else favorites
            shown.forEach { saved ->
                val restaurant = saved.toRestaurant()
                OutlinedButton(
                    onClick = { onRestaurantSelected(restaurant) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("${restaurant.foodCategory.emoji}  ${saved.name}")
                        val whenQueued = saved.savedAt?.takeIf { shown === history }?.let {
                            DateFormat.getDateInstance(DateFormat.MEDIUM).format(it.toDate())
                        }
                        Text(
                            listOfNotNull(restaurant.foodCategory.label, whenQueued?.let { "Queued $it" })
                                .joinToString(" · "),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}
