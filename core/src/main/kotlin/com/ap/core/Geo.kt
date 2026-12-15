package com.ap.core

import kotlin.math.*

data class LatLng(val lat: Double, val lng: Double)

object Geo {
    private const val R = 6371008.8
    fun distance(a: LatLng, b: LatLng): Double {
        val p1 = Math.toRadians(a.lat); val p2 = Math.toRadians(b.lat)
        val dp = p2 - p1; val dl = Math.toRadians(b.lng - a.lng)
        val h = sin(dp / 2).pow(2) + cos(p1) * cos(p2) * sin(dl / 2).pow(2)
        return 2 * R * asin(min(1.0, sqrt(h)))
    }
    /** Initial bearing in degrees [0,360). */
    fun bearing(a: LatLng, b: LatLng): Double {
        val p1 = Math.toRadians(a.lat); val p2 = Math.toRadians(b.lat)
        val dl = Math.toRadians(b.lng - a.lng)
        val y = sin(dl) * cos(p2)
        val x = cos(p1) * sin(p2) - sin(p1) * cos(p2) * cos(dl)
        return (Math.toDegrees(atan2(y, x)) + 360) % 360
    }
    /** Signed turn angle from heading h1 to h2 in (-180,180]; positive = right. */
    fun turnAngle(h1: Double, h2: Double): Double {
        var d = (h2 - h1 + 540) % 360 - 180
        if (d == -180.0) d = 180.0
        return d
    }
    /** Local equirectangular projection to metres relative to origin. */
    private fun xy(o: LatLng, p: LatLng): Pair<Double, Double> {
        val x = Math.toRadians(p.lng - o.lng) * cos(Math.toRadians(o.lat)) * R
        val y = Math.toRadians(p.lat - o.lat) * R
        return x to y
    }
    data class Projection(val point: LatLng, val distance: Double, val t: Double)
    /** Closest point on segment ab to p. */
    fun project(p: LatLng, a: LatLng, b: LatLng): Projection {
        val (bx, by) = xy(a, b); val (px, py) = xy(a, p)
        val len2 = bx * bx + by * by
        val t = if (len2 == 0.0) 0.0 else ((px * bx + py * by) / len2).coerceIn(0.0, 1.0)
        val q = LatLng(a.lat + (b.lat - a.lat) * t, a.lng + (b.lng - a.lng) * t)
        return Projection(q, distance(p, q), t)
    }
}
