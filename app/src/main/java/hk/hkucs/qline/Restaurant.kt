package hk.hkucs.qline

import com.google.android.libraries.places.api.model.PhotoMetadata

data class Restaurant(
    val id: String,
    val name: String,
    val cuisine: String,
    val address: String,
    val latitude: Double,
    val longitude: Double,
    val isPartner: Boolean,
    val requiresOnSiteReport: Boolean = true,
    val openingPeriods: List<RestaurantOpeningPeriod> = emptyList(),
    val rating: Double? = null,
    val ratingCount: Int? = null,
    val priceLevel: Int? = null,
    val queueLines: List<String> = listOf(Queue.DEFAULT_LINE),
    val photoPlaceId: String? = null,
    val photoMetadata: PhotoMetadata? = null
)

data class RestaurantOpeningPeriod(
    val openDayOfWeek: Int,
    val openMinuteOfDay: Int,
    val closeDayOfWeek: Int,
    val closeMinuteOfDay: Int
)

data class PartnerRestaurant(
    val name: String = "",
    val cuisine: String = "Restaurant",
    val address: String = "",
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    val active: Boolean = true,
    val queueLines: List<String>? = null
) {
    fun asRestaurant(id: String) = Restaurant(
        id = id,
        name = name,
        cuisine = cuisine,
        address = address,
        latitude = latitude,
        longitude = longitude,
        isPartner = true,
        queueLines = Queue.supportedLines(
            queueLines ?: if (id == DemoData.PARTNER_DEMO_RESTAURANT_ID) {
                Queue.SUPPORTED_LINES
            } else {
                listOf(Queue.DEFAULT_LINE)
            }
        )
    )
}

data class StaffMembership(val restaurantIds: List<String> = emptyList())
