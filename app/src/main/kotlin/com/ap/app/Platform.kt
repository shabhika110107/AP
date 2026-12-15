package com.ap.app

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.speech.tts.TextToSpeech
import com.ap.core.CampusState
import java.util.Locale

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
        if (st == TextToSpeech.SUCCESS) {
            val t = tts
            val indian = Locale("en", "IN")
            t?.language = if (t != null && t.isLanguageAvailable(indian) >= TextToSpeech.LANG_AVAILABLE) indian else Locale.ENGLISH
            ready = true
        }
    }
    var muted = false
    /** False when the device has no working TTS engine, so the UI can say so instead of silently failing. */
    val available get() = ready
    fun say(text: String) { if (!muted && ready) tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "ap") }
    fun stop() { tts?.stop() }
    fun shutdown() { tts?.shutdown(); tts = null }
}

class Prefs(ctx: Context) {
    private val sp = ctx.applicationContext.getSharedPreferences("ap", Context.MODE_PRIVATE)
    var onboarded: Boolean get() = sp.getBoolean("onboarded", false); set(v) = sp.edit().putBoolean("onboarded", v).apply()
    var accessible: Boolean get() = sp.getBoolean("accessible", false); set(v) = sp.edit().putBoolean("accessible", v).apply()
    var voice: Boolean get() = sp.getBoolean("voice", true); set(v) = sp.edit().putBoolean("voice", v).apply()
    var osm: Boolean get() = sp.getBoolean("osm", true); set(v) = sp.edit().putBoolean("osm", v).apply()
    /** 0 = system, 1 = light, 2 = dark */
    var theme: Int get() = sp.getInt("theme", 0); set(v) = sp.edit().putInt("theme", v).apply()
    var largeText: Boolean get() = sp.getBoolean("large", false); set(v) = sp.edit().putBoolean("large", v).apply()
    var welcomeEnabled: Boolean get() = sp.getBoolean("welcome", true); set(v) = sp.edit().putBoolean("welcome", v).apply()
    var lastWelcomeMs: Long get() = sp.getLong("lastWelcome", 0); set(v) = sp.edit().putLong("lastWelcome", v).apply()
    var campusState: CampusState
        get() = runCatching { CampusState.valueOf(sp.getString("campusState", "UNKNOWN")!!) }.getOrDefault(CampusState.UNKNOWN)
        set(v) = sp.edit().putString("campusState", v.name).apply()
    var campusPending: CampusState?
        get() = sp.getString("campusPending", null)?.let { runCatching { CampusState.valueOf(it) }.getOrNull() }
        set(v) = sp.edit().putString("campusPending", v?.name).apply()
    var campusPendingCount: Int get() = sp.getInt("campusPendingCount", 0); set(v) = sp.edit().putInt("campusPendingCount", v).apply()
    var favorites: List<String> get() = list("fav"); set(v) = put("fav", v)
    var recentSearches: List<String> get() = list("recentq"); set(v) = put("recentq", v)
    var recentPlaces: List<String> get() = list("recentp"); set(v) = put("recentp", v)
    /** Survey points recorded by staff (JSON lines). Kept on device until exported. */
    var survey: String get() = sp.getString("survey", "")!!; set(v) = sp.edit().putString("survey", v).apply()
    private fun list(k: String) = sp.getString(k, "")!!.split('\u001f').filter { it.isNotBlank() }
    private fun put(k: String, v: List<String>) = sp.edit().putString(k, v.joinToString("\u001f")).apply()
}
