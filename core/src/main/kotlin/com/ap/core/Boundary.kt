package com.ap.core

/** Closed polygon in lat/lng (the ring need not repeat its first point). */
class Polygon(val ring: List<LatLng>) {
    init { require(ring.size >= 3) { "Polygon needs at least 3 vertices" } }

    private val pts = if (ring.first() == ring.last() && ring.size > 3) ring.dropLast(1) else ring

    fun contains(p: LatLng): Boolean {
        var inside = false
        var j = pts.lastIndex
        for (i in pts.indices) {
            val a = pts[i]; val b = pts[j]
            if ((a.lat > p.lat) != (b.lat > p.lat) &&
                p.lng < (b.lng - a.lng) * (p.lat - a.lat) / (b.lat - a.lat) + a.lng
            ) inside = !inside
            j = i
        }
        return inside
    }

    /** Metres from [p] to the nearest boundary edge. */
    fun distanceToEdge(p: LatLng): Double {
        var best = Double.MAX_VALUE
        for (i in pts.indices) {
            val a = pts[i]; val b = pts[(i + 1) % pts.size]
            best = minOf(best, Geo.project(p, a, b).distance)
        }
        return best
    }

    /** Positive metres inside, negative outside. */
    fun signedDistance(p: LatLng): Double = distanceToEdge(p) * (if (contains(p)) 1 else -1)

    /** Smallest circle (centre = vertex mean, radius = farthest vertex) used to register an OS geofence. */
    fun boundingCircle(): Pair<LatLng, Double> {
        val c = LatLng(pts.map { it.lat }.average(), pts.map { it.lng }.average())
        return c to pts.maxOf { Geo.distance(c, it) }
    }
}

enum class CampusState { UNKNOWN, OUTSIDE, INSIDE }
enum class CampusEvent { ENTERED, LEFT }

/**
 * Decides inside/outside from noisy fixes without flapping.
 *
 * - Fixes worse than [maxAccuracy] never change state (the answer is UNKNOWN until a usable fix arrives).
 * - To become INSIDE a fix must be inside by more than [enterMargin] + accuracy, [confirmations] times in a row.
 * - To become OUTSIDE a fix must be outside by more than [exitMargin] + accuracy, [confirmations] times in a row.
 *   Entering uses a smaller margin than leaving so a user walking along the fence line stays INSIDE.
 */
class CampusTracker(
    private val boundary: Polygon,
    private val maxAccuracy: Double = 50.0,
    private val enterMargin: Double = 10.0,
    private val exitMargin: Double = 30.0,
    private val confirmations: Int = 3,
    initial: CampusState = CampusState.UNKNOWN,
    initialPending: CampusState? = null,
    initialCount: Int = 0,
) {
    var state: CampusState = initial; private set
    /** Exposed so a background receiver can persist the confirmation progress between wake-ups. */
    var pending: CampusState? = initialPending; private set
    var count = initialCount; private set

    /** Distance (m) of the latest usable fix inside(+)/outside(-) the boundary, or null. */
    var lastSigned: Double? = null; private set

    fun update(pos: LatLng, accuracy: Double): CampusEvent? {
        if (accuracy > maxAccuracy) return null
        val s = boundary.signedDistance(pos)
        lastSigned = s
        val target = when {
            s > enterMargin + accuracy -> CampusState.INSIDE
            s < -(exitMargin + accuracy) -> CampusState.OUTSIDE
            else -> null
        }
        if (target == null || target == state) { pending = null; count = 0; return null }
        if (pending == target) count++ else { pending = target; count = 1 }
        if (count < confirmations) return null
        val before = state
        state = target; pending = null; count = 0
        return when {
            target == CampusState.INSIDE && before == CampusState.OUTSIDE -> CampusEvent.ENTERED
            target == CampusState.OUTSIDE && before == CampusState.INSIDE -> CampusEvent.LEFT
            else -> null
        }
    }
}

/** Remembers when a welcome notification was last shown so drift or re-entry cannot spam the user. */
class WelcomeThrottle(private val minIntervalMs: Long = 6 * 60 * 60 * 1000L) {
    fun shouldNotify(lastNotifiedMs: Long?, nowMs: Long): Boolean = lastNotifiedMs == null || nowMs - lastNotifiedMs >= minIntervalMs
}
