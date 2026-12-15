package com.ap.app

import android.Manifest
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.ap.core.FixPolicy
import com.ap.core.LatLng
import com.ap.core.RawFix
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority

/**
 * Single source of device location for the whole process.
 *
 * Only real platform fixes enter here. Nothing is ever synthesised or defaulted. Fixes are arbitrated with
 * [FixPolicy.isBetter] so a coarse network fix can't replace a recent accurate GPS fix.
 *
 * Reference counted: the activity and the navigation foreground service each hold a reference, so updates
 * continue while navigating in the background and stop when nobody needs them.
 */
object LocationHub {
    interface Listener {
        fun onFix(fix: RawFix)
        fun onEnvironmentChanged()
    }

    private val listeners = java.util.concurrent.CopyOnWriteArrayList<Listener>()
    private var refs = 0
    private var app: Context? = null
    private var fusedCallback: LocationCallback? = null
    private var managerListener: LocationListener? = null
    private var providersReceiver: BroadcastReceiver? = null

    @Volatile var best: RawFix? = null; private set
    @Volatile var searchingSinceMs: Long? = null; private set
    private val recent = ArrayDeque<RawFix>()
    @Volatile var usingFused = false; private set

    fun recentFixes(): List<RawFix> = synchronized(recent) { recent.toList() }
    fun add(l: Listener) { listeners += l }
    fun remove(l: Listener) { listeners -= l }

    fun hasFine(ctx: Context) = ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    fun hasCoarseOnly(ctx: Context) = !hasFine(ctx) &&
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
    fun hasBackground(ctx: Context) = ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED

    fun providerEnabled(ctx: Context): Boolean {
        val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        return runCatching { lm.isLocationEnabled }.getOrDefault(false)
    }

    @Synchronized
    fun acquire(ctx: Context) {
        refs++
        if (refs == 1) start(ctx.applicationContext)
    }

    @Synchronized
    fun release() {
        refs = (refs - 1).coerceAtLeast(0)
        if (refs == 0) stop()
    }

    /** Restart after a permission grant (a start while permission was missing did nothing). */
    @Synchronized
    fun restartIfActive(ctx: Context) {
        if (refs > 0) { stop(); start(ctx.applicationContext) }
    }

    private fun offer(fix: RawFix) {
        if (!FixPolicy.isBetter(fix, best)) return
        best = fix
        synchronized(recent) { recent.addLast(fix); while (recent.size > 8) recent.removeFirst() }
        listeners.forEach { it.onFix(fix) }
    }

    private fun Location.toRaw() = RawFix(
        LatLng(latitude, longitude), if (hasAccuracy()) accuracy.toDouble() else 999.0,
        elapsedRealtimeNanos / 1_000_000,
        provider ?: "fused", if (hasSpeed()) speed.toDouble() else null, if (hasBearing()) bearing.toDouble() else null,
    )

    @SuppressLint("MissingPermission")
    private fun start(ctx: Context) {
        app = ctx
        searchingSinceMs = SystemClock.elapsedRealtime()
        registerProviderReceiver(ctx)
        if (!hasFine(ctx) && !hasCoarseOnly(ctx)) return
        // Precise location is required for walking navigation; approximate-only is reported as such by the UI.
        if (!hasFine(ctx)) return
        val gms = GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(ctx) == ConnectionResult.SUCCESS
        usingFused = gms
        if (gms) {
            val client = LocationServices.getFusedLocationProviderClient(ctx)
            val req = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 1000L)
                .setMinUpdateIntervalMillis(500L).setMinUpdateDistanceMeters(0f).setWaitForAccurateLocation(false).build()
            val cb = object : LocationCallback() {
                override fun onLocationResult(r: LocationResult) { r.locations.forEach { offer(it.toRaw()) } }
            }
            fusedCallback = cb
            client.requestLocationUpdates(req, cb, Looper.getMainLooper())
        } else {
            val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
            val l = LocationListener { offer(it.toRaw()) }
            managerListener = l
            runCatching { if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, l, Looper.getMainLooper()) }
            runCatching { if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 3000L, 0f, l, Looper.getMainLooper()) }
        }
    }

    private fun stop() {
        val ctx = app ?: return
        fusedCallback?.let { runCatching { LocationServices.getFusedLocationProviderClient(ctx).removeLocationUpdates(it) } }
        fusedCallback = null
        managerListener?.let { l -> runCatching { (ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager).removeUpdates(l) } }
        managerListener = null
        providersReceiver?.let { runCatching { ctx.unregisterReceiver(it) } }
        providersReceiver = null
    }

    private fun registerProviderReceiver(ctx: Context) {
        if (providersReceiver != null) return
        val r = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                // Location toggled in quick settings: restart the request (new fix needed) and tell the UI.
                searchingSinceMs = SystemClock.elapsedRealtime()
                listeners.forEach { it.onEnvironmentChanged() }
            }
        }
        providersReceiver = r
        ContextCompat.registerReceiver(ctx, r, IntentFilter(LocationManager.PROVIDERS_CHANGED_ACTION), ContextCompat.RECEIVER_NOT_EXPORTED)
    }
}
