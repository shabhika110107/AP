package com.ap.core

/** Result of matching a live position to the active route. */
data class Progress(
    val segmentIndex: Int,
    val snapped: LatLng,
    val offRouteMeters: Double,
    val remainingMeters: Double,
    val offRoute: Boolean,
    val arrived: Boolean,
)

/**
 * Tracks a user along a route. Off-route requires [offRouteThreshold] to be exceeded for
 * [confirmFixes] consecutive fixes, and the threshold widens with poor GPS accuracy, so a single
 * noisy fix never triggers a reroute.
 */
class NavigationTracker(
    private val g: Graph,
    val route: Route,
    private val offRouteThreshold: Double = 25.0,
    private val confirmFixes: Int = 3,
    private val arriveRadius: Double = 12.0,
) {
    private var strikes = 0
    private var lastSeg = 0

    fun update(pos: LatLng, accuracy: Double = 5.0): Progress {
        var best: Geo.Projection? = null; var bestSeg = lastSeg
        // search forward from the last matched segment (allow one back) to avoid snapping to a looping path
        val from = (lastSeg - 1).coerceAtLeast(0)
        for (i in from until route.nodeIds.size - 1) {
            val p = Geo.project(pos, g.latLng(route.nodeIds[i]), g.latLng(route.nodeIds[i + 1]))
            if (best == null || p.distance < best.distance) { best = p; bestSeg = i }
        }
        val proj = best ?: Geo.Projection(g.latLng(route.nodeIds.last()), Geo.distance(pos, g.latLng(route.nodeIds.last())), 0.0)
        lastSeg = bestSeg
        var remaining = Geo.distance(proj.point, g.latLng(route.nodeIds[bestSeg + 1]))
        for (i in bestSeg + 1 until route.arcs.size) remaining += route.arcs[i].length
        val end = g.latLng(route.nodeIds.last())
        val arrived = Geo.distance(pos, end) <= maxOf(arriveRadius, accuracy)
        val threshold = maxOf(offRouteThreshold, accuracy * 2)
        if (proj.distance > threshold) strikes++ else strikes = 0
        return Progress(bestSeg, proj.point, proj.distance, remaining, strikes >= confirmFixes && !arrived, arrived)
    }
}

