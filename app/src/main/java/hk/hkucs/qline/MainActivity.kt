package hk.hkucs.qline

import android.os.Bundle
import android.content.pm.PackageManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.ui.unit.dp
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.android.libraries.places.api.Places
import hk.hkucs.qline.ui.theme.QLineTheme
import kotlinx.coroutines.delay

private val db: FirebaseFirestore get() = FirebaseFirestore.getInstance()

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val metadata = packageManager.getApplicationInfo(packageName, PackageManager.GET_META_DATA).metaData
        val mapsApiKey = metadata?.getString("com.google.android.geo.API_KEY").orEmpty()
        if (mapsApiKey.isNotBlank() && !Places.isInitialized()) {
            Places.initializeWithNewPlacesApiEnabled(applicationContext, mapsApiKey)
        }
        enableEdgeToEdge()
        setContent {
            QLineTheme(dynamicColor = false) {
                QLineApp()
            }
        }
    }
}

@Composable
private fun QLineApp() {
    val auth = remember { FirebaseAuth.getInstance() }
    var user by remember { mutableStateOf(auth.currentUser) }
    DisposableEffect(auth) {
        val listener = FirebaseAuth.AuthStateListener { user = it.currentUser }
        auth.addAuthStateListener(listener)
        onDispose { auth.removeAuthStateListener(listener) }
    }

    // Hoisted so messages survive SignInScreen being disposed while the temporary post-signup session exists.
    val authMessages = remember { AuthMessages() }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        if (user == null) SignInScreen(auth, authMessages) else QueueHome(user!!.email, user!!.uid, auth)
    }
}

private class AuthMessages {
    var notice by mutableStateOf<String?>(null)
    var error by mutableStateOf<String?>(null)
    var unverified by mutableStateOf(false)
}

