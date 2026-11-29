package hk.hkucs.qline

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin

/** Fraction of the original line that has cleared; 1f once nobody is ahead. */
internal fun queueProgress(startAhead: Int, ahead: Int): Float =
    if (startAhead <= 0) 1f else ((startAhead - ahead).coerceIn(0, startAhead).toFloat() / startAhead)

/** Ring that fills as the customer moves to the front and pulses when it is their turn. */
@Composable
fun PlaceInLineRing(progress: Float, ahead: Int, called: Boolean, modifier: Modifier = Modifier) {
    val animated by animateFloatAsState(progress, tween(900, easing = FastOutSlowInEasing), label = "ringProgress")
    val pulse by rememberInfiniteTransition(label = "ringPulse").animateFloat(
        initialValue = 1f,
        targetValue = if (called) 1.1f else 1.02f,
        animationSpec = infiniteRepeatable(tween(if (called) 600 else 1400), RepeatMode.Reverse),
        label = "pulse"
    )
    val track = Color(0x22292C27)
    val fill = if (called) Color(0xFF32755C) else Color(0xFFD85F43)
    Box(modifier.size(96.dp).scale(pulse), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(96.dp)) {
            val stroke = Stroke(width = 10.dp.toPx(), cap = StrokeCap.Round)
            val inset = stroke.width / 2
            val arcSize = Size(size.width - stroke.width, size.height - stroke.width)
            drawArc(track, 0f, 360f, false, Offset(inset, inset), arcSize, style = stroke)
            drawArc(fill, -90f, 360f * animated.coerceAtLeast(0.02f), false, Offset(inset, inset), arcSize, style = stroke)
        }
        Text(
            if (called) "Now!" else ahead.toString(),
            color = Color(0xFF292C27),
            fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.titleLarge
        )
    }
}

private val ConfettiColors = listOf(
    Color(0xFFD85F43), Color(0xFF32755C), Color(0xFFF2B84B), Color(0xFF5B8DEF), Color(0xFFB06AB3)
)

/** Looping confetti burst shown while the customer's ticket is called. */
@Composable
fun ConfettiBurst(modifier: Modifier = Modifier) {
    val time by rememberInfiniteTransition(label = "confetti").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2200, easing = LinearEasing)),
        label = "confettiTime"
    )
    Canvas(modifier.fillMaxWidth().height(70.dp)) {
        val count = 36
        repeat(count) { i ->
            val angle = i * 2.399963f // golden angle spreads pieces evenly
            val speed = 0.4f + (i % 7) / 7f
            val t = (time + (i % 5) * 0.05f) % 1f
            val x = size.width / 2 + cos(angle) * size.width * 0.5f * speed * t
            val y = size.height * 0.15f + sin(angle) * size.height * 0.25f * speed * t + size.height * 0.8f * t * t
            rotate(degrees = (angle * 57f + t * 360f), pivot = Offset(x, y)) {
                drawRect(
                    color = ConfettiColors[i % ConfettiColors.size].copy(alpha = 1f - t),
                    topLeft = Offset(x, y),
                    size = Size(7.dp.toPx(), 4.dp.toPx())
                )
            }
        }
    }
}
