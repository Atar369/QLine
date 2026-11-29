package hk.hkucs.qline

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration

/**
 * Keeps a live notification for the customer's active tickets and delivers the "10 away" and
 * "you've been called" alerts while the app is in the background.
 */
class QueueWatchService : Service() {
    private val db get() = FirebaseFirestore.getInstance()
    private val auth get() = FirebaseAuth.getInstance()
    private val tickets = mutableMapOf<String, Ticket>()
    private val queues = mutableMapOf<String, Queue>()
    private val names = mutableMapOf<String, String>()
    private val queueRegistrations = mutableMapOf<String, ListenerRegistration>()
    private val nameRegistrations = mutableMapOf<String, ListenerRegistration>()
    private var ticketRegistration: ListenerRegistration? = null
    private var started = false

    private val authListener = FirebaseAuth.AuthStateListener { if (it.currentUser == null) stopWatching() }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannels(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val uid = auth.currentUser?.uid
        if (uid == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        enterForeground(statusNotification(emptyList()))
        if (!started) {
            started = true
            auth.addAuthStateListener(authListener)
            ticketRegistration = db.collection("tickets").whereEqualTo("userId", uid)
                .addSnapshotListener { snapshot, _ ->
                    snapshot ?: return@addSnapshotListener
                    tickets.clear()
                    snapshot.documents.forEach { document ->
                        val ticket = document.toObject(Ticket::class.java) ?: return@forEach
                        if (ticket.status in ACTIVE_TICKET_STATUSES && !ticket.isMissed()) tickets[document.id] = ticket
                    }
                    syncListeners()
                    refresh()
                }
        }
        return START_NOT_STICKY
    }

    private fun syncListeners() {
        (queueRegistrations.keys - tickets.keys).forEach { key ->
            queueRegistrations.remove(key)?.remove()
            queues.remove(key)
        }
        tickets.forEach { (key, ticket) ->
            if (key !in queueRegistrations) {
                val line = Queue.supportedLines(listOf(ticket.queueLine)).first()
                queueRegistrations[key] = db.collection("queues")
                    .document(Queue.documentId(ticket.queueId, line))
                    .addSnapshotListener { snapshot, _ ->
                        queues[key] = snapshot?.toObject(Queue::class.java) ?: Queue()
                        refresh()
                    }
            }
            if (ticket.queueId !in nameRegistrations) {
                nameRegistrations[ticket.queueId] = db.collection("partnerRestaurants")
                    .document(ticket.queueId)
                    .addSnapshotListener { snapshot, _ ->
                        snapshot?.getString("name")?.let { names[ticket.queueId] = it }
                        refresh()
                    }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun refresh() {
        if (tickets.isEmpty()) {
            stopWatching()
            return
        }
        val views = tickets.map { (key, ticket) ->
            TicketView(key, ticket, names[ticket.queueId] ?: "Your restaurant", queues[key])
        }
        views.forEach(::deliverAlerts)
        NotificationManagerCompat.from(this).let { manager ->
            if (canNotify(this)) manager.notify(STATUS_NOTIFICATION_ID, statusNotification(views))
        }
    }

    @SuppressLint("MissingPermission")
    private fun deliverAlerts(view: TicketView) {
        val queue = view.queue ?: return
        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        val ticketKey = "${view.key}:${view.ticket.number}"
        val ahead = queue.peopleAheadOf(view.ticket.number)
        val due = dueAlerts(
            view.ticket.status,
            ahead,
            alreadyNear = prefs.getBoolean("$ticketKey:near", false),
            alreadyCalled = prefs.getBoolean("$ticketKey:called", false)
        )
        due.forEach { alert ->
            prefs.edit().putBoolean("$ticketKey:${if (alert == QueueAlert.NEAR) "near" else "called"}", true).apply()
            QueueFeedback.play(this, alert)
            if (!canNotify(this)) return@forEach
            val (title, text) = when (alert) {
                QueueAlert.NEAR -> if (ahead == 0) {
                    "You're next at ${view.restaurantName}" to "Head to the restaurant now — you're up next."
                } else {
                    "Only $ahead ahead of you at ${view.restaurantName}" to
                        "Start heading over. Your ticket is ${numberText(view.ticket.number)}."
                }
                QueueAlert.CALLED ->
                    "It's your turn at ${view.restaurantName}" to
                        "Ticket ${numberText(view.ticket.number)} was called. Please arrive within " +
                        "${Ticket.SEAT_HOLD_MINUTES} minutes to keep your seat. After " +
                        "${Ticket.CALLED_GRACE_MINUTES} minutes you must rejoin the queue."
            }
            val notification = NotificationCompat.Builder(this, ALERT_CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_queue)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setAutoCancel(true)
                .setContentIntent(openAppIntent())
                .build()
            NotificationManagerCompat.from(this).notify(ticketKey.hashCode(), notification)
        }
    }

    private fun statusNotification(views: List<TicketView>): Notification {
        val lines = views.map { view ->
            val queue = view.queue
            val number = numberText(view.ticket.number)
            when {
                view.ticket.status == Ticket.CALLED ->
                    "${view.restaurantName} · Line ${view.ticket.queueLine} · $number · your turn, find the staff"
                queue == null -> "${view.restaurantName} · Line ${view.ticket.queueLine} · $number"
                else -> {
                    val ahead = queue.peopleAheadOf(view.ticket.number)
                    "${view.restaurantName} · Line ${view.ticket.queueLine} · $number · $ahead ahead · ~${ahead * queue.minutesPerPerson} min"
                }
            }
        }
        return NotificationCompat.Builder(this, STATUS_CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_queue)
            .setContentTitle(if (views.isEmpty()) "QLine" else "Your place in line")
            .setContentText(lines.firstOrNull() ?: "Checking your queue…")
            .setStyle(NotificationCompat.BigTextStyle().bigText(lines.joinToString("\n").ifEmpty { "Checking your queue…" }))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(openAppIntent())
            .build()
    }

    private fun enterForeground(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(STATUS_NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(STATUS_NOTIFICATION_ID, notification)
        }
    }

    private fun openAppIntent() = PendingIntent.getActivity(
        this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    private fun stopWatching() {
        releaseListeners()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun releaseListeners() {
        ticketRegistration?.remove()
        ticketRegistration = null
        queueRegistrations.values.forEach { it.remove() }
        queueRegistrations.clear()
        nameRegistrations.values.forEach { it.remove() }
        nameRegistrations.clear()
        if (started) auth.removeAuthStateListener(authListener)
        started = false
    }

    // Android 15 caps data-sync foreground services; stop cleanly when the system asks.
    override fun onTimeout(startId: Int, fgsType: Int) {
        stopWatching()
    }

    override fun onDestroy() {
        releaseListeners()
        super.onDestroy()
    }

    private data class TicketView(val key: String, val ticket: Ticket, val restaurantName: String, val queue: Queue?)

    companion object {
        private const val STATUS_CHANNEL = "queue_status"
        private const val ALERT_CHANNEL = "queue_alerts"
        private const val STATUS_NOTIFICATION_ID = 1001
        private const val PREFS = "queue_alerts"
        private val ACTIVE_TICKET_STATUSES = setOf(Ticket.WAITING, Ticket.CALLED)

        private fun numberText(number: Long) = "#" + number.toString().padStart(3, '0')

        fun canNotify(context: Context): Boolean =
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED

        fun start(context: Context) {
            ContextCompat.startForegroundService(context, Intent(context, QueueWatchService::class.java))
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, QueueWatchService::class.java))
        }

        fun createChannels(context: Context) {
            val manager = context.getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(
                NotificationChannel(STATUS_CHANNEL, "Your place in line", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Live position while you wait in a QLine queue"
                }
            )
            manager.createNotificationChannel(
                NotificationChannel(ALERT_CHANNEL, "Queue alerts", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "Reminders when you are close to the front and when you are called"
                }
            )
        }
    }
}