@Composable
private fun SignInScreen(auth: FirebaseAuth, messages: AuthMessages) {
    var email by remember { mutableStateOf("") }
    val passwordState = rememberTextFieldState()
    val confirmState = rememberTextFieldState()
    var showPassword by remember { mutableStateOf(false) }
    var showConfirm by remember { mutableStateOf(false) }
    var notice by messages::notice
    var unverified by messages::unverified
    var isSignUp by remember { mutableStateOf(false) }
    var isRestaurantSignIn by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by messages::error

    fun signIn(emailAddress: String, passwordValue: String, requireVerified: Boolean = false) {
        busy = true
        auth.signInWithEmailAndPassword(emailAddress.trim(), passwordValue)
            .addOnCompleteListener { task ->
                val signedIn = auth.currentUser
                if (task.isSuccessful && requireVerified && signedIn != null && !signedIn.isEmailVerified) {
                    signedIn.sendEmailVerification().addOnCompleteListener { sent ->
                        auth.signOut()
                        busy = false
                        unverified = true
                        if (sent.isSuccessful) {
                            notice = "Your email isn't verified yet. We sent a new verification link to " +
                                "${emailAddress.trim()}. Check your inbox (and spam folder), tap the link, then sign in again."
                        } else {
                            error = "Your email isn't verified, and we couldn't send a new link " +
                                "(${sent.exception?.localizedMessage}). Please try again in a few minutes."
                        }
                    }
                    return@addOnCompleteListener
                }
                busy = false
                if (!task.isSuccessful) error = task.exception?.localizedMessage ?: "Could not sign in."
            }
    }

    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
            .statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.Center
    ) {
        BrandMark()
        Spacer(Modifier.height(30.dp))
        Text(
            if (isRestaurantSignIn) "QLine RESTAURANT CONSOLE" else "HONG KONG, ONE BITE AT A TIME",
            color = Paprika,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(8.dp))
        Text(
            if (isRestaurantSignIn) "Your queue.\nAlways in sync." else "Good food.\nNo long waits.",
            style = MaterialTheme.typography.headlineLarge,
            color = Ink,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(10.dp))
        Text(
            if (isRestaurantSignIn) {
                "Manage your live guest queue. Restaurant accounts are issued by QLine; contact the app developer for access."
            } else {
                "Find your next favorite table and keep your place in line, all in one lovely little app."
            },
            color = Muted
        )
        Spacer(Modifier.height(22.dp))
        RestaurantPhotoPlaceholder(
            Modifier.fillMaxWidth().height(142.dp),
            emoji = "🥢",
            label = "Your Hong Kong food photo",
            imageModel = "https://ichef.bbci.co.uk/images/ic/1920xn/p0g9k54p.jpg.webp",
            credit = "Photo: BBC"
        )
        Spacer(Modifier.height(24.dp))
        OutlinedTextField(
            value = email, onValueChange = { email = it; error = null },
            modifier = Modifier.fillMaxWidth(), label = { Text("Email") }, singleLine = true,
            shape = RoundedCornerShape(16.dp)
        )
        Spacer(Modifier.height(12.dp))
        OutlinedSecureTextField(
            state = passwordState,
            modifier = Modifier.fillMaxWidth(), label = { Text("Password") },
            textObfuscationMode = if (showPassword) TextObfuscationMode.Visible else TextObfuscationMode.RevealLastTyped,
            trailingIcon = {
                TextButton(onClick = { showPassword = !showPassword }) { Text(if (showPassword) "Hide" else "Show") }
            },
            supportingText = if (isSignUp && !isRestaurantSignIn) {
                { Text("At least 8 characters") }
            } else null,
            shape = RoundedCornerShape(16.dp)
        )
        if (isSignUp && !isRestaurantSignIn) {
            Spacer(Modifier.height(12.dp))
            OutlinedSecureTextField(
                state = confirmState,
                modifier = Modifier.fillMaxWidth(), label = { Text("Confirm password") },
                textObfuscationMode = if (showConfirm) TextObfuscationMode.Visible else TextObfuscationMode.RevealLastTyped,
                trailingIcon = {
                    TextButton(onClick = { showConfirm = !showConfirm }) { Text(if (showConfirm) "Hide" else "Show") }
                },
                shape = RoundedCornerShape(16.dp)
            )
        }
        if (notice != null) {
            Spacer(Modifier.height(10.dp))
            Text(notice!!, color = Teal, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
        }
        if (error != null) {
            Spacer(Modifier.height(10.dp))
            Text(error!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        if (!isRestaurantSignIn && !isSignUp) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(
                    enabled = !busy,
                    onClick = {
                        notice = null
                        error = null
                        if (email.isBlank()) {
                            error = "Enter your email above, then tap Forgot password."
                        } else {
                            busy = true
                            auth.sendPasswordResetEmail(email.trim()).addOnCompleteListener { sent ->
                                busy = false
                                if (sent.isSuccessful) {
                                    notice = "If an account exists for ${email.trim()}, we sent a password reset link. " +
                                        "It expires in about 1 hour. Check your inbox and spam folder."
                                } else {
                                    error = sent.exception?.localizedMessage ?: "Could not send the reset email."
                                }
                            }
                        }
                    }
                ) { Text("Forgot password?") }
                if (unverified) {
                    TextButton(
                        enabled = !busy,
                        onClick = {
                            notice = null
                            error = null
                            val pw = passwordState.text.toString()
                            if (email.isBlank() || pw.isEmpty()) {
                                error = "Enter your email and password, then tap Resend."
                            } else {
                                signIn(email, pw, requireVerified = true)
                            }
                        }
                    ) { Text("Resend verification email") }
                }
            }
        }
        Spacer(Modifier.height(18.dp))
        Button(
            onClick = {
                val signingUp = isSignUp && !isRestaurantSignIn
                val password = passwordState.text.toString()
                val confirmPassword = confirmState.text.toString()
                notice = null
                error = null
                if (email.isBlank() || password.isEmpty()) {
                    error = "Enter your email and password."
                } else if (signingUp && password.length < 8) {
                    error = "Password must be at least 8 characters."
                } else if (signingUp && password != confirmPassword) {
                    error = "Passwords do not match."
                } else if (signingUp) {
                    busy = true
                    auth.createUserWithEmailAndPassword(email.trim(), password)
                        .addOnCompleteListener { task ->
                            if (!task.isSuccessful) {
                                busy = false
                                error = task.exception?.localizedMessage ?: "Could not create account."
                            } else {
                                val sentTo = email.trim()
                                task.result.user!!.sendEmailVerification().addOnCompleteListener { sent ->
                                    auth.signOut()
                                    busy = false
                                    isSignUp = false
                                    passwordState.clearText()
                                    confirmState.clearText()
                                    if (sent.isSuccessful) {
                                        notice = "Account created! We sent a verification link to $sentTo. " +
                                            "Check your inbox (and spam folder), tap the link, then sign in here."
                                    } else {
                                        error = "Account created, but the verification email could not be sent " +
                                            "(${sent.exception?.localizedMessage}). Try signing in to resend it."
                                    }
                                }
                            }
                        }
                } else {
                    signIn(email, password, requireVerified = !isRestaurantSignIn)
                }
            },
            modifier = Modifier.fillMaxWidth().height(52.dp),
            enabled = !busy,
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Teal)
        ) {
            if (busy) CircularProgressIndicator(Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
            else Text(
                when {
                    isRestaurantSignIn -> "Sign in to restaurant console"
                    isSignUp -> "Create account"
                    else -> "Sign in"
                },
                fontWeight = FontWeight.SemiBold
            )
        }
        if (!isRestaurantSignIn) {
            Spacer(Modifier.height(12.dp))
            OutlinedButton(
                onClick = { isSignUp = !isSignUp; error = null; notice = null; confirmState.clearText() },
                modifier = Modifier.fillMaxWidth().height(50.dp), shape = RoundedCornerShape(16.dp)
            ) {
                Text(if (isSignUp) "Already have an account? Sign in" else "New to QLine? Create an account")
            }
        } else {
            Spacer(Modifier.height(8.dp))
            TextButton(
                onClick = { isRestaurantSignIn = false; isSignUp = false; error = null },
                modifier = Modifier.align(Alignment.CenterHorizontally)
            ) { Text("Back to customer sign in") }
        }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(
            onClick = {
                error = null
                signIn(DemoData.RESTAURANT_DEMO_EMAIL, DemoData.RESTAURANT_DEMO_PASSWORD)
            },
            modifier = Modifier.fillMaxWidth().height(50.dp),
            enabled = !busy,
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = Ink)
        ) { Text("Try restaurant demo account") }
        Text(
            "${DemoData.RESTAURANT_DEMO_EMAIL} · ${DemoData.RESTAURANT_DEMO_PASSWORD}",
            Modifier.align(Alignment.CenterHorizontally),
            color = Muted,
            style = MaterialTheme.typography.labelSmall
        )
        if (!isRestaurantSignIn) {
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = {
                    busy = true
                    auth.signInAnonymously().addOnCompleteListener {
                        busy = false
                        if (!it.isSuccessful) {
                            error = "Demo sign-in is unavailable. Enable Anonymous authentication in Firebase."
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth().height(50.dp),
                enabled = !busy,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Ink)
            ) { Text("Continue as customer demo") }
        }
        if (!isRestaurantSignIn) {
            Spacer(Modifier.height(8.dp))
            TextButton(
                onClick = { isRestaurantSignIn = true; isSignUp = false; error = null },
                modifier = Modifier.align(Alignment.CenterHorizontally)
            ) { Text("Restaurant team sign in") }
        }
        Spacer(Modifier.height(20.dp))
        Text(
            if (isRestaurantSignIn) "Restaurant access is provisioned by QLine." else "Your place in line updates live.",
            Modifier.align(Alignment.CenterHorizontally),
            color = Muted
        )
    }
}

