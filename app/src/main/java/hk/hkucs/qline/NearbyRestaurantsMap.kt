package hk.hkucs.qline

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.location.Location
import android.location.LocationManager
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.android.libraries.places.api.model.Place
import com.google.android.libraries.places.api.model.CircularBounds
import com.google.android.libraries.places.api.net.PlacesClient
import com.google.android.libraries.places.api.net.SearchNearbyRequest
import com.google.android.libraries.places.api.Places
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapProperties
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.rememberCameraPositionState
import com.google.maps.android.compose.rememberUpdatedMarkerState
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

private val HongKongCenter = LatLng(22.3193, 114.1694)
private const val SearchRadiusMeters = 4_000.0
private val DistanceOptionsMeters = listOf(1_000, 2_000, 4_000)

@OptIn(FlowPreview::class)
@Composable
fun NearbyRestaurantsMap(
    partners: Map<String, PartnerRestaurant>,
    onRestaurantSelected: (Restaurant) -> Unit,
    onMapTouchChanged: (Boolean) -> Unit
) {
    val context = LocalContext.current
    val onMapTouchChangedState = rememberUpdatedState(onMapTouchChanged)
    val availablePartners = partners.toMap()
    val apiKey = remember(context) {
        context.packageManager.getApplicationInfo(
            context.packageName,
            PackageManager.GET_META_DATA
        ).metaData?.getString("com.google.android.geo.API_KEY").orEmpty()
    }
    val placesClient: PlacesClient? = remember(apiKey) {
        if (apiKey.isBlank()) null else Places.createClient(context)
    }
    val cameraPositionState = rememberCameraPositionState {
        position = CameraPosition.fromLatLngZoom(HongKongCenter, 13f)
    }
    val restaurants = remember {
        mutableStateListOf<Restaurant>().apply {
            addAll(DemoData.restaurants)
        }
    }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var generation by remember { mutableIntStateOf(0) }
    var locationMessage by remember { mutableStateOf<String?>(null) }
    var locationSettingsNeeded by remember { mutableStateOf(false) }
    var appSettingsNeeded by remember { mutableStateOf(false) }
    var maxDistanceMeters by remember { mutableIntStateOf(SearchRadiusMeters.toInt()) }
    var mapExpanded by remember { mutableStateOf(false) }
    var selectedCuisines by remember { mutableStateOf<Set<String>>(emptySet()) }
    var priceRange by remember { mutableStateOf(0f..4f) }
    var sort by remember { mutableStateOf(RestaurantSort.NAME) }

    val locationClient = remember(context) { LocationServices.getFusedLocationProviderClient(context) }
    fun updateCameraFromLocation(location: Location?) {
        if (location == null) {
            locationMessage = "Could not get your location. Move the map to search another area."
        } else {
            locationSettingsNeeded = false
            appSettingsNeeded = false
            cameraPositionState.position = CameraPosition.fromLatLngZoom(
                LatLng(location.latitude, location.longitude),
                14f
            )
        }
    }
    fun centerOnCurrentLocation() {
        val hasFineLocation = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val hasCoarseLocation = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasFineLocation && !hasCoarseLocation) {
            locationMessage = "Location permission is needed to center the map; you can also move the map manually."
            return
        }
        val locationManager = context.getSystemService(LocationManager::class.java)
        val locationEnabled = locationManager?.let(LocationManagerCompat::isLocationEnabled) == true
        if (!locationEnabled) {
            locationMessage = "Device location is turned off. Turn it on or move the map manually."
            locationSettingsNeeded = true
            appSettingsNeeded = false
            return
        }
        locationSettingsNeeded = false
        appSettingsNeeded = false
        locationMessage = null
        locationClient.getCurrentLocation(
            Priority.PRIORITY_BALANCED_POWER_ACCURACY,
            CancellationTokenSource().token
        ).addOnSuccessListener { location ->
            if (location != null) updateCameraFromLocation(location)
            else locationClient.lastLocation
                .addOnSuccessListener(::updateCameraFromLocation)
                .addOnFailureListener {
                    updateCameraFromLocation(null)
                }
        }.addOnFailureListener {
            locationMessage = "Could not get your location: ${it.localizedMessage ?: "try moving the map manually."}"
        }
    }
    val locationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        if (permissions.values.any { it }) {
            centerOnCurrentLocation()
        } else {
            val activity = context as? Activity
            val permanentlyDenied = activity?.let {
                !it.shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_FINE_LOCATION) &&
                    !it.shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_COARSE_LOCATION)
            } == true
            appSettingsNeeded = permanentlyDenied
            locationSettingsNeeded = false
            locationMessage = if (permanentlyDenied) {
                "Location permission was denied. Enable it in App settings or move the map manually."
            } else {
                "Location permission was denied. Move the map manually to search."
            }
        }
    }

    LaunchedEffect(cameraPositionState, placesClient, availablePartners) {
        val client = placesClient ?: return@LaunchedEffect
        snapshotFlow { cameraPositionState.isMoving to cameraPositionState.position.target }
            .filter { !it.first }
            .map { it.second }
            .distinctUntilChanged()
            .debounce(500)
            .collectLatest { center ->
                loading = true
                error = null
                val requestGeneration = ++generation
                val request = SearchNearbyRequest.builder(
                    CircularBounds.newInstance(center, SearchRadiusMeters),
                    listOf(
                        Place.Field.ID,
                        Place.Field.DISPLAY_NAME,
                        Place.Field.FORMATTED_ADDRESS,
                        Place.Field.LOCATION,
                        Place.Field.PRIMARY_TYPE,
                        Place.Field.RATING,
                        Place.Field.USER_RATING_COUNT,
                        Place.Field.PRICE_LEVEL,
                        Place.Field.PHOTO_METADATAS,
                        Place.Field.CURRENT_OPENING_HOURS
                    )
                )
                    .setIncludedTypes(listOf("restaurant"))
                    .setMaxResultCount(20)
                    .build()
                client.searchNearby(request)
                    .addOnSuccessListener { response ->
                        if (generation == requestGeneration) {
                            val placeResults = response.places.mapNotNull { place ->
                                val id = place.id ?: return@mapNotNull null
                                val location = place.location ?: return@mapNotNull null
                                val partner = availablePartners[id]?.takeIf { it.active }
                                if (availablePartners.containsKey(id) && partner == null) return@mapNotNull null
                                Restaurant(
                                    id = id,
                                    name = partner?.name?.takeIf(String::isNotBlank)
                                        ?: place.displayName
                                        ?: "Restaurant",
                                    cuisine = partner?.cuisine?.takeIf(String::isNotBlank)
                                        ?: place.primaryType?.replace('_', ' ')?.replaceFirstChar(Char::uppercase)
                                        ?: "Restaurant",
                                    address = partner?.address?.takeIf(String::isNotBlank)
                                        ?: place.formattedAddress.orEmpty(),
                                    latitude = partner?.latitude?.takeIf { it != 0.0 } ?: location.latitude,
                                    longitude = partner?.longitude?.takeIf { it != 0.0 } ?: location.longitude,
                                    isPartner = partner != null,
                                    queueLines = partner?.queueLines?.let(Queue::supportedLines)
                                        ?: if (id == DemoData.PARTNER_DEMO_RESTAURANT_ID) {
                                            Queue.SUPPORTED_LINES
                                        } else {
                                            listOf(Queue.DEFAULT_LINE)
                                        },
                                    openingPeriods = place.currentOpeningHours?.periods.orEmpty()
                                        .mapNotNull { period ->
                                            val open = period.open ?: return@mapNotNull null
                                            val close = period.close ?: return@mapNotNull null
                                            RestaurantOpeningPeriod(
                                                openDayOfWeek = java.time.DayOfWeek.valueOf(open.day.name).value,
                                                openMinuteOfDay = open.time.hours * 60 + open.time.minutes,
                                                closeDayOfWeek = java.time.DayOfWeek.valueOf(close.day.name).value,
                                                closeMinuteOfDay = close.time.hours * 60 + close.time.minutes
                                            )
                                        },
                                    rating = place.rating,
                                    ratingCount = place.userRatingCount,
                                    priceLevel = place.priceLevel,
                                    photoPlaceId = id,
                                    photoMetadata = place.photoMetadatas?.firstOrNull()
                                )
                            }
                            val placeIds = placeResults.mapTo(mutableSetOf()) { it.id }
                            val partnerResults = availablePartners.mapNotNull { (id, partner) ->
                                if (!partner.active || id in placeIds ||
                                    partner.latitude == 0.0 || partner.longitude == 0.0
                                ) {
                                    null
                                } else if (distanceMeters(center, LatLng(partner.latitude, partner.longitude)) <= SearchRadiusMeters) {
                                    partner.asRestaurant(id)
                                } else {
                                    null
                                }
                            }
                            val results = (placeResults + partnerResults + DemoData.restaurants)
                                .distinctBy { it.id }
                                .sortedWith(compareByDescending<Restaurant> { it.isPartner }.thenBy { it.name })
                            restaurants.clear()
                            restaurants.addAll(results)
                            loading = false
                        }
                    }
                    .addOnFailureListener { exception ->
                        if (generation == requestGeneration) {
                            loading = false
                            error = "Could not load nearby places: ${exception.localizedMessage ?: "check the Maps and Places API setup."}"
                        }
                    }

            }
    }

    val mapCenter = cameraPositionState.position.target
    val visibleRestaurants = filterAndSortRestaurants(
        restaurants = restaurants,
        center = mapCenter,
        maxDistanceMeters = maxDistanceMeters,
        cuisines = selectedCuisines,
        minPriceLevel = priceRange.start.roundToInt(),
        maxPriceLevel = priceRange.endInclusive.roundToInt(),
        sort = sort
    )
    val cuisineOptions = restaurants.map { it.cuisine }.distinct().sorted()

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("AROUND THE CORNER", color = Color(0xFFD85F43), style = MaterialTheme.typography.labelSmall)
                Text("Nearby restaurants", style = MaterialTheme.typography.titleLarge)
            }
            Text("HONG KONG", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelSmall)
        }
        if (apiKey.isBlank()) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                Text(
                    "Add MAPS_API_KEY to local.properties and enable Maps SDK for Android and Places API to load the map.",
                    Modifier.padding(16.dp),
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (mapExpanded) 460.dp else 286.dp)
                    .clip(RoundedCornerShape(24.dp)),
                contentAlignment = Alignment.Center
            ) {
                GoogleMap(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false)
                                onMapTouchChangedState.value(true)
                                try {
                                    do {
                                        val event = awaitPointerEvent()
                                    } while (event.changes.any { it.pressed })
                                } finally {
                                    onMapTouchChangedState.value(false)
                                }
                            }
                        },
                    cameraPositionState = cameraPositionState,
                    properties = MapProperties(),
                    uiSettings = MapUiSettings(zoomControlsEnabled = false, myLocationButtonEnabled = false),
                    onMapClick = { mapExpanded = !mapExpanded }
                ) {
                    visibleRestaurants.forEach { restaurant ->
                        Marker(
                            state = rememberUpdatedMarkerState(
                                position = LatLng(restaurant.latitude, restaurant.longitude)
                            ),
                            title = restaurant.name,
                            snippet = if (restaurant.isPartner) "QLine partner" else "Community queue reports",
                            onClick = {
                                onRestaurantSelected(restaurant)
                                true
                            }
                        )
                    }
                }
                MapCenterIndicator()
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = {
                        val hasPermission =
                            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
                                PackageManager.PERMISSION_GRANTED ||
                                ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
                                PackageManager.PERMISSION_GRANTED
                        if (hasPermission) centerOnCurrentLocation()
                        else locationPermissionLauncher.launch(
                            arrayOf(
                                Manifest.permission.ACCESS_FINE_LOCATION,
                                Manifest.permission.ACCESS_COARSE_LOCATION
                            )
                        )
                    }
                ) { Text("Use my location") }
                if (loading) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                Text("${visibleRestaurants.size} found", style = MaterialTheme.typography.labelMedium)
            }
            locationMessage?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (locationSettingsNeeded) {
                TextButton(
                    onClick = {
                        context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                    }
                ) { Text("Open location settings") }
            }
            if (appSettingsNeeded) {
                TextButton(
                    onClick = {
                        context.startActivity(
                            Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.parse("package:${context.packageName}")
                            )
                        )
                    }
                ) { Text("Open app settings") }
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (!loading && visibleRestaurants.isEmpty() && error == null) {
                Text(
                    "No restaurants match these filters. Try widening your search.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(22.dp)
        ) {
            Column(
                Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Refine your search",
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.titleMedium
                    )
                    TextButton(
                        onClick = {
                            maxDistanceMeters = SearchRadiusMeters.toInt()
                            selectedCuisines = emptySet()
                            priceRange = 0f..4f
                            sort = RestaurantSort.NAME
                        },
                        enabled = maxDistanceMeters != SearchRadiusMeters.toInt() ||
                            selectedCuisines.isNotEmpty() || priceRange != (0f..4f) ||
                            sort != RestaurantSort.NAME
                    ) {
                        Text("Reset")
                    }
                }
                Text("Distance from map center", style = MaterialTheme.typography.labelMedium)
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DistanceOptionsMeters.forEach { distance ->
                        FilterChip(
                            selected = maxDistanceMeters == distance,
                            onClick = { maxDistanceMeters = distance },
                            label = { Text("${distance / 1_000} km") }
                        )
                    }
                }
                Text("Food type", style = MaterialTheme.typography.labelMedium)
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    cuisineOptions.forEach { cuisine ->
                        FilterChip(
                            selected = cuisine in selectedCuisines,
                            onClick = {
                                selectedCuisines = if (cuisine in selectedCuisines) {
                                    selectedCuisines - cuisine
                                } else {
                                    selectedCuisines + cuisine
                                }
                            },
                            label = {
                                Text(cuisine.replace('_', ' ').replaceFirstChar(Char::uppercase))
                            }
                        )
                    }
                }
                val minimumPrice = priceRange.start.roundToInt()
                val maximumPrice = priceRange.endInclusive.roundToInt()
                Text(
                    "Price range · ${
                        if (minimumPrice == 0 && maximumPrice == 4) "Any price"
                        else "${priceLabel(minimumPrice)} – ${priceLabel(maximumPrice)}"
                    }",
                    style = MaterialTheme.typography.labelMedium
                )
                RangeSlider(
                    value = priceRange,
                    onValueChange = { priceRange = it },
                    valueRange = 0f..4f,
                    steps = 3
                )
                Text("Sort by", style = MaterialTheme.typography.labelMedium)
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        RestaurantSort.NAME to "A–Z",
                        RestaurantSort.DISTANCE to "Distance",
                        RestaurantSort.PRICE to "Price"
                    ).forEach { (option, label) ->
                        FilterChip(
                            selected = sort == option,
                            onClick = { sort = option },
                            label = { Text(label) }
                        )
                    }
                }
            }
        }
        visibleRestaurants.forEach { restaurant ->
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(22.dp),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    GooglePlacePhoto(
                        metadata = restaurant.photoMetadata,
                        placeId = restaurant.photoPlaceId,
                        modifier = Modifier.size(width = 88.dp, height = 100.dp),
                        emoji = restaurant.cuisine.photoEmoji(),
                        label = "No photo available"
                    )
                    Spacer(Modifier.width(13.dp))
                    Column(
                        Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            restaurant.name,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1
                        )
                        Text(
                            restaurant.cuisine.replace('_', ' ').replaceFirstChar(Char::uppercase),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1
                        )
                        Text(
                            restaurant.address,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1
                        )
                        Text(
                            distanceLabel(
                                distanceMeters(mapCenter, LatLng(restaurant.latitude, restaurant.longitude))
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall
                        )
                        val priceLevel = restaurant.priceLevel
                        Text(
                            priceLevel?.let(::priceLabel) ?: "Price not listed",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall
                        )
                        val rating = restaurant.rating
                        if (rating != null) {
                            Text(
                                "★ ${"%.1f".format(rating)} · ${restaurant.ratingCount ?: 0} reviews",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        Text(
                            if (restaurant.id.startsWith("demo-")) "Demo listing"
                            else if (restaurant.isPartner) "QLine partner"
                            else "Community reports",
                            color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.labelSmall
                        )
                        OutlinedButton(
                            onClick = { onRestaurantSelected(restaurant) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                when {
                                    restaurant.isPartner -> "View live queue"
                                    restaurant.id == DemoData.REPORT_DEMO_RESTAURANT_ID -> "Try a shared demo report"
                                    else -> "View community reports"
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MapCenterIndicator() {
    Canvas(
        Modifier
            .size(36.dp)
            .semantics { contentDescription = "Map center" }
    ) {
        val center = Offset(size.width / 2, size.height / 2)
        val radius = 8.dp.toPx()
        val armStart = radius + 3.dp.toPx()
        val lineWidth = 3.dp.toPx()
        listOf(
            Offset(center.x, 0f) to Offset(center.x, center.y - armStart),
            Offset(center.x, center.y + armStart) to Offset(center.x, size.height),
            Offset(0f, center.y) to Offset(center.x - armStart, center.y),
            Offset(center.x + armStart, center.y) to Offset(size.width, center.y)
        ).forEach { (start, end) ->
            drawLine(Color.White, start, end, strokeWidth = lineWidth + 2.dp.toPx(), cap = StrokeCap.Round)
            drawLine(Color(0xFFD85F43), start, end, strokeWidth = lineWidth, cap = StrokeCap.Round)
        }
        drawCircle(Color.White, radius = radius + 2.dp.toPx(), center = center)
        drawCircle(Color(0xFFD85F43), radius = radius, center = center)
        drawCircle(Color.White, radius = 2.dp.toPx(), center = center)
    }
}

private fun String.photoEmoji(): String = when {
    contains("sushi", ignoreCase = true) || contains("japanese", ignoreCase = true) -> "🍣"
    contains("noodle", ignoreCase = true) || contains("ramen", ignoreCase = true) -> "🍜"
    contains("pizza", ignoreCase = true) || contains("italian", ignoreCase = true) -> "🍕"
    contains("cafe", ignoreCase = true) || contains("coffee", ignoreCase = true) -> "☕"
    contains("dim sum", ignoreCase = true) || contains("chinese", ignoreCase = true) -> "🥟"
    else -> "🍽️"
}

private fun priceLabel(priceLevel: Int): String = when (priceLevel) {
    0 -> "Free"
    in 1..4 -> "$".repeat(priceLevel)
    else -> "Price not listed"
}

private fun distanceLabel(distanceMeters: Double): String =
    if (distanceMeters < 1_000) "${distanceMeters.toInt()} m away"
    else "${"%.1f".format(distanceMeters / 1_000)} km away"

private fun distanceMeters(first: LatLng, second: LatLng): Double {
    val earthRadiusMeters = 6_371_000.0
    val latitudeDelta = Math.toRadians(second.latitude - first.latitude)
    val longitudeDelta = Math.toRadians(second.longitude - first.longitude)
    val firstLatitude = Math.toRadians(first.latitude)
    val secondLatitude = Math.toRadians(second.latitude)
    val haversine = sin(latitudeDelta / 2).pow(2) +
        cos(firstLatitude) * cos(secondLatitude) * sin(longitudeDelta / 2).pow(2)
    return 2 * earthRadiusMeters * asin(sqrt(haversine))
}
