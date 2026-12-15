package com.ap.core

/** A raw device location fix. [elapsedMs] is a monotonic timestamp (SystemClock.elapsedRealtime). */
data class RawFix(
    val pos: LatLng,
    val accuracy: Double,
    val elapsedMs: Long,
    /** "gps", "fused", "network"... */
    val provider: String,
    val speed: Double? = null,
    val bearing: Double? = null,
)

/** What we can honestly say about the device location right now. */
enum class GpsState {
    NO_PERMISSION, PROVIDER_OFF, SEARCHING, TIMED_OUT, WEAK, GOOD, STALE
}

enum class Motion { UNKNOWN, STATIONARY, MOVING }

object FixPolicy {
    const val GOOD_ACCURACY = 20.0
    const val STALE_AFTER_MS = 10_000L
    const val TIMEOUT_AFTER_MS = 25_000L

    /** Fix is usable for map display only if its error radius is below this. */
    const val DISPLAY_LIMIT = 150.0

    /**
     * Android's classic "is this fix better than the current one" rule, tightened so a coarse
     * network fix cannot replace a recent accurate one.
     */
    fun isBetter(candidate: RawFix, current: RawFix?): Boolean {
        if (current == null) return true
        val dt = candidate.elapsedMs - current.elapsedMs
        if (dt < 0) return false
        val newer = dt > 0
        val dAcc = candidate.accuracy - current.accuracy
        val moreAccurate = dAcc < 0
        val lessAccurate = dAcc > 0
        val muchLess = dAcc > 100
        val sameProvider = candidate.provider == current.provider
        return when {
            dt > 20_000 -> true
            moreAccurate -> true
            newer && !lessAccurate -> true
            newer && !muchLess && sameProvider -> true
            else -> false
        }
    }

    fun classify(
        hasPermission: Boolean, providerEnabled: Boolean, fix: RawFix?, nowMs: Long, searchingSinceMs: Long?,
    ): GpsState = when {
        !hasPermission -> GpsState.NO_PERMISSION
        !providerEnabled -> GpsState.PROVIDER_OFF
        fix == null -> if (searchingSinceMs != null && nowMs - searchingSinceMs > TIMEOUT_AFTER_MS) GpsState.TIMED_OUT else GpsState.SEARCHING
        nowMs - fix.elapsedMs > STALE_AFTER_MS -> GpsState.STALE
        fix.accuracy <= GOOD_ACCURACY -> GpsState.GOOD
        else -> GpsState.WEAK
    }

    /** Stationary if recent speed is below walking pace and displacement over the window is within noise. */
    fun motion(recent: List<RawFix>): Motion {
        if (recent.size < 3) return Motion.UNKNOWN
        val last = recent.last()
        last.speed?.let { if (it > 0.8) return Motion.MOVING }
        val first = recent.first()
        val moved = Geo.distance(first.pos, last.pos)
        val noise = maxOf(5.0, last.accuracy)
        return if (moved > noise * 1.5) Motion.MOVING else Motion.STATIONARY
    }
}
