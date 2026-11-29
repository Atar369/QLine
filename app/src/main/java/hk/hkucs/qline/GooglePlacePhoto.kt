package hk.hkucs.qline

import android.net.Uri
import android.text.TextUtils
import android.text.method.LinkMovementMethod
import android.util.Log
import android.widget.TextView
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.text.HtmlCompat
import coil.compose.AsyncImage
import com.google.android.gms.tasks.Task
import com.google.android.libraries.places.api.Places
import com.google.android.libraries.places.api.model.PhotoMetadata
import com.google.android.libraries.places.api.model.Place
import com.google.android.libraries.places.api.net.FetchPlaceRequest
import com.google.android.libraries.places.api.net.FetchPlaceResponse
import com.google.android.libraries.places.api.net.FetchResolvedPhotoUriRequest
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

private const val PhotoLogTag = "QLinePlacePhoto"

@Composable
fun GooglePlacePhoto(
    metadata: PhotoMetadata?,
    placeId: String? = null,
    modifier: Modifier = Modifier,
    emoji: String = "🍜",
    label: String = "Restaurant photo"
) {
    val context = LocalContext.current
    var resolvedMetadata by remember(metadata, placeId) { mutableStateOf(metadata) }
    var photoUri by remember(metadata, placeId) { mutableStateOf<Uri?>(null) }
    var imageLoaded by remember(metadata, placeId) { mutableStateOf(false) }
    var loading by remember(metadata, placeId) { mutableStateOf(metadata == null && placeId != null) }
    var failed by remember(metadata, placeId) { mutableStateOf(false) }

    LaunchedEffect(metadata, placeId) {
        resolvedMetadata = metadata
        photoUri = null
        imageLoaded = false
        loading = metadata == null && placeId != null
        failed = false
        var photoMetadata = metadata
        if (photoMetadata == null) {
            val id = placeId ?: return@LaunchedEffect
            if (!Places.isInitialized()) {
                Log.e(PhotoLogTag, "Places SDK is not initialized; cannot load photo for $id")
                loading = false
                failed = true
                return@LaunchedEffect
            }
            val details = Places.createClient(context).fetchPlace(
                FetchPlaceRequest.newInstance(id, listOf(Place.Field.PHOTO_METADATAS))
            ).awaitPhotoMetadata()
            photoMetadata = details.getOrElse {
                Log.e(PhotoLogTag, "Place Details photo metadata request failed for $id", it)
                loading = false
                failed = true
                return@LaunchedEffect
            }
            resolvedMetadata = photoMetadata
            loading = false
            if (photoMetadata == null) {
                Log.w(PhotoLogTag, "Place Details returned no photo metadata for $id")
                return@LaunchedEffect
            }
        }
        if (!Places.isInitialized()) {
            Log.e(PhotoLogTag, "Places SDK is not initialized; cannot resolve photo URI")
            failed = true
            return@LaunchedEffect
        }

        val result = Places.createClient(context).fetchResolvedPhotoUri(
            FetchResolvedPhotoUriRequest.builder(photoMetadata).setMaxWidth(900).build()
        ).awaitUri()
        result.onSuccess { uri ->
            if (uri == null) {
                Log.w(PhotoLogTag, "Places returned an empty photo URI")
                failed = true
            } else {
                photoUri = uri
            }
        }
            .onFailure {
                Log.e(PhotoLogTag, "Places photo URI request failed", it)
                failed = true
            }
    }

    Box(modifier.clip(RoundedCornerShape(22.dp))) {
        val uri = photoUri
        if (uri == null || failed) {
            RestaurantPhotoPlaceholder(
                Modifier.fillMaxSize(),
                emoji = emoji,
                label = if (failed) "Photo unavailable" else if (loading || resolvedMetadata != null) {
                    "Loading photo…"
                } else {
                    label
                }
            )
        } else {
            AsyncImage(
                model = uri,
                contentDescription = "Restaurant photo from Google Maps",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                onSuccess = { imageLoaded = true },
                onError = {
                    Log.e(PhotoLogTag, "Coil failed to load the Places photo URI", it.result.throwable)
                    failed = true
                }
            )
            if (imageLoaded) {
                val attribution = resolvedMetadata?.attributions.orEmpty()
                Surface(
                    Modifier.align(Alignment.BottomStart).padding(10.dp),
                    color = Color.White.copy(alpha = 0.92f),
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
            } else {
                RestaurantPhotoPlaceholder(
                    Modifier.fillMaxSize(),
                    emoji = emoji,
                    label = "Loading photo…"
                )
            }
        }

    }
}

private suspend fun Task<com.google.android.libraries.places.api.net.FetchResolvedPhotoUriResponse>.awaitUri(): Result<Uri?> =
    suspendCancellableCoroutine { continuation ->
        addOnSuccessListener { response ->
            if (continuation.isActive) continuation.resume(Result.success(response.uri))
        }.addOnFailureListener { exception ->
            if (continuation.isActive) continuation.resume(Result.failure(exception))
        }
    }

private suspend fun Task<FetchPlaceResponse>.awaitPhotoMetadata(): Result<PhotoMetadata?> =
    suspendCancellableCoroutine { continuation ->
        addOnSuccessListener { response ->
            if (continuation.isActive) {
                continuation.resume(Result.success(response.place.photoMetadatas?.firstOrNull()))
            }
        }.addOnFailureListener { exception ->
            if (continuation.isActive) continuation.resume(Result.failure(exception))
        }
    }