@Composable
private fun QueueHome(email: String?, uid: String, auth: FirebaseAuth) {
    var membership by remember(uid) { mutableStateOf<StaffMembership?>(null) }
    var membershipLoaded by remember(uid) { mutableStateOf(false) }
    var membershipError by remember(uid) { mutableStateOf<String?>(null) }
    val partners = remember { mutableStateMapOf<String, PartnerRestaurant>() }
    var partnerError by remember { mutableStateOf<String?>(null) }
    val staffRestaurants = remember(uid) { mutableStateMapOf<String, Restaurant>() }
    var selectedRestaurantId by remember(uid) { mutableStateOf<String?>(null) }
    var selectedCustomerRestaurant by remember(uid) { mutableStateOf<Restaurant?>(null) }
    var mapTouchActive by remember(uid) { mutableStateOf(false) }
    var nearby by remember(uid) { mutableStateOf<List<Restaurant>>(emptyList()) }
    var nearbyCenter by remember(uid) { mutableStateOf(com.google.android.gms.maps.model.LatLng(22.3, 114.17)) }
    val pageScrollState = rememberScrollState()
    var detailsTop by remember(uid) { mutableStateOf(0) }
    var showSettings by remember(uid) { mutableStateOf(false) }

    // Land on the top of the restaurant page (photo + name), not on its report form.
    var scrollRequest by remember(uid) { mutableStateOf(0) }
    fun selectRestaurant(restaurant: Restaurant) {
        selectedCustomerRestaurant = restaurant
        scrollRequest++
    }
    LaunchedEffect(scrollRequest) {
        if (scrollRequest > 0) {
            delay(350)
            pageScrollState.animateScrollTo(detailsTop.coerceAtMost(pageScrollState.maxValue))
        }
    }

    DisposableEffect(uid) {
        val registration = db.collection("staffMemberships").document(uid)
            .addSnapshotListener { snapshot, exception ->
                if (exception != null) {
                    membershipError = "Could not verify staff access: ${exception.localizedMessage ?: "try again."}"
                } else {
                    membershipError = null
                    membership = snapshot?.takeIf { it.exists() }?.toObject(StaffMembership::class.java)
                    membershipLoaded = true
                }
            }
        onDispose { registration.remove() }
    }
    DisposableEffect(Unit) {
        val registration = db.collection("partnerRestaurants")
            .whereEqualTo("active", true)
            .addSnapshotListener { snapshot, exception ->
                if (exception != null) {
                    partnerError = "Could not load partner restaurants: ${exception.localizedMessage ?: "try again."}"
                } else {
                    partnerError = null
                    partners.clear()
                    snapshot?.documents?.forEach { document ->
                        document.toObject(PartnerRestaurant::class.java)?.let { partners[document.id] = it }
                    }
                }
            }
        onDispose { registration.remove() }
    }
    DisposableEffect(membership) {
        staffRestaurants.clear()
        val registrations = membership?.restaurantIds.orEmpty().distinct().map { restaurantId ->
            db.collection("partnerRestaurants").document(restaurantId).addSnapshotListener { snapshot, exception ->
                if (exception != null) {
                    partnerError = "Could not load staff restaurant: ${exception.localizedMessage ?: "try again."}"
                } else {
                    val restaurant = snapshot?.takeIf { it.exists() }
                        ?.toObject(PartnerRestaurant::class.java)
                        ?.takeIf { it.active }
                        ?.asRestaurant(restaurantId)
                    if (restaurant == null) staffRestaurants.remove(restaurantId)
                    else staffRestaurants[restaurantId] = restaurant
                    if (selectedRestaurantId !in staffRestaurants.keys) {
                        selectedRestaurantId = staffRestaurants.keys.firstOrNull()
                    }
                }
            }
        }
        onDispose { registrations.forEach { it.remove() } }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Row(
                Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 20.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BrandMark()
                Spacer(Modifier.weight(1f))
                Text(
                    if (email.isNullOrBlank()) "Demo account" else email,
                    Modifier.weight(1f),
                    color = Muted,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = androidx.compose.ui.text.style.TextAlign.End
                )
                Spacer(Modifier.size(8.dp))
                OutlinedButton(onClick = { showSettings = !showSettings }, contentPadding = ButtonDefaults.ContentPadding) {
                    Text(if (showSettings) "Back" else "Settings", style = MaterialTheme.typography.labelMedium)
                }
                Spacer(Modifier.size(6.dp))
                OutlinedButton(onClick = { auth.signOut() }, contentPadding = ButtonDefaults.ContentPadding) {
                    Text("Sign out", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    ) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize()
                .verticalScroll(pageScrollState, enabled = !mapTouchActive)
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            if (showSettings) {
                SettingsPage(uid, email, auth, isStaff = membership != null) { auth.signOut() }
                return@Column
            }
            if (!membershipLoaded && membershipError == null) {
                CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
            } else if (membershipError != null) {
                Text(membershipError!!, color = MaterialTheme.colorScheme.error)
            } else if (membership != null) {
                Text("Restaurant account", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("Staff tools are limited to restaurants assigned by QLine.", color = Muted)
                if (staffRestaurants.isEmpty() && partnerError == null) {
                    Text("No active partner restaurant is assigned to this account.", color = Muted)
                } else {
                    val available = staffRestaurants.values.toList()
                    if (available.size > 1) {
                        available.forEach { restaurant ->
                            OutlinedButton(
                                onClick = { selectedRestaurantId = restaurant.id },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    if (selectedRestaurantId == restaurant.id) "Selected · ${restaurant.name}"
                                    else restaurant.name
                                )
                            }
                        }
                    }
                    val selectedStaffRestaurant = selectedRestaurantId?.let { staffRestaurants[it] }
                    if (selectedStaffRestaurant != null) StaffPanel(selectedStaffRestaurant)
                }
            } else {
                CustomerWelcome()
                QueueNotificationsEffect(uid)
                SavedRestaurantsPanel(uid) { saved ->
                    // Saved snapshots can predate partner status, so prefer live partner data.
                    selectRestaurant(
                        DemoData.restaurants.firstOrNull { it.id == saved.id }
                            ?: partners[saved.id]?.asRestaurant(saved.id)?.copy(
                                requiresOnSiteReport = saved.requiresOnSiteReport
                            ) ?: saved
                    )
                }
                partnerError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                NearbyRestaurantsMap(
                    partners = partners,
                    onRestaurantSelected = { selectRestaurant(it) },
                    onMapTouchChanged = { mapTouchActive = it },
                    onNearbyChanged = { list, center -> nearby = list; nearbyCenter = center }
                )
                if (nearby.isNotEmpty()) {
                    RecommendationPanel(nearby, nearbyCenter) { selectRestaurant(it) }
                }
                selectedCustomerRestaurant?.let { restaurant ->
                    RestaurantDetails(
                        restaurant, uid,
                        Modifier.onGloballyPositioned { detailsTop = it.positionInParent().y.toInt() }
                    ) {
                        if (restaurant.isPartner) CustomerPanel(restaurant)
                        QueueReportsPanel(restaurant)
                    }
                }
            }
            partnerError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Text(
                "Live updates • Official queues are managed by partner staff",
                Modifier.align(Alignment.CenterHorizontally),
                color = Muted,
                style = MaterialTheme.typography.labelSmall
            )
        }
    }
}

@Composable
private fun CustomerWelcome() {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "THE HONG KONG TABLE",
                color = Paprika,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.weight(1f))
            Text("✦  LIVE", color = Teal, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
        }
        Text(
            "A good table\nis closer than you think.",
            color = Ink,
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold
        )
        Text(
            "Discover neighborhood favorites and skip the guesswork on your wait.",
            color = Muted
        )
        RestaurantPhotoPlaceholder(
            Modifier.fillMaxWidth().height(174.dp),
            emoji = "🍽️",
            label = "Add your featured restaurant photo",
            imageModel = "https://aqua.com.hk/wp-content/uploads/2024/04/AQ_Weekend-Brunch-KEY-1-1200x700.jpg",
            credit = "Photo: Aqua Restaurant Group"
        )
    }
}

