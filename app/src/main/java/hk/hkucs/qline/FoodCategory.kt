package hk.hkucs.qline

import java.util.Locale

enum class FoodCategory(val label: String, val emoji: String, internal val keywords: List<String>) {
    DIM_SUM("Dim sum", "🥟", listOf("dim sum", "dimsum", "yum cha")),
    HOT_POT("Hot pot", "🍲", listOf("hot pot", "hotpot", "shabu", "fondue")),
    SUSHI_JAPANESE(
        "Sushi & Japanese", "🍣",
        listOf("sushi", "sashimi", "japanese", "izakaya", "omakase", "tempura", "teppanyaki", "yakitori", "tonkatsu")
    ),
    NOODLES("Noodles & ramen", "🍜", listOf("noodle", "ramen", "udon", "soba", "wonton", "congee")),
    HK_CAFE("Hong Kong café", "🧋", listOf("cha chaan teng", "hong kong cafe", "hong kong café", "tea restaurant")),
    CANTONESE_CHINESE(
        "Cantonese & Chinese", "🥢",
        listOf("cantonese", "chinese", "siu mei", "roast", "sichuan", "szechuan", "shanghai", "taiwanese", "dumpling")
    ),
    BBQ_KOREAN("BBQ & Korean", "🥩", listOf("korean", "barbecue", "bbq", "yakiniku", "grill", "steak")),
    SEAFOOD("Seafood", "🦐", listOf("seafood", "oyster", "lobster", "crab", "fish")),
    FAST_FOOD("Burgers & fast food", "🍔", listOf("burger", "hamburger", "fast food", "sandwich", "fried chicken", "meal takeaway")),
    WESTERN(
        "Western", "🍝",
        listOf("western", "italian", "pizza", "pasta", "french", "american", "spanish", "mediterranean", "greek", "brasserie", "bistro")
    ),
    SOUTHEAST_ASIAN("Thai & Vietnamese", "🌶️", listOf("thai", "vietnamese", "indonesian", "singapore", "malay", "filipino")),
    INDIAN("Indian & curry", "🍛", listOf("indian", "curry", "nepal", "pakistani", "sri lankan")),
    VEGETARIAN("Vegetarian & healthy", "🥗", listOf("vegetarian", "vegan", "salad", "healthy")),
    DESSERT("Dessert & bakery", "🍰", listOf("dessert", "bakery", "ice cream", "patisserie", "bubble tea", "pastry", "cake")),
    CAFE("Café & coffee", "☕", listOf("cafe", "café", "coffee", "tea house", "brunch", "breakfast")),
    BAR("Bar & pub", "🍺", listOf("bar", "pub", "brewery", "wine", "cocktail")),
    OTHER("Other restaurants", "🍽️", emptyList());

    val displayLabel: String get() = "$emoji  $label"

    companion object {
        // Labels are compared by value so filters keep working for stored/older cuisine strings.
        fun classify(vararg descriptions: String?): FoodCategory {
            descriptions.forEach { description ->
                val match = classifyText(description)
                if (match != OTHER) return match
            }
            return OTHER
        }

        private fun classifyText(description: String?): FoodCategory {
            val text = description.orEmpty().lowercase(Locale.ROOT).replace('_', ' ').trim()
            if (text.isEmpty()) return OTHER
            val words = text.split(Regex("[^\\p{L}]+")).filter(String::isNotEmpty)
            val padded = " ${words.joinToString(" ")} "
            return entries.firstOrNull { category ->
                category.keywords.any { keyword ->
                    if (' ' in keyword) padded.contains(" $keyword ") || padded.contains(" $keyword")
                    else words.any { it.startsWith(keyword) }
                }
            } ?: OTHER
        }

        fun fromLabel(label: String): FoodCategory? = entries.firstOrNull { it.label == label }
    }
}

val Restaurant.foodCategory: FoodCategory
    get() = FoodCategory.classify(cuisine, name)
