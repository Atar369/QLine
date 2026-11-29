package hk.hkucs.qline

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage

@Composable
fun RestaurantPhotoPlaceholder(
    modifier: Modifier = Modifier,
    emoji: String = "🍜",
    label: String = "Your photo here",
    imageModel: Any? = null,
    credit: String? = null
) {
    if (imageModel != null) {
        Box(modifier.clip(RoundedCornerShape(22.dp))) {
            SubcomposeAsyncImage(
                model = imageModel,
                contentDescription = label,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                loading = { RestaurantPhotoPlaceholder(Modifier.fillMaxSize(), emoji, label) },
                error = { RestaurantPhotoPlaceholder(Modifier.fillMaxSize(), emoji, label) }
            )
            if (credit != null) {
                Surface(
                    Modifier.align(Alignment.BottomStart).padding(10.dp),
                    color = Color.White.copy(alpha = 0.9f),
                    shape = RoundedCornerShape(50)
                ) {
                    Text(
                        credit,
                        Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        color = Color(0xFF292C27),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
        return
    }
    Box(
        modifier
            .clip(RoundedCornerShape(22.dp))
            .background(Brush.linearGradient(listOf(Color(0xFFEAC9A7), Color(0xFFD78969))))
    ) {
        Box(
            Modifier.align(Alignment.TopEnd)
                .padding(top = 12.dp, end = 12.dp)
                .size(74.dp)
                .background(Color.White.copy(alpha = 0.18f), CircleShape)
        )
        Text(
            emoji,
            Modifier.align(Alignment.Center),
            fontSize = 48.sp
        )
        Surface(
            Modifier.align(Alignment.BottomStart).padding(10.dp),
            color = Color.White.copy(alpha = 0.9f),
            shape = RoundedCornerShape(50)
        ) {
            Text(
                label,
                Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                color = Color(0xFF292C27),
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
fun RestaurantPhotoFallback(
    cuisine: String,
    modifier: Modifier = Modifier
) {
    Box(modifier.clip(RoundedCornerShape(22.dp))) {
        Image(
            painter = painterResource(cuisinePhotoResource(cuisine)),
            contentDescription = "Representative $cuisine food photo, not specific to this restaurant",
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop
        )
    }
}

internal fun cuisinePhotoResource(cuisine: String): Int = when {
    cuisine.contains("sushi", ignoreCase = true) ||
        cuisine.contains("japanese", ignoreCase = true) -> R.drawable.food_sushi
    cuisine.contains("noodle", ignoreCase = true) ||
        cuisine.contains("ramen", ignoreCase = true) ||
        cuisine.contains("pho", ignoreCase = true) -> R.drawable.food_noodles
    cuisine.contains("dim sum", ignoreCase = true) ||
        cuisine.contains("chinese", ignoreCase = true) ||
        cuisine.contains("cantonese", ignoreCase = true) ||
        cuisine.contains("hong kong", ignoreCase = true) ||
        cuisine.contains("dumpling", ignoreCase = true) -> R.drawable.food_dimsum
    cuisine.contains("pizza", ignoreCase = true) ||
        cuisine.contains("italian", ignoreCase = true) -> R.drawable.food_pizza
    cuisine.contains("cafe", ignoreCase = true) ||
        cuisine.contains("coffee", ignoreCase = true) ||
        cuisine.contains("bakery", ignoreCase = true) -> R.drawable.food_cafe
    else -> R.drawable.food_general
}
