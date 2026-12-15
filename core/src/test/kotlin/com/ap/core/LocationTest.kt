package com.ap.core

import kotlin.test.*

private fun fix(lat: Double, lng: Double, acc: Double, t: Long, provider: String = "gps", speed: Double? = null) =
    RawFix(LatLng(lat, lng), acc, t, provider, speed)

class FixPolicyTest {
    @Test fun firstFixAlwaysAccepted() = assertTrue(FixPolicy.isBetter(fix(0.0, 0.0, 500.0, 1000), null))

    @Test fun coarseNetworkFixCannotReplaceRecentAccurateGps() {
        val gps = fix(11.0, 77.0, 5.0, 10_000)
        val net = fix(11.01, 77.01, 1800.0, 11_000, "network")
        assertFalse(FixPolicy.isBetter(net, gps))
    }
    @Test fun moreAccurateFixReplaces() = assertTrue(FixPolicy.isBetter(fix(0.0, 0.0, 5.0, 2000), fix(0.0, 0.0, 30.0, 1000)))
    @Test fun oldFixReplacedEvenIfWorse() = assertTrue(FixPolicy.isBetter(fix(0.0, 0.0, 200.0, 40_000), fix(0.0, 0.0, 5.0, 1000)))
    @Test fun olderTimestampRejected() = assertFalse(FixPolicy.isBetter(fix(0.0, 0.0, 1.0, 500), fix(0.0, 0.0, 50.0, 1000)))

    @Test fun stateNoPermissionBeatsEverything() =
        assertEquals(GpsState.NO_PERMISSION, FixPolicy.classify(false, true, fix(0.0, 0.0, 3.0, 0), 0, 0))
    @Test fun stateProviderOff() = assertEquals(GpsState.PROVIDER_OFF, FixPolicy.classify(true, false, null, 0, 0))
    @Test fun stateSearchingThenTimeout() {
        assertEquals(GpsState.SEARCHING, FixPolicy.classify(true, true, null, 5_000, 0))
        assertEquals(GpsState.TIMED_OUT, FixPolicy.classify(true, true, null, 26_000, 0))
    }
    @Test fun staleFixIsNotPresentedAsLive() =
        assertEquals(GpsState.STALE, FixPolicy.classify(true, true, fix(0.0, 0.0, 5.0, 0), 11_000, 0))
    @Test fun goodAndWeak() {
        assertEquals(GpsState.GOOD, FixPolicy.classify(true, true, fix(0.0, 0.0, 8.0, 1000), 2000, 0))
        assertEquals(GpsState.WEAK, FixPolicy.classify(true, true, fix(0.0, 0.0, 60.0, 1000), 2000, 0))
    }

    @Test fun motionDetection() {
        val still = (0..4).map { fix(11.0, 77.0 + it * 1e-7, 6.0, it * 1000L) }
        assertEquals(Motion.STATIONARY, FixPolicy.motion(still))
        val walking = (0..4).map { fix(11.0, 77.0 + it * 2e-5, 5.0, it * 1000L) } // ~2.2 m per step -> 9 m
        assertEquals(Motion.MOVING, FixPolicy.motion(walking))
        assertEquals(Motion.UNKNOWN, FixPolicy.motion(still.take(2)))
        assertEquals(Motion.MOVING, FixPolicy.motion(still.dropLast(1) + fix(11.0, 77.0, 5.0, 5000, speed = 1.4)))
    }
}

class BoundaryTest {
    // ~330 m x 220 m rectangle
    private val ring = listOf(LatLng(11.000, 77.000), LatLng(11.000, 77.003), LatLng(11.002, 77.003), LatLng(11.002, 77.000))
    private val poly = Polygon(ring)

    @Test fun containsAndSignedDistance() {
        assertTrue(poly.contains(LatLng(11.001, 77.0015)))
        assertFalse(poly.contains(LatLng(11.003, 77.0015)))
        assertTrue(poly.signedDistance(LatLng(11.001, 77.0015)) > 90)
        assertTrue(poly.signedDistance(LatLng(11.003, 77.0015)) < -100)
    }
    @Test fun closedRingAccepted() = assertTrue(Polygon(ring + ring.first()).contains(LatLng(11.001, 77.0015)))
    @Test fun tooFewPointsRejected() { assertFailsWith<IllegalArgumentException> { Polygon(ring.take(2)) } }

    @Test fun boundingCircleCoversAllVertices() {
        val (c, r) = poly.boundingCircle()
        ring.forEach { assertTrue(Geo.distance(c, it) <= r + 0.001) }
    }