@Composable
private fun RestaurantDetails(
    restaurant: Restaurant,
    uid: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        GooglePlacePhoto(
            metadata = restaurant.photoMetadata,
            placeId = restaurant.photoPlaceId,
            cuisine = restaurant.cuisine,
            modifier = Modifier.fillMaxWidth().height(190.dp),
        )
        Card(colors = CardDefaults.cardColors(containerColor = Paper), shape = RoundedCornerShape(24.dp)) {
            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        restaurant.name,
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    FavoriteButton(uid, restaurant)
                }
                Text(restaurant.foodCategory.displayLabel, color = Muted)
                Text(restaurant.address, color = Muted)
                restaurant.rating?.let { rating ->
                    Text(
                        "★ ${"%.1f".format(rating)} Google rating · ${restaurant.ratingCount ?: 0} reviews",
                        color = Ink,
                        style = MaterialTheme.typography.labelLarge
                    )
                }
                Text(
                    if (restaurant.isPartner) "Official QLine partner" else "Community queue reports only",
                    color = Teal,
                    style = MaterialTheme.typography.labelMedium
                )
            }
        }
        content()
    }
}

@Composable
private fun CustomerPanel(restaurant: Restaurant) {
    var queue by remember(restaurant.id) { mutableStateOf<Queue?>(null) }
    var mine by remember(restaurant.id) { mutableStateOf<Ticket?>(null) }
    val queueLines = restaurant.activeQueueLines()
    var selectedLine by remember(restaurant.id) {
        mutableStateOf(queueLines.first())
    }
    var queueError by remember(restaurant.id) { mutableStateOf<String?>(null) }
    var ticketError by remember(restaurant.id) { mutableStateOf<String?>(null) }
    var status by remember(restaurant.id) { mutableStateOf<String?>(null) }
    var busy by remember(restaurant.id) { mutableStateOf(false) }
    var partySize by remember(restaurant.id) { mutableStateOf(2L) }
    var clockMillis by remember(restaurant.id) { mutableStateOf(System.currentTimeMillis()) }
    val user = FirebaseAuth.getInstance().currentUser
    val uid = user?.uid ?: return

    LaunchedEffect(restaurant.id) {
        while (true) {
            clockMillis = System.currentTimeMillis()
            delay(30_000)
        }
    }

    DisposableEffect(restaurant.id, uid, selectedLine) {
        val queueReg = db.collection("queues")
            .document(Queue.documentId(restaurant.id, selectedLine))
            .addSnapshotListener { snap, exception ->
            if (exception != null) {
                queueError = "Could not load queue: ${exception.localizedMessage ?: "try again."}"
            } else {
                queue = snap?.toObject(Queue::class.java)
                queueError = null
            }
        }
        // Query by owner instead of reading the document: a missing ticket then yields an empty
        // result rather than a permission error.
        val ticketReg = db.collection("tickets")
            .whereEqualTo("userId", uid)
            .whereEqualTo("queueId", restaurant.id)
            .addSnapshotListener { snap, exception ->
                if (exception != null) {
                    ticketError = "Could not load your ticket: ${exception.localizedMessage ?: "try again."}"
                } else {
                    val ticket = snap?.documents?.firstOrNull()?.toObject(Ticket::class.java)
                        ?.takeIf { it.status in ACTIVE_STATUSES && !it.isStale(restaurant, clockMillis) }
                    mine = ticket
                    if (ticket != null) {
                        selectedLine = Queue.supportedLines(listOf(ticket.queueLine)).first()
                    }
                    ticketError = null
                }
            }
        onDispose { queueReg.remove(); ticketReg.remove() }
    }
    val current = queue?.currentTicketNumber ?: 0L
    val ahead = mine?.let { queue?.peopleAheadOf(it.number) ?: 0 } ?: 0
    val eta = ahead * (queue?.minutesPerPerson ?: 5)
    val isOpen = queue?.isOpen ?: true
    val availability = QueueSchedule.availability(restaurant, clockMillis)
    val ticketLine = if (restaurant.usesPartySizeLines) PartySizeLines.lineFor(partySize) else selectedLine
    val maxParty = if (restaurant.usesPartySizeLines) PartySizeLines.MAX_PARTY_SIZE else Ticket.MAX_PARTY_SIZE
    val canJoin = isOpen && availability.acceptsWalkIns
    val ticket = mine

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        queueError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        ticketError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        if (queueLines.size > 1) {
            QueueLinesOverview(
                restaurantId = restaurant.id,
                lines = queueLines,
                selectedLine = selectedLine,
                myLine = ticket?.queueLine,
                showPartyRanges = restaurant.usesPartySizeLines,
                onLineSelected = { selectedLine = it }
            )
        }
        Card(
            colors = CardDefaults.cardColors(containerColor = Ink),
            shape = RoundedCornerShape(24.dp)
        ) {
            Column(Modifier.fillMaxWidth().padding(22.dp)) {
                Text(
                    "${restaurant.name} · Line $selectedLine",
                    color = Color.White,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(4.dp))
                Text(restaurant.foodCategory.displayLabel, color = Color(0xFFB7C7D8))
                if (availability.status == QueueAvailabilityStatus.CLOSED) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        availability.opensAt?.let { "Queue opens at ${formatClock(it)}" } ?: "Queue closed for now",
                        color = Color(0xFFFFB199),
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Spacer(Modifier.height(22.dp))
                Text("NOW SERVING", color = Color(0xFFB7C7D8), style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(3.dp))
                Text(numberLabel(current), color = Color.White, style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(18.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MetricCard("YOUR NUMBER", mine?.let { numberLabel(it.number) } ?: "—", Modifier.weight(1f), true)
                    MetricCard("AHEAD OF YOU", mine?.let { ahead.toString() } ?: "—", Modifier.weight(1f), true)
                }
            }
        }

        if (ticket != null && ticket.isMissed(clockMillis)) {
            Card(colors = CardDefaults.cardColors(containerColor = Paper), shape = RoundedCornerShape(20.dp)) {
                Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("You missed your turn", color = Ink, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Ticket ${numberLabel(ticket.number)} was called more than ${Ticket.CALLED_GRACE_MINUTES} minutes ago and has expired. " +
                            "Rejoin the queue to get a new number.",
                        color = Muted
                    )
                    Button(
                        onClick = {
                            busy = true; status = null
                            takeTicket(restaurant, uid, ticket.queueLine, ticket.partySize) { _, message ->
                                busy = false
                                status = message ?: "You rejoined the queue."
                            }
                        },
                        enabled = !busy && canJoin,
                        modifier = Modifier.fillMaxWidth().height(54.dp),
                        shape = RoundedCornerShape(16.dp)
                    ) { Text(if (busy) "Please wait" else "Rejoin queue", fontWeight = FontWeight.SemiBold) }
                }
            }
        } else if (ticket != null) {
            val isCalled = ticket.status == Ticket.CALLED || ticket.number == current
            var startAhead by remember(ticket.number, restaurant.id) { mutableStateOf(ahead) }
            if (ahead > startAhead) startAhead = ahead
            Card(colors = CardDefaults.cardColors(containerColor = Mint), shape = RoundedCornerShape(20.dp)) {
                if (isCalled) ConfettiBurst()
                Row(Modifier.fillMaxWidth().padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                    PlaceInLineRing(
                        progress = if (isCalled) 1f else queueProgress(startAhead, ahead),
                        ahead = ahead,
                        called = isCalled
                    )
                    Spacer(Modifier.size(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (ticket.status == Ticket.CALLED || ticket.number == current) "It’s your turn"
                            else "You’re in Line ${ticket.queueLine}",
                            color = Ink, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(4.dp))
                        val called = ticket.status == Ticket.CALLED || ticket.number == current
                        val minutesSinceCall = ticket.calledAt?.let {
                            ((clockMillis - it.toDate().time) / 60_000L).coerceAtLeast(0L)
                        }
                        Text(
                            if (called) {
                                "You can still take your seat within ${Ticket.CALLED_GRACE_MINUTES} minutes of the call" +
                                    (minutesSinceCall?.let { " (called $it min ago)." } ?: ".") +
                                    " After that you must rejoin the queue."
                            } else {
                                "$ahead ${if (ahead == 1) "person" else "people"} ahead · about $eta min · " +
                                    "party of ${ticket.partySize}"
                            },
                            color = Ink
                        )
                    }
                    Button(
                        onClick = {
                            busy = true; status = null
                            cancelTicket(
                                restaurant,
                                uid,
                                Queue.supportedLines(listOf(ticket.queueLine)).first()
                            ) { message -> busy = false; status = message }
                        },
                        enabled = !busy && ticket.status == Ticket.WAITING,
                        colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Ink)
                    ) { Text(if (busy) "Please wait" else "Cancel") }
                }
            }
        } else {
            Text(
                when {
                    !isOpen -> "This restaurant has paused its queue for now."
                    !availability.acceptsWalkIns -> availability.message().orEmpty()
                    else -> "Join the queue to save your place. We’ll keep your estimate up to date."
                },
                color = Muted
            )
            if (canJoin && availability.status == QueueAvailabilityStatus.OPEN) {
                Text(availability.message().orEmpty(), color = Paprika, style = MaterialTheme.typography.labelLarge)
            }
            if (canJoin) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text("Party size", color = Ink, fontWeight = FontWeight.SemiBold)
                        Text("How many people are dining?", color = Muted, style = MaterialTheme.typography.bodySmall)
                    }
                    OutlinedButton(
                        onClick = {
                            partySize--
                            if (restaurant.usesPartySizeLines) selectedLine = PartySizeLines.lineFor(partySize)
                        },
                        enabled = partySize > Ticket.MIN_PARTY_SIZE,
                        contentPadding = ButtonDefaults.ContentPadding
                    ) { Text("−") }
                    Text("$partySize", color = Ink, fontWeight = FontWeight.Bold)
                    OutlinedButton(
                        onClick = {
                            partySize++
                            if (restaurant.usesPartySizeLines) selectedLine = PartySizeLines.lineFor(partySize)
                        },
                        enabled = partySize < maxParty,
                        contentPadding = ButtonDefaults.ContentPadding
                    ) { Text("+") }
                }
            }
            if (restaurant.usesPartySizeLines) {
                Text(
                    "A party of $partySize queues in Line $ticketLine (${PartySizeLines.rangeLabel(ticketLine)}).",
                    color = Paprika,
                    style = MaterialTheme.typography.labelLarge
                )
            }
            Button(
                onClick = {
                    busy = true; status = null
                    takeTicket(restaurant, uid, ticketLine, partySize) { result, message ->
                        busy = false
                        status = message ?: if (result?.alreadyActive == true) {
                            "You already have an active ticket here."
                        } else {
                            "Your Line $ticketLine ticket is ready."
                        }
                    }
                },
                enabled = !busy && canJoin,
                modifier = Modifier.fillMaxWidth().height(54.dp),
                shape = RoundedCornerShape(16.dp)
            ) {
                if (busy) CircularProgressIndicator(Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
                else Text(
                    when {
                        !isOpen -> "Queue paused"
                        !availability.acceptsWalkIns -> "Walk-in queue closed"
                        else -> "Take Line $ticketLine ticket"
                    },
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
        if (status != null) Text(status!!, color = if (status!!.startsWith("Could")) MaterialTheme.colorScheme.error else Color(0xFF32755C))
        Card(colors = CardDefaults.cardColors(containerColor = Paper), shape = RoundedCornerShape(20.dp)) {
            Column(Modifier.fillMaxWidth().padding(18.dp)) {
                Text("Enjoy your time nearby", fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(5.dp))
                Text(
                    "Wait anywhere nearby. QLine will remind you when you are ${NEAR_ALERT_THRESHOLD} places away " +
                        "and when you are called, and keeps your position in your notifications.",
                    color = Muted
                )
            }
        }
    }
}

@Composable
private fun StaffPanel(restaurant: Restaurant) {
    var queue by remember(restaurant.id) { mutableStateOf<Queue?>(null) }
    val queueLines = restaurant.activeQueueLines()
    var selectedLine by remember(restaurant.id) {
        mutableStateOf(queueLines.first())
    }
    val tickets = remember(restaurant.id) { mutableStateListOf<Ticket>() }
    var message by remember(restaurant.id) { mutableStateOf<String?>(null) }
    var queueError by remember(restaurant.id) { mutableStateOf<String?>(null) }
    var ticketError by remember(restaurant.id) { mutableStateOf<String?>(null) }
    var busy by remember(restaurant.id) { mutableStateOf(false) }
    DisposableEffect(restaurant.id, selectedLine) {
        val queueReg = db.collection("queues")
            .document(Queue.documentId(restaurant.id, selectedLine))
            .addSnapshotListener { snap, exception ->
            if (exception != null) {
                queueError = "Could not load queue: ${exception.localizedMessage ?: "try again."}"
            } else {
                queue = snap?.toObject(Queue::class.java)
                queueError = null
            }
        }
        val ticketsReg = db.collection("tickets").whereEqualTo("queueId", restaurant.id)
            .addSnapshotListener { snap, exception ->
                if (exception != null) {
                    ticketError = "Could not load tickets: ${exception.localizedMessage ?: "try again."}"
                } else {
                    tickets.clear()
                    snap?.documents?.mapNotNullTo(tickets) {
                        it.toObject(Ticket::class.java)?.takeUnless { t -> t.isStale(restaurant) }
                    }
                    ticketError = null
                }
            }
        onDispose { queueReg.remove(); ticketsReg.remove() }
    }
    val current = queue?.currentTicketNumber ?: 0L
    val lineTickets = tickets.filter { it.queueLine == selectedLine }
    val serving = lineTickets.filter { it.status == Ticket.CALLED }.maxByOrNull { it.number }
    val next = lineTickets.filter { it.status == Ticket.WAITING && it.number > current }.minByOrNull { it.number }
    val waitingCount = lineTickets.count { it.status == Ticket.WAITING }
    val isOpen = queue?.isOpen ?: true
    val minutesPerPerson = queue?.minutesPerPerson ?: 5L

    var showDashboard by remember(restaurant.id) { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = !showDashboard, onClick = { showDashboard = false }, label = { Text("Queue") })
            FilterChip(selected = showDashboard, onClick = { showDashboard = true }, label = { Text("Dashboard") })
        }
        if (showDashboard) {
            StaffDashboard(restaurant.id)
            return@Column
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("RESTAURANT OPERATIONS", color = Paprika, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
            Text("Live queue dashboard", color = Ink, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text("Changes appear instantly for guests holding a QLine ticket.", color = Muted)
        }
        if (queueLines.size > 1) {
            QueueLineSelector(
                lines = queueLines,
                selectedLine = selectedLine,
                onLineSelected = { selectedLine = it },
                label = "Manage queue line",
                showPartyRanges = restaurant.usesPartySizeLines
            )
        }
        queueError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        ticketError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Card(colors = CardDefaults.cardColors(containerColor = Ink), shape = RoundedCornerShape(24.dp)) {
            Column(Modifier.fillMaxWidth().padding(22.dp)) {
                Text(
                    "${restaurant.name} · Line $selectedLine",
                    color = Color(0xFFB7C7D8),
                    style = MaterialTheme.typography.labelLarge
                )
                Spacer(Modifier.height(12.dp))
                Text(if (isOpen) "Accepting guests" else "Queue paused", color = if (isOpen) Color(0xFF9BC7B1) else Color(0xFFB7C7D8), fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(12.dp))
                Text("Current ticket", color = Color(0xFFB7C7D8))
                Text(serving?.let { numberLabel(it.number) } ?: "—", style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold, color = Color.White)
                HorizontalDivider(Modifier.padding(vertical = 18.dp), color = Color(0xFF526477))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Up next", color = Color(0xFFB7C7D8))
                        Text(next?.let { "${numberLabel(it.number)} · party of ${it.partySize}" } ?: "No one waiting", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = Color.White)
                    }
                    Text("$waitingCount waiting", color = Color(0xFFB7C7D8), style = MaterialTheme.typography.labelMedium)
                }
            }
        }
        Card(colors = CardDefaults.cardColors(containerColor = Paper), shape = RoundedCornerShape(20.dp)) {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                Text("Auto-estimated: $minutesPerPerson min per guest", color = Ink, fontWeight = FontWeight.SemiBold)
                Text(
                    "Tuned automatically from how quickly you call tickets. Customer ETAs use this.",
                    color = Muted, style = MaterialTheme.typography.bodySmall
                )
            }
        }
        next?.let {
            Text("Up next is a party of ${it.partySize}.", color = Muted)
        }
        Button(
            onClick = {
                busy = true; message = null
                callNext(restaurant, selectedLine) { called, error ->
                    busy = false
                    message = error ?: if (called) "Next ticket called." else "The queue is clear."
                }
            },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth().height(54.dp),
            shape = RoundedCornerShape(16.dp)
        ) { Text(if (busy) "Updating…" else "Call next", fontWeight = FontWeight.SemiBold) }
        OutlinedButton(
            onClick = {
                busy = true; message = null
                setQueueOpen(restaurant, selectedLine, !isOpen) { error ->
                    busy = false
                    message = error ?: if (isOpen) "Queue paused." else "Queue is open."
                }
            },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth().height(50.dp),
            shape = RoundedCornerShape(16.dp)
        ) { Text(if (isOpen) "Pause queue" else "Open queue") }
        OutlinedButton(
            onClick = {
                busy = true; message = null
                resetQueue(restaurant, selectedLine) { error ->
                    busy = false
                    message = error ?: "Queue reset."
                }
            },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth().height(50.dp),
            shape = RoundedCornerShape(16.dp)
        ) { Text("Reset queue") }
        if ((queue?.nextTicketNumber ?: 0L) > Ticket.MAX_TICKET_NUMBER) {
            Text(
                "Line $selectedLine has used all ${Ticket.MAX_TICKET_NUMBER} ticket numbers. Reset the queue so customers can join again.",
                color = Paprika, fontWeight = FontWeight.SemiBold
            )
        }
        if (message != null) Text(message!!, color = Muted)
        Text("This account is provisioned for this QLine partner.", color = Muted, style = MaterialTheme.typography.bodySmall)
    }
}

