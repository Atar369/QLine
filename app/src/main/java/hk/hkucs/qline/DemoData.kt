package hk.hkucs.qline

import com.google.firebase.Timestamp
import java.util.Date

object DemoData {
    const val REPORT_DEMO_RESTAURANT_ID = "demo-report-kitchen"

    val restaurants = listOf(
        Restaurant(
            id = "demo-tim-ho-wan",
            name = "Tim Ho Wan",
            cuisine = "Dim sum",
            address = "The Peak Galleria, 118 Peak Rd, Hong Kong",
            latitude = 22.2711,
            longitude = 114.1499,
            isPartner = false,
            rating = 4.3,
            ratingCount = 842
        ),
        Restaurant(
            id = "demo-sing-heung-yuen",
            name = "Sing Heung Yuen",
            cuisine = "Hong Kong cafe",
            address = "2 Mei Lun St, Central, Hong Kong",
            latitude = 22.2832,
            longitude = 114.1528,
            isPartner = false,
            rating = 4.4,
            ratingCount = 526
        ),
        Restaurant(
            id = "demo-tasty-noodle",
            name = "Tasty Noodle House",
            cuisine = "Noodles",
            address = "48 Johnston Rd, Wan Chai, Hong Kong",
            latitude = 22.2771,
            longitude = 114.1683,
            isPartner = false,
            rating = 4.1,
            ratingCount = 371
        ),
        Restaurant(
            id = "demo-golden-spoon",
            name = "Golden Spoon",
            cuisine = "Cantonese",
            address = "38 Lyndhurst Terrace, Central, Hong Kong",
            latitude = 22.2821,
            longitude = 114.1545,
            isPartner = false,
            rating = 4.5,
            ratingCount = 618
        ),
        Restaurant(
            id = REPORT_DEMO_RESTAURANT_ID,
            name = "QLine Demo Kitchen",
            cuisine = "Community report demo",
            address = "Demo restaurant · reports shared with all users",
            latitude = 22.3193,
            longitude = 114.1694,
            isPartner = false,
            requiresOnSiteReport = false
        )
    )

    fun reportsFor(restaurantId: String): List<QueueReport> {
        if (restaurantId == REPORT_DEMO_RESTAURANT_ID ||
            restaurants.none { it.id == restaurantId }
        ) return emptyList()
        val now = System.currentTimeMillis()
        val estimates = when (restaurantId) {
            "demo-tim-ho-wan" -> listOf(8L to 20L, 5L to 12L, 11L to 25L)
            "demo-sing-heung-yuen" -> listOf(6L to 15L, 3L to 8L, 9L to 18L)
            "demo-tasty-noodle" -> listOf(12L to 30L, 7L to 18L, 4L to 10L)
            else -> listOf(9L to 22L, 6L to 14L, 14L to 35L)
        }
        val agesMinutes = listOf(8L, 42L, 96L)
        return estimates.zip(agesMinutes).map { (estimate, ageMinutes) ->
            QueueReport(
                restaurantId = restaurantId,
                userId = "demo",
                estimatedPeople = estimate.first,
                waitMinutes = estimate.second,
                createdAt = Timestamp(Date(now - ageMinutes * 60_000L))
            )
        }
    }
}
