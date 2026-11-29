package hk.hkucs.qline

import com.google.android.gms.maps.model.LatLng
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

internal enum class RestaurantSort {
    NAME,
    DISTANCE,
    PRICE
}

internal fun filterAndSortRestaurants(
    restaurants: List<Restaurant>,
    center: LatLng,
    maxDistanceMeters: Int,
    cuisines: Set<String>,
    minPriceLevel: Int,
    maxPriceLevel: Int,
    sort: RestaurantSort
): List<Restaurant> {
    val filtered = restaurants.filter { restaurant ->
        distanceMeters(center, LatLng(restaurant.latitude, restaurant.longitude)) <= maxDistanceMeters &&
            (cuisines.isEmpty() || restaurant.foodCategory.label in cuisines) &&
            (minPriceLevel == 0 && maxPriceLevel == 4 ||
                restaurant.priceLevel?.let { it in minPriceLevel..maxPriceLevel } == true)
    }

    return when (sort) {
        RestaurantSort.NAME -> filtered.sortedBy { it.name.lowercase() }
        RestaurantSort.DISTANCE -> filtered.sortedWith(
            compareBy<Restaurant> {
                distanceMeters(center, LatLng(it.latitude, it.longitude))
            }.thenBy { it.name.lowercase() }
        )
        RestaurantSort.PRICE -> filtered.sortedWith(
            compareBy<Restaurant> { it.priceLevel == null }
                .thenBy { it.priceLevel }
                .thenBy { it.name.lowercase() }
        )
    }
}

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
