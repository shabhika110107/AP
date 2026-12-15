package com.ap.app

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.ap.core.Campus
import com.ap.core.CampusEvent
import com.ap.core.CampusState
import com.ap.core.CampusTracker
import com.ap.core.LatLng
import com.ap.core.WelcomeThrottle
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingClient
import com.google.android.gms.location.GeofencingEvent
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority

/** Parses the packaged campus data once per process. Shared by UI, geofence receivers and services. */
object CampusRepo {
    @Volatile private var cached: Campus? = null
    fun get(ctx: Context): Campus = cached ?: synchronized(this) {
        cached ?: Campus.parse(ctx.applicationContext.assets.open("campus.json").bufferedReader().readText()).also { cached = it }
    }
}

object Notifications {
    const val CH_WELCOME = "campus_welcome"
    const val CH_NAV = "navigation"
    const val ID_WELCOME = 1001
    const val ID_NAV = 1002

    fun ensureChannels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH_WELCOME, "Campus arrival", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "A welcome message when you arrive on campus"
        })
        nm.createNotificationChannel(NotificationChannel(CH_NAV, "Active navigation", NotificationManager.IMPORTANCE_LOW).apply {
            description = "Shows while AccessPath is guiding you"
        })
    }

    fun canPost(ctx: Context) = Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun open(ctx: Context) = PendingIntent.getActivity(
        ctx, 0, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    @SuppressLint("MissingPermission")
    fun welcome(ctx: Context, campusName: String) {
        if (!canPost(ctx)) return
        ensureChannels(ctx)
        val n = NotificationCompat.Builder(ctx, CH_WELCOME)
            .setSmallIcon(R.drawable.ic_stat_ap)
            .setContentTitle("Welcome to $campusName!")
            .setContentText("AccessPath is ready. Find your destination and navigate your campus.")
            .setStyle(NotificationCompat.BigTextStyle().bigText("AccessPath is ready. Find your destination and navigate your campus."))
            .setContentIntent(open(ctx)).setAutoCancel(true).setCategory(NotificationCompat.CATEGORY_RECOMMENDATION).build()
        ctx.getSystemService(NotificationManager::class.java).notify(ID_WELCOME, n)
    }

    fun navigation(ctx: Context, title: String, text: String): Notification {
        ensureChannels(ctx)
        return NotificationCompat.Builder(ctx, CH_NAV).setSmallIcon(R.drawable.ic_stat_ap)
            .setContentTitle(title).setContentText(text).setOngoing(true).setOnlyAlertOnce(true)
            .setContentIntent(open(ctx)).setCategory(NotificationCompat.CATEGORY_NAVIGATION).build()
    }

    @SuppressLint("MissingPermission")
    fun updateNavigation(ctx: Context, title: String, text: String) {
        if (!canPost(ctx)) return
        ctx.getSystemService(NotificationManager::class.java).notify(ID_NAV, navigation(ctx, title, text))
    }
}

/**
 * Evaluates real fixes against the surveyed boundary, persisting hysteresis state so it survives the
 * process being killed between geofence wake-ups. Used by both the foreground UI and background receivers.
 */
object CampusMonitor {
    private val throttle = WelcomeThrottle()

    fun tracker(ctx: Context, campus: Campus): CampusTracker? {
        val poly = campus.polygon ?: return null
        val p = Prefs(ctx)
        return CampusTracker(
            poly, initial = p.campusState, initialPending = p.campusPending, initialCount = p.campusPendingCount,
        )
    }

    fun persist(ctx: Context, t: CampusTracker) {
        val p = Prefs(ctx); p.campusState = t.state; p.campusPending = t.pending; p.campusPendingCount = t.count
    }

    /** Returns the event if a boundary crossing was confirmed. Posts the welcome notification on entry. */
    fun process(ctx: Context, campus: Campus, pos: LatLng, accuracy: Double): CampusEvent? {
        val t = tracker(ctx, campus) ?: return null
        val ev = t.update(pos, accuracy)
        persist(ctx, t)
        if (ev == CampusEvent.ENTERED) {
            val p = Prefs(ctx)
            val now = System.currentTimeMillis()
            if (p.welcomeEnabled && throttle.shouldNotify(p.lastWelcomeMs.takeIf { it > 0 }, now)) {
                Notifications.welcome(ctx, campus.meta.name); p.lastWelcomeMs = now
            }
        }
        return ev
    }
}

object CampusGeofence {
    private const val ID = "campus_boundary"
    private const val MARGIN_M = 250f