    private val inside = LatLng(11.001, 77.0015)
    private val outside = LatLng(11.004, 77.0015)

    @Test fun needsConfirmationsBeforeEntering() {
        val t = CampusTracker(poly, initial = CampusState.OUTSIDE)
        assertNull(t.update(inside, 8.0)); assertNull(t.update(inside, 8.0))
        assertEquals(CampusEvent.ENTERED, t.update(inside, 8.0))
        assertEquals(CampusState.INSIDE, t.state)
        assertNull(t.update(inside, 8.0)) // no repeat notification
    }
    @Test fun poorAccuracyNeverChangesState() {
        val t = CampusTracker(poly, initial = CampusState.OUTSIDE)
        repeat(10) { assertNull(t.update(inside, 120.0)) }
        assertEquals(CampusState.OUTSIDE, t.state)
        assertNull(t.lastSigned)
    }
    @Test fun unknownToInsideIsSilent() {
        val t = CampusTracker(poly)
        repeat(3) { assertNull(t.update(inside, 8.0)) }
        assertEquals(CampusState.INSIDE, t.state)
    }
    @Test fun driftAcrossFenceDoesNotFlap() {
        val t = CampusTracker(poly, initial = CampusState.INSIDE)
        // 15 m outside the edge with 10 m accuracy: inside the exit margin (30 + 10) -> stays INSIDE
        val nearEdgeOutside = LatLng(11.002 + 0.000135, 77.0015)
        repeat(20) { assertNull(t.update(nearEdgeOutside, 10.0)) }
        assertEquals(CampusState.INSIDE, t.state)
    }
    @Test fun leavingNeedsClearExit() {
        val t = CampusTracker(poly, initial = CampusState.INSIDE)
        assertNull(t.update(outside, 8.0)); assertNull(t.update(outside, 8.0))
        assertEquals(CampusEvent.LEFT, t.update(outside, 8.0))
        assertEquals(CampusState.OUTSIDE, t.state)
    }
    @Test fun interruptedConfirmationResets() {
        val t = CampusTracker(poly, initial = CampusState.OUTSIDE)
        t.update(inside, 8.0); t.update(inside, 8.0); t.update(outside, 8.0)
        assertNull(t.update(inside, 8.0)); assertNull(t.update(inside, 8.0))
        assertEquals(CampusEvent.ENTERED, t.update(inside, 8.0))
    }
    @Test fun welcomeThrottle() {
        val th = WelcomeThrottle(1000)
        assertTrue(th.shouldNotify(null, 5)); assertFalse(th.shouldNotify(100, 600)); assertTrue(th.shouldNotify(100, 1200))
    }
}

class EmptyCampusTest {
    @Test fun emptyProductionCampusIsValidButHasNoData() {
        val c = Campus.parse("""{"meta":{"name":"x","status":"UNVERIFIED"}}""")
        assertEquals(emptyList(), c.validate()); assertFalse(c.hasData); assertNull(c.polygon)
    }
    @Test fun mediaAndBoundaryValidation() {
        val c = Campus.parse("""{"meta":{"name":"x","status":"UNVERIFIED"},"boundary":[[77.0,11.0],[77.1,11.0]],
            "nodes":[{"id":"a","lat":11.0,"lng":77.0}],"media":[{"id":"m","nodeId":"zzz","kind":"ENTRANCE","asset":"x.jpg"}]}""")
        val p = c.validate()
        assertTrue(p.any { "Boundary" in it } && p.any { "zzz" in it }, p.toString())
    }
    @Test fun onlyVerifiedMediaIsReturned() {
        val c = Campus.parse("""{"meta":{"name":"x","status":"UNVERIFIED"},"nodes":[{"id":"a","lat":11.0,"lng":77.0}],
            "media":[{"id":"1","nodeId":"a","kind":"ENTRANCE","asset":"a.jpg","verified":true},{"id":"2","nodeId":"a","kind":"STAIRS","asset":"b.jpg"}]}""")
        assertEquals(listOf("1"), c.mediaAt("a").map { it.id })
    }
}

class AccessibilityDefaultTest {
    @Test fun unverifiedEdgeIsNotAccessible() {
        assertFalse(Edge("a", "b").accessible)
        val g = Graph(listOf(Node("a", 11.0, 77.0), Node("b", 11.0, 77.001)), listOf(Edge("a", "b")))
        assertNull(Router.shortest(g, "a", "b", RoutePrefs(accessibleOnly = true)))
        assertNotNull(Router.shortest(g, "a", "b"))
    }
}
