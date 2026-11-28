package hk.hkucs.qline

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun RestaurantPhotoPlaceholder(
    modifier: Modifier = Modifier,
    emoji: String = "🍜",
    label: String = "Your photo here"
) {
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
