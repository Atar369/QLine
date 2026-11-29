package hk.hkucs.qline

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecommendationTest {
    private fun candidate(id: String, cuisine: String, distance: Int, wait: Int? = null, price: Int? = 2) =
        RecommendationCandidate(
            Restaurant(id, id, cuisine, "", 22.3, 114.17, isPartner = false, priceLevel = price),
            distance,
            wait
        )

    @Test
    fun localRankingRespectsLimitsAndCuisine() {
        val request = RecommendationRequest(
            cuisines = setOf(FoodCategory.SUSHI_JAPANESE.label),
            maxDistanceMeters = 1_000,
            maxPriceLevel = 2
        )
        val result = localRecommendations(
            listOf(
                candidate("far-sushi", "Sushi", 3_000),
                candidate("pricey-sushi", "Sushi", 200, price = 4),
                candidate("near-noodles", "Noodles", 100),
                candidate("good-sushi", "Sushi", 600)
            ),
            request
        )
        assertEquals(listOf("good-sushi", "near-noodles"), result.map { it.restaurant.id })
    }

    @Test
    fun shortWaitPreferenceDemotesLongQueues() {
        val request = RecommendationRequest(preferShortWait = true)
        val result = localRecommendations(
            listOf(candidate("busy", "Noodles", 100, wait = 60), candidate("quiet", "Noodles", 300, wait = 0)),
            request
        )
        assertEquals("quiet", result.first().restaurant.id)
    }

    @Test
    fun queueProgressFillsAsLineShrinks() {
        assertEquals(0f, queueProgress(4, 4), 0f)
        assertEquals(0.75f, queueProgress(4, 1), 0f)
        assertTrue(queueProgress(0, 0) == 1f)
    }
}
