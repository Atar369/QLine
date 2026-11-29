package hk.hkucs.qline

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.google.firebase.firestore.FirebaseFirestore

/** Starts the queue-watching service while the customer holds an active ticket. */
@Composable
fun QueueNotificationsEffect(uid: String) {
    val context = LocalContext.current.applicationContext
    var hasActiveTicket by remember(uid) { mutableStateOf(false) }
    var permissionAsked by remember(uid) { mutableStateOf(false) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (hasActiveTicket) QueueWatchService.start(context)
    }

    DisposableEffect(uid) {
        val registration = FirebaseFirestore.getInstance().collection("tickets")
            .whereEqualTo("userId", uid)
            .addSnapshotListener { snapshot, _ ->
                hasActiveTicket = snapshot?.documents.orEmpty().any {
                    val ticket = it.toObject(Ticket::class.java)
                    ticket != null && ticket.status in setOf(Ticket.WAITING, Ticket.CALLED) && !ticket.isMissed()
                }
            }
        onDispose { registration.remove() }
    }

    LaunchedEffect(hasActiveTicket) {
        if (!hasActiveTicket) {
            QueueWatchService.stop(context)
        } else if (QueueWatchService.canNotify(context)) {
            QueueWatchService.start(context)
        } else if (!permissionAsked && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissionAsked = true
            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}
