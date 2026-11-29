package hk.hkucs.qline

import com.google.firebase.Timestamp
import java.util.Date

object DemoData {
    const val REPORT_DEMO_RESTAURANT_ID = "demo-report-kitchen"
    const val PARTNER_DEMO_RESTAURANT_ID = "demo-harbour-noodle"
    const val PARTNER_DEMO_OPENING_TIME = "07:00"
    const val PARTNER_DEMO_CLOSING_TIME = "23:00"
    const val LATE_DEMO_RESTAURANT_ID = "demo-night-owl-closed"
    const val LATE_DEMO_OPENING_TIME = "20:00"
    const val LATE_DEMO_CLOSING_TIME = "23:00"
    const val ALWAYS_OPEN_DEMO_RESTAURANT_ID = "demo-always-open"
    const val RESTAURANT_DEMO_EMAIL = "demo-restaurant@qline.app"
    const val RESTAURANT_DEMO_PASSWORD = "qline-demo-2026"

    val restaurants = listOf(
        Restaurant(
            id = "demo-tim-ho-wan",
            name = "Demo-Tim Ho Wan",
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
            name = "Demo-Sing Heung Yuen",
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
            name = "Demo-Tasty Noodle House",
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
            name = "Demo-Golden Spoon",
            cuisine = "Cantonese",
            address = "38 Lyndhurst Terrace, Central, Hong Kong",
            latitude = 22.2821,
            longitude = 114.1545,
            isPartner = false,
            rating = 4.5,
            ratingCount = 618
        ),
        Restaurant(
            id = PARTNER_DEMO_RESTAURANT_ID,
            name = "Harbour Noodle Demo",
            cuisine = "Noodles",
            address = "Demo restaurant · Central, Hong Kong",
            latitude = 22.3000,
            longitude = 114.1650,
            isPartner = true,
            queueLines = Queue.SUPPORTED_LINES,
            closingTime = PARTNER_DEMO_CLOSING_TIME
        ),
        Restaurant(
            id = LATE_DEMO_RESTAURANT_ID,
            name = "Night Owl Demo (Closed Now - Opens 8PM)",
            cuisine = "Late-night dining",
            address = "Demo restaurant · queue only open 8:00 PM to 11:00 PM",
            latitude = 22.3050,
            longitude = 114.1700,
            isPartner = true,
            queueLines = Queue.SUPPORTED_LINES,
            closingTime = LATE_DEMO_CLOSING_TIME
        ),
        Restaurant(
            id = ALWAYS_OPEN_DEMO_RESTAURANT_ID,
            name = "QLine Live Demo (Always Open)",
            cuisine = "Queue demo",
            address = "Demo restaurant · no opening-hour limits",
            latitude = 22.3100,
            longitude = 114.1750,
            isPartner = true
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
        val currentTickets = when (restaurantId) {
            "demo-tim-ho-wan" -> listOf(42L, 38L, 31L)
            "demo-sing-heung-yuen" -> listOf(17L, 15L, 10L)
            "demo-tasty-noodle" -> listOf(30L, 26L, 19L)
            else -> listOf(11L, 8L, 2L)
        }
        val agesMinutes = listOf(8L, 42L, 96L)
        return currentTickets.zip(agesMinutes).map { (currentTicket, ageMinutes) ->
            QueueReport(
                restaurantId = restaurantId,
                userId = "demo",
                queueLine = "A",
                currentTicketNumber = currentTicket,
                ticketNumber = when (restaurantId) {
                    "demo-tim-ho-wan" -> 50L
                    "demo-sing-heung-yuen" -> 22L
                    "demo-tasty-noodle" -> 39L
                    else -> 21L
                },
                createdAt = Timestamp(Date(now - ageMinutes * 60_000L))
            )
        }
    }
}
