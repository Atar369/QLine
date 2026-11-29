package hk.hkucs.qline

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.text.TextUtils
import android.text.method.LinkMovementMethod
import android.widget.TextView
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.text.HtmlCompat
import com.google.android.gms.tasks.Task
import com.google.android.libraries.places.api.Places
import com.google.android.libraries.places.api.model.PhotoMetadata
import com.google.android.libraries.places.api.net.FetchResolvedPhotoUriRequest
import java.io.IOException
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

@Composable
fun GooglePlacePhoto(
    metadata: PhotoMetadata?,
    modifier: Modifier = Modifier,
    emoji: String = "🍜",
    label: String = "Restaurant photo"
) {
    val context = LocalContext.current
    var bitmap by remember(metadata) { mutableStateOf<Bitmap?>(null) }
    var failed by remember(metadata) { mutableStateOf(false) }

    LaunchedEffect(metadata) {
        bitmap = null
        failed = false
        if (metadata == null) return@LaunchedEffect
        if (!Places.isInitialized()) {
            failed = true
            return@LaunchedEffect
        }

        val uri = Places.createClient(context).fetchResolvedPhotoUri(
            FetchResolvedPhotoUriRequest.builder(metadata).setMaxWidth(900).build()
        ).awaitUri()
        if (uri == null) {
            failed = true
            return@LaunchedEffect
        }
        val photo = withContext(Dispatchers.IO) {
            try {
                URL(uri.toString()).openStream().use { BitmapFactory.decodeStream(it) }
            } catch (_: IOException) {
                null
            }
        }
        if (photo == null) failed = true else bitmap = photo
    }

    Box(modifier.clip(RoundedCornerShape(22.dp))) {
        val photo = bitmap
        if (photo == null) {
            RestaurantPhotoPlaceholder(
                Modifier.fillMaxSize(),
                emoji = emoji,
                label = if (failed) "Photo unavailable" else if (metadata == null) label else "Loading photo…"
            )
        } else {
            Image(
                bitmap = photo.asImageBitmap(),
                contentDescription = "Restaurant photo from Google Maps",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
            val attribution = metadata?.attributions.orEmpty()
            Surface(
                Modifier.align(Alignment.BottomStart).padding(10.dp),
                color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.92f),
                shape = RoundedCornerShape(50)
            ) {
                if (attribution.isBlank()) {
                    Text(
                        text = "Google Maps photo",
                        Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        fontWeight = FontWeight.Medium,
                        maxLines = 1
                    )
                } else {
                    AndroidView(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp).widthIn(max = 300.dp),
                        factory = { viewContext ->
                            TextView(viewContext).apply {
                                textSize = 11f
                                setTextColor(android.graphics.Color.DKGRAY)
                                maxLines = 1
                                ellipsize = TextUtils.TruncateAt.END
                                movementMethod = LinkMovementMethod.getInstance()
                            }
                        },
                        update = { view ->
                            view.text = HtmlCompat.fromHtml(
                                attribution,
                                HtmlCompat.FROM_HTML_MODE_COMPACT
                            )
                        }
                    )
                }
            }
        }

    }
}

private suspend fun Task<com.google.android.libraries.places.api.net.FetchResolvedPhotoUriResponse>.awaitUri(): Uri? =
    suspendCancellableCoroutine { continuation ->
        addOnSuccessListener { response ->
            if (continuation.isActive) continuation.resume(response.uri)
        }.addOnFailureListener {
            if (continuation.isActive) continuation.resume(null)
        }
    }
