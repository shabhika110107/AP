package com.ap.app

import android.annotation.SuppressLint
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import android.speech.tts.TextToSpeech
import com.ap.core.LatLng
import java.util.Locale

/** A real device location fix. Source is always GPS from the platform; never synthesised. */
data class Fix(val pos: LatLng, val accuracy: Double, val time: Long, val bearing: Float?)

class LocationTracker(private val ctx: Context, private val onFix: (Fix) -> Unit) {
    private val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    private var running = false
    private val listener = LocationListener { l: Location -> onFix(l.toFix()) }
    private fun Location.toFix() = Fix(LatLng(latitude, longitude), if (hasAccuracy()) accuracy.toDouble() else 50.0, time, if (hasBearing() && speed > 0.5f) bearing else null)

    val gpsEnabled get() = runCatching { lm.isProviderEnabled(LocationManager.GPS_PROVIDER) }.getOrDefault(false)

    @SuppressLint("MissingPermission")
    fun start() {
        if (running) return
        running = true
        runCatching {
            lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)?.let { if (System.currentTimeMillis() - it.time < 60_000) onFix(it.toFix()) }
            if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, listener, Looper.getMainLooper())
            if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 3000L, 5f, listener, Looper.getMainLooper())
        }
    }
    fun stop() { running = false; runCatching { lm.removeUpdates(listener) } }
}

class CompassTracker(ctx: Context, private val onHeading: (Float) -> Unit) : SensorEventListener {
    private val sm = ctx.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val sensor: Sensor? = sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
    private var smooth = Float.NaN
    val available get() = sensor != null
    fun start() { sensor?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_UI) } }
    fun stop() = sm.unregisterListener(this)
    override fun onAccuracyChanged(s: Sensor?, a: Int) {}
    override fun onSensorChanged(e: SensorEvent) {
        val r = FloatArray(9); val o = FloatArray(3)
        SensorManager.getRotationMatrixFromVector(r, e.values); SensorManager.getOrientation(r, o)
        val deg = ((Math.toDegrees(o[0].toDouble()) + 360) % 360).toFloat()
        smooth = if (smooth.isNaN()) deg else {
            var d = deg - smooth; if (d > 180) d -= 360; if (d < -180) d += 360
            ((smooth + d * 0.15f) + 360) % 360
        }
        onHeading(smooth)
    }
}

class Voice(ctx: Context) {
    private var ready = false
    private var tts: TextToSpeech? = TextToSpeech(ctx.applicationContext) { st ->
        if (st == TextToSpeech.SUCCESS) { tts?.language = Locale("en", "IN").takeIf { tts?.isLanguageAvailable(it) ?: -2 >= 0 } ?: Locale.ENGLISH; ready = true }
    }
    var muted = false
    fun say(text: String) { if (!muted && ready) tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "ap") }
    fun stop() { tts?.stop() }
    fun shutdown() { tts?.shutdown(); tts = null }
}

class Prefs(ctx: Context) {
    private val sp = ctx.getSharedPreferences("ap", Context.MODE_PRIVATE)
    var onboarded: Boolean get() = sp.getBoolean("onboarded", false); set(v) = sp.edit().putBoolean("onboarded", v).apply()
    var accessible: Boolean get() = sp.getBoolean("accessible", false); set(v) = sp.edit().putBoolean("accessible", v).apply()
    var voice: Boolean get() = sp.getBoolean("voice", true); set(v) = sp.edit().putBoolean("voice", v).apply()
    var osm: Boolean get() = sp.getBoolean("osm", true); set(v) = sp.edit().putBoolean("osm", v).apply()
    /** 0 = system, 1 = light, 2 = dark */
    var theme: Int get() = sp.getInt("theme", 0); set(v) = sp.edit().putInt("theme", v).apply()
    var largeText: Boolean get() = sp.getBoolean("large", false); set(v) = sp.edit().putBoolean("large", v).apply()
    var favorites: List<String> get() = list("fav"); set(v) = put("fav", v)
    var recentSearches: List<String> get() = list("recentq"); set(v) = put("recentq", v)
    var recentPlaces: List<String> get() = list("recentp"); set(v) = put("recentp", v)
    private fun list(k: String) = sp.getString(k, "")!!.split('\u001f').filter { it.isNotBlank() }
    private fun put(k: String, v: List<String>) = sp.edit().putString(k, v.joinToString("\u001f")).apply()
}
