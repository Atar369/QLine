package hk.hkucs.qline

import com.google.android.gms.maps.model.LatLng
import org.junit.Assert.assertEquals
import org.junit.Test

class RestaurantDiscoveryTest {
    private val center = LatLng(22.3, 114.2)
    private val restaurants = listOf(
        restaurant("Ramen House", "Japanese restaurant", 22.301, 114.2, 2),
        restaurant("Cafe Corner", "Cafe", 22.302, 114.2, 1),
        restaurant("Sushi Place", "Japanese restaurant", 22.31, 114.2, null)
    )

    @Test
    fun filtersByDistanceCuisineAndPriceRange() {
        val result = filterAndSortRestaurants(
            restaurants = restaurants,
            center = center,
            maxDistanceMeters = 500,
            cuisines = setOf("Japanese restaurant"),
            minPriceLevel = 2,
            maxPriceLevel = 3,
            sort = RestaurantSort.NAME
        )

        assertEquals(listOf("Ramen House"), result.map { it.name })
    }

    @Test
    fun sortsByPriceWithUnknownPricesLast() {
        val result = filterAndSortRestaurants(
            restaurants = restaurants,
            center = center,
            maxDistanceMeters = 2_000,
            cuisines = emptySet(),
            minPriceLevel = 0,
            maxPriceLevel = 4,
            sort = RestaurantSort.PRICE
        )

        assertEquals(listOf("Cafe Corner", "Ramen House", "Sushi Place"), result.map { it.name })
    }

    private fun restaurant(
        name: String,
        cuisine: String,
        latitude: Double,
        longitude: Double,
        priceLevel: Int?
    ) = Restaurant(
        id = name,
        name = name,
        cuisine = cuisine,
        address = "",
        latitude = latitude,
        longitude = longitude,
        isPartner = false,
        priceLevel = priceLevel
    )
}