    private fun geofencePi(ctx: Context) = PendingIntent.getBroadcast(
        ctx, 10, Intent(ctx, GeofenceReceiver::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
    )
    private fun updatesPi(ctx: Context) = PendingIntent.getBroadcast(
        ctx, 11, Intent(ctx, NearCampusUpdatesReceiver::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
    )

    /** True when everything required for background arrival detection is available. */
    fun canRun(ctx: Context, campus: Campus) =
        campus.polygon != null && LocationHub.hasFine(ctx) && LocationHub.hasBackground(ctx) && Prefs(ctx).welcomeEnabled

    @SuppressLint("MissingPermission")
    fun register(ctx: Context, campus: Campus) {
        val client: GeofencingClient = LocationServices.getGeofencingClient(ctx)
        if (!canRun(ctx, campus)) { client.removeGeofences(geofencePi(ctx)); return }
        val (c, r) = campus.polygon!!.boundingCircle()
        val g = Geofence.Builder().setRequestId(ID)
            .setCircularRegion(c.lat, c.lng, (r + MARGIN_M).toFloat())
            .setExpirationDuration(Geofence.NEVER_EXPIRE)
            .setTransitionTypes(Geofence.GEOFENCE_TRANSITION_ENTER or Geofence.GEOFENCE_TRANSITION_EXIT).build()
        val req = GeofencingRequest.Builder().setInitialTrigger(GeofencingRequest.INITIAL_TRIGGER_ENTER).addGeofence(g).build()
        client.addGeofences(req, geofencePi(ctx))
    }

    /** Near campus: low-power periodic updates delivered to a receiver until the polygon decision is made. */
    @SuppressLint("MissingPermission")
    fun startNearCampusUpdates(ctx: Context) {
        val req = LocationRequest.Builder(Priority.PRIORITY_BALANCED_POWER_ACCURACY, 10_000L)
            .setMinUpdateDistanceMeters(8f).setMinUpdateIntervalMillis(5_000L).setMaxUpdateDelayMillis(20_000L).build()
        LocationServices.getFusedLocationProviderClient(ctx).requestLocationUpdates(req, updatesPi(ctx))
    }

    fun stopNearCampusUpdates(ctx: Context) {
        LocationServices.getFusedLocationProviderClient(ctx).removeLocationUpdates(updatesPi(ctx))
    }
}

class GeofenceReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val ev = GeofencingEvent.fromIntent(intent) ?: return
        if (ev.hasError()) return
        when (ev.geofenceTransition) {
            Geofence.GEOFENCE_TRANSITION_ENTER -> CampusGeofence.startNearCampusUpdates(ctx)
            Geofence.GEOFENCE_TRANSITION_EXIT -> {
                // Left the generous circle around the campus, so definitely not inside the polygon.
                CampusGeofence.stopNearCampusUpdates(ctx)
                val p = Prefs(ctx); p.campusState = CampusState.OUTSIDE; p.campusPending = null; p.campusPendingCount = 0
            }
        }
    }
}

class NearCampusUpdatesReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val res = LocationResult.extractResult(intent) ?: return
        val campus = CampusRepo.get(ctx)
        for (l in res.locations) {
            if (!l.hasAccuracy()) continue
            CampusMonitor.process(ctx, campus, LatLng(l.latitude, l.longitude), l.accuracy.toDouble())
        }
        // Once decided INSIDE there is nothing more to learn in the background; the exit geofence will reset us.
        if (Prefs(ctx).campusState == CampusState.INSIDE) CampusGeofence.stopNearCampusUpdates(ctx)
    }
}

/** Geofences do not survive a reboot or app update; re-register them. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        runCatching { CampusGeofence.register(ctx, CampusRepo.get(ctx)) }
    }
}

/** Keeps the process and location updates alive while a route is being followed with the screen off. */
class NavigationService : Service() {
    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val n = Notifications.navigation(this, intent?.getStringExtra("title") ?: "AccessPath", intent?.getStringExtra("text") ?: "Navigating")
        if (Build.VERSION.SDK_INT >= 29) startForeground(Notifications.ID_NAV, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        else startForeground(Notifications.ID_NAV, n)
        if (!started) { started = true; LocationHub.acquire(this) }
        return START_NOT_STICKY
    }

    private var started = false
    override fun onDestroy() { if (started) LocationHub.release(); super.onDestroy() }

    companion object {
        fun start(ctx: Context, title: String, text: String) {
            ContextCompat.startForegroundService(ctx, Intent(ctx, NavigationService::class.java).putExtra("title", title).putExtra("text", text))
        }
        fun stop(ctx: Context) { ctx.stopService(Intent(ctx, NavigationService::class.java)) }
    }
}