private fun Restaurant.activeQueueLines(): List<String> =
    if (usesPartySizeLines) Queue.SUPPORTED_LINES else Queue.supportedLines(queueLines)

/** Shows every line's live progress at once; tapping a line shows its details below. */
@Composable
private fun QueueLinesOverview(
    restaurantId: String,
    lines: List<String>,
    selectedLine: String,
    myLine: String?,
    showPartyRanges: Boolean,
    onLineSelected: (String) -> Unit
) {
    val queues = remember(restaurantId) { mutableStateMapOf<String, Queue>() }
    DisposableEffect(restaurantId, lines) {
        val registrations = lines.map { line ->
            db.collection("queues").document(Queue.documentId(restaurantId, line))
                .addSnapshotListener { snap, _ ->
                    val value = snap?.toObject(Queue::class.java)
                    if (value == null) queues.remove(line) else queues[line] = value
                }
        }
        onDispose { registrations.forEach { it.remove() } }
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            if (showPartyRanges) "Queue lines by party size (tap to view)" else "Queue lines (tap to view)",
            color = Muted,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            lines.forEach { line ->
                val queue = queues[line]
                val selected = line == selectedLine
                val textColor = if (selected) Color.White else Ink
                Card(
                    onClick = { onLineSelected(line) },
                    modifier = Modifier.weight(1f),
                    colors = CardDefaults.cardColors(containerColor = if (selected) Teal else Color.White),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Line $line", color = textColor, fontWeight = FontWeight.Bold)
                        if (showPartyRanges) {
                            Text(PartySizeLines.rangeLabel(line), color = textColor, style = MaterialTheme.typography.labelSmall)
                        }
                        Text(
                            "Serving ${numberLabel(queue?.currentTicketNumber ?: 0L)}",
                            color = textColor,
                            style = MaterialTheme.typography.labelMedium
                        )
                        Text(
                            "${queue?.waitingNumbers?.size ?: 0} waiting",
                            color = textColor,
                            style = MaterialTheme.typography.labelSmall
                        )
                        if (line == myLine) {
                            Text(
                                "Your line",
                                color = if (selected) Color.White else Paprika,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QueueLineSelector(
    lines: List<String>,
    selectedLine: String,
    onLineSelected: (String) -> Unit,
    label: String,
    showPartyRanges: Boolean = false
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, color = Muted, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            lines.forEach { line ->
                FilterChip(
                    selected = selectedLine == line,
                    onClick = { onLineSelected(line) },
                    label = { Text(if (showPartyRanges) "Line $line · ${PartySizeLines.rangeLabel(line)}" else "Line $line") }
                )
            }
        }
    }
}

@Composable
private fun BrandMark() {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        Surface(Modifier.size(38.dp), shape = RoundedCornerShape(12.dp), color = Teal) {
            BoxCenter { Text("Q", color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge) }
        }
        Text("QLine", color = Ink, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun BoxCenter(content: @Composable () -> Unit) {
    androidx.compose.foundation.layout.Box(contentAlignment = Alignment.Center, content = { content() })
}

@Composable
private fun MetricCard(label: String, value: String, modifier: Modifier = Modifier, dark: Boolean = false) {
    Column(
        modifier.background(if (dark) Color(0xFF203950) else Color.White, RoundedCornerShape(16.dp)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Text(label, color = if (dark) Color(0xFFB7C7D8) else Muted, style = MaterialTheme.typography.labelSmall)
        Text(value, color = if (dark) Color.White else Ink, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
    }
}

private data class TakeTicketResult(val number: Long, val alreadyActive: Boolean)

private val ACTIVE_STATUSES = setOf(Ticket.WAITING, Ticket.CALLED)

private fun takeTicket(
    restaurant: Restaurant,
    uid: String,
    line: String,
    partySize: Long,
    callback: (TakeTicketResult?, String?) -> Unit
) {
    val availability = QueueSchedule.availability(restaurant)
    if (!availability.acceptsWalkIns) {
        callback(null, "Could not take a ticket: ${availability.message()}")
        return
    }
    if (restaurant.usesPartySizeLines && PartySizeLines.lineFor(partySize) != line) {
        callback(null, "Could not take a ticket: a party of $partySize must join Line ${PartySizeLines.lineFor(partySize)}.")
        return
    }
    db.collection("tickets").whereEqualTo("userId", uid).whereEqualTo("queueId", restaurant.id).get()
        .addOnSuccessListener { snapshot ->
        val old = snapshot.documents.firstOrNull()?.toObject(Ticket::class.java)
        if (old != null && old.status == Ticket.WAITING && old.isStale(restaurant)) {
            // Clear yesterday's ticket first; the rules only allow rejoining a finished ticket.
            cancelTicket(restaurant, uid, old.queueLine) { takeFreshTicket(restaurant, uid, line, partySize, callback) }
        } else {
            takeFreshTicket(restaurant, uid, line, partySize, callback)
        }
    }.addOnFailureListener { callback(null, "Could not take a ticket: ${it.localizedMessage ?: "try again."}") }
}

private fun takeFreshTicket(
    restaurant: Restaurant,
    uid: String,
    line: String,
    partySize: Long,
    callback: (TakeTicketResult?, String?) -> Unit
) {
    val queueRef = db.collection("queues").document(Queue.documentId(restaurant.id, line))
    val ticketRef = db.collection("tickets").document("${restaurant.id}_$uid")
    db.runTransaction { transaction ->
        val queueSnapshot = transaction.get(queueRef)
        val ticketSnapshot = transaction.get(ticketRef)
        val existing = ticketSnapshot.toObject(Ticket::class.java)
        if (existing != null && existing.status in ACTIVE_STATUSES && !existing.isStale(restaurant) && !existing.isMissed()) {
            return@runTransaction TakeTicketResult(existing.number, true)
        }
        val queue = queueSnapshot.toObject(Queue::class.java) ?: Queue.seed(restaurant.name)
        if (!queue.isOpen) throw IllegalStateException("This restaurant has paused its queue.")
        val number = queue.nextTicketNumber
        if (number > Ticket.MAX_TICKET_NUMBER) {
            throw IllegalStateException("This line has reached ticket ${Ticket.MAX_TICKET_NUMBER}. Please ask the restaurant to reset the queue.")
        }
        if (queueSnapshot.exists()) {
            transaction.update(
                queueRef,
                mapOf(
                    "nextTicketNumber" to number + 1,
                    "waitingNumbers" to queue.waitingNumbers + number
                )
            )
        } else {
            transaction.set(
                queueRef,
                Queue.seed(restaurant.name, restaurant.id, line).copy(
                    nextTicketNumber = number + 1,
                    waitingNumbers = listOf(number)
                ).toMap()
            )
        }
        transaction.set(
            ticketRef,
            Ticket(
                restaurant.id, number, uid, Ticket.WAITING, line,
                partySize.coerceIn(Ticket.MIN_PARTY_SIZE, Ticket.MAX_PARTY_SIZE)
            ).toMap()
        )
        TakeTicketResult(number, false)
    }.addOnSuccessListener {
        if (!it.alreadyActive) recordQueueHistory(uid, restaurant)
        callback(it, null)
    }
        .addOnFailureListener { callback(null, "Could not take a ticket: ${it.localizedMessage ?: "try again."}") }
}

private fun cancelTicket(restaurant: Restaurant, uid: String, line: String, callback: (String) -> Unit) {
    val queueRef = db.collection("queues").document(Queue.documentId(restaurant.id, line))
    val ticketRef = db.collection("tickets").document("${restaurant.id}_$uid")
    db.runTransaction { transaction ->
        val queueSnapshot = transaction.get(queueRef)
        val snapshot = transaction.get(ticketRef)
        val ticket = snapshot.toObject(Ticket::class.java)
        if (ticket?.status == Ticket.WAITING) {
            val queue = queueSnapshot.toObject(Queue::class.java) ?: Queue.seed(restaurant.name)
            transaction.update(ticketRef, "status", Ticket.CANCELLED)
            transaction.update(queueRef, "waitingNumbers", queue.waitingNumbers.filterNot { it == ticket.number })
        }
        null
    }.addOnSuccessListener { callback("Ticket cancelled.") }
        .addOnFailureListener { callback("Could not cancel: ${it.localizedMessage ?: "try again."}") }
}

private fun callNext(restaurant: Restaurant, line: String, callback: (Boolean, String?) -> Unit) {
    val queueRef = db.collection("queues").document(Queue.documentId(restaurant.id, line))
    val ticketQuery = db.collection("tickets").whereEqualTo("queueId", restaurant.id)
    ticketQuery.get().addOnSuccessListener { snapshot ->
        val tickets = snapshot.documents.mapNotNull { it.toObject(Ticket::class.java) }
            .filter { it.queueLine == line }
        val next = tickets.filter { it.status == Ticket.WAITING }.minByOrNull { it.number }
        val nextRef = next?.let { db.collection("tickets").document("${it.queueId}_${it.userId}") }
        db.runTransaction { transaction ->
            val queueSnapshot = transaction.get(queueRef)
            val nextSnapshot = nextRef?.let(transaction::get)
            val queue = queueSnapshot.toObject(Queue::class.java) ?: Queue.seed(restaurant.name)
            val nextStillWaiting = nextSnapshot?.toObject(Ticket::class.java)?.let {
                it.status == Ticket.WAITING && it.number > queue.currentTicketNumber
            } ?: false
            val nowMillis = System.currentTimeMillis()
            val tunedMinutes = tunedMinutesPerPerson(queue.minutesPerPerson, queue.lastCalledAt?.toDate()?.time, nowMillis)
            if (nextStillWaiting) {
                transaction.update(nextRef, mapOf("status" to Ticket.CALLED, "calledAt" to FieldValue.serverTimestamp()))
                val calledTicket = nextSnapshot.toObject(Ticket::class.java)!!
                transaction.set(
                    db.collection("serviceLogs").document(),
                    mapOf(
                        "restaurantId" to restaurant.id,
                        "queueLine" to line,
                        "ticketNumber" to calledTicket.number,
                        "partySize" to calledTicket.partySize,
                        "joinedAt" to (calledTicket.joinedAt ?: Timestamp.now()),
                        "calledAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            if (!queueSnapshot.exists()) {
                transaction.set(
                    queueRef,
                    Queue.seed(restaurant.name, restaurant.id, line).copy(
                        minutesPerPerson = tunedMinutes,
                        currentTicketNumber = if (nextStillWaiting) next.number else queue.currentTicketNumber,
                        nextTicketNumber = if (nextStillWaiting) maxOf(queue.nextTicketNumber, next.number + 1) else queue.nextTicketNumber,
                        waitingNumbers = if (nextStillWaiting) queue.waitingNumbers.filterNot { it == next.number } else queue.waitingNumbers
                    ).toMap()
                )
            } else if (nextStillWaiting) {
                transaction.update(
                    queueRef,
                    mapOf(
                        "currentTicketNumber" to next.number,
                        "minutesPerPerson" to tunedMinutes,
                        "lastCalledAt" to FieldValue.serverTimestamp(),
                        "waitingNumbers" to queue.waitingNumbers.filterNot { it == next.number }
                    )
                )
            }
            nextStillWaiting
        }.addOnSuccessListener { callback(it, null) }
            .addOnFailureListener { callback(false, "Could not update queue: ${it.localizedMessage ?: "try again."}") }
    }.addOnFailureListener { callback(false, "Could not load queue: ${it.localizedMessage ?: "try again."}") }
}

private fun resetQueue(restaurant: Restaurant, line: String, callback: (String?) -> Unit) {
    val queueRef = db.collection("queues").document(Queue.documentId(restaurant.id, line))
    val ticketQuery = db.collection("tickets").whereEqualTo("queueId", restaurant.id)
    ticketQuery.get().addOnSuccessListener { snapshot ->
        val lineTickets = snapshot.documents.filter {
            it.toObject(Ticket::class.java)?.queueLine == line
        }
        if (lineTickets.size > 499) {
            callback("Could not reset queue: too many tickets to reset in one operation.")
            return@addOnSuccessListener
        }
        val batch = db.batch()
        lineTickets.forEach { batch.update(it.reference, "status", Ticket.CANCELLED) }
        batch.set(queueRef, Queue.seed(restaurant.name, restaurant.id, line).toMap())
        batch.commit().addOnSuccessListener { callback(null) }
            .addOnFailureListener { callback("Could not reset queue: ${it.localizedMessage ?: "try again."}") }
    }.addOnFailureListener { callback("Could not load queue: ${it.localizedMessage ?: "try again."}") }
}

private fun setQueueOpen(restaurant: Restaurant, line: String, isOpen: Boolean, callback: (String?) -> Unit) {
    val queueRef = db.collection("queues").document(Queue.documentId(restaurant.id, line))
    db.runTransaction { transaction ->
        val snapshot = transaction.get(queueRef)
        if (snapshot.exists()) {
            transaction.update(queueRef, "isOpen", isOpen)
        } else {
            transaction.set(
                queueRef,
                Queue.seed(restaurant.name, restaurant.id, line).copy(isOpen = isOpen).toMap()
            )
        }
        null
    }.addOnSuccessListener { callback(null) }
        .addOnFailureListener { callback("Could not update queue: ${it.localizedMessage ?: "try again."}") }
}

private fun numberLabel(number: Long) = if (number == 0L) "—" else number.toString().padStart(3, '0')

private val Ink = Color(0xFF292C27)
private val Muted = Color(0xFF79776F)
private val Teal = Color(0xFF28664E)
private val Paprika = Color(0xFFD85F43)
private val Paper = Color(0xFFFFFCF7)
private val Mint = Color(0xFFE4EFE4)
private val Line = Color(0xFFE7E0D5)
