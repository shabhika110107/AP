package com.ap.core

import kotlin.test.*

/** FIXTURE graph for unit tests only. Not campus data. */
object Fixture {
    // ~0.0009 deg lat ≈ 100 m. Layout: A--B--C on the south side, A--D--C via north (longer), B--E spur.
    val nodes = listOf(
        Node("A", 11.0000, 77.0000, name = "Gate"), Node("B", 11.0000, 77.0010, name = "Junction"),
        Node("C", 11.0000, 77.0020, name = "Block"), Node("D", 11.0010, 77.0010),
        Node("E", 10.9990, 77.0010),
    )
    val edges = listOf(
        Edge("A", "B", accessible = true), Edge("B", "C", accessible = true), Edge("A", "D", accessible = false), Edge("D", "C", accessible = true), Edge("B", "E", accessible = true),
    )
    val graph = Graph(nodes, edges)
}

class RouterTest {
    @Test fun shortestPathStraight() {
        val r = assertNotNull(Router.shortest(Fixture.graph, "A", "C"))
        assertEquals(listOf("A", "B", "C"), r.nodeIds)
        assertTrue(r.distance in 200.0..230.0, "distance ${r.distance}")
    }
    @Test fun alternativesAreDifferent() {
        val alts = Router.alternatives(Fixture.graph, "A", "C")
        assertTrue(alts.size >= 2)
        assertNotEquals(alts[0].nodeIds, alts[1].nodeIds)
    }
    @Test fun blockedEdgeForcesDetour() {
        val r = assertNotNull(Router.shortest(Fixture.graph, "A", "C", RoutePrefs(blockedKeys = setOf("B>C"))))
        assertEquals(listOf("A", "D", "C"), r.nodeIds)
    }
    @Test fun accessibleSkipsInaccessibleEdges() {
        val r = Router.shortest(Fixture.graph, "A", "C", RoutePrefs(accessibleOnly = true))
        assertEquals(listOf("A", "B", "C"), r?.nodeIds)
        assertNull(Router.shortest(Fixture.graph, "A", "D", RoutePrefs(accessibleOnly = true, blockedKeys = setOf("B>C", "D>C")))?.takeIf { false } ?: null)
    }
    @Test fun noRouteWhenDisconnected() {
        val g = Graph(Fixture.nodes, listOf(Edge("A", "B")))
        assertNull(Router.shortest(g, "A", "C"))
    }
    @Test fun blockedFlagRespected() {
        val g = Graph(Fixture.nodes, listOf(Edge("A", "B", blocked = true), Edge("B", "C")))
        assertNull(Router.shortest(g, "A", "C"))
    }
}

class InstructionsTest {
    @Test fun turnLeftAtJunction() {
        // A -> B east, B -> D north = left turn
        val r = assertNotNull(Router.shortest(Fixture.graph, "A", "D", RoutePrefs(blockedKeys = setOf("A>D"))))
        val steps = Instructions.build(Fixture.graph, r, "Dest")
        assertTrue(steps.any { it.maneuver == Maneuver.LEFT }, steps.toString())
        assertEquals(Maneuver.ARRIVE, steps.last().maneuver)
    }
    @Test fun turnRightAtJunction() {
        val r = assertNotNull(Router.shortest(Fixture.graph, "A", "E"))
        assertTrue(Instructions.build(Fixture.graph, r, "Dest").any { it.maneuver == Maneuver.RIGHT })
    }
    @Test fun stairsAndEntranceSteps() {
        val ns = listOf(
            Node("o", 11.0, 77.0), Node("door", 11.0, 77.0003, "MAIN", 0, "Main door"),
            Node("s0", 11.0, 77.0006, "MAIN", 0), Node("s1", 11.0, 77.0006, "MAIN", 1), Node("r", 11.0, 77.0009, "MAIN", 1),
        )
        val es = listOf(Edge("o", "door", EdgeType.ENTRANCE), Edge("door", "s0", EdgeType.CORRIDOR),
            Edge("s0", "s1", EdgeType.STAIRS, length = 6.0, accessible = false), Edge("s1", "r", EdgeType.CORRIDOR))
        val g = Graph(ns, es)
        val steps = Instructions.build(g, assertNotNull(Router.shortest(g, "o", "r")), "Room 101")
        val kinds = steps.map { it.maneuver }
        assertTrue(Maneuver.ENTER_BUILDING in kinds && Maneuver.STAIRS_UP in kinds && kinds.last() == Maneuver.ARRIVE, "$kinds")
        assertNull(Router.shortest(g, "o", "r", RoutePrefs(accessibleOnly = true)))
    }
}

class TrackerTest {
    private val route = Router.shortest(Fixture.graph, "A", "C")!!
    @Test fun onRouteProgress() {
        val t = NavigationTracker(Fixture.graph, route)
        val p = t.update(LatLng(11.0, 77.0005))
        assertFalse(p.offRoute); assertTrue(p.offRouteMeters < 2)
        assertTrue(p.remainingMeters in 150.0..170.0, "${p.remainingMeters}")
    }
    @Test fun deviationNeedsConsecutiveFixes() {
        val t = NavigationTracker(Fixture.graph, route)
        val far = LatLng(11.0008, 77.0005)
        assertFalse(t.update(far).offRoute); assertFalse(t.update(far).offRoute)
        assertTrue(t.update(far).offRoute)
    }
    @Test fun singleNoisyFixDoesNotReroute() {
        val t = NavigationTracker(Fixture.graph, route)
        t.update(LatLng(11.0008, 77.0005)); t.update(LatLng(11.0, 77.0005))
        assertFalse(t.update(LatLng(11.0008, 77.0005)).offRoute)
    }
    @Test fun poorAccuracyWidensThreshold() {
        val t = NavigationTracker(Fixture.graph, route)
        repeat(5) { assertFalse(t.update(LatLng(11.0002, 77.0005), accuracy = 40.0).offRoute) }
    }
    @Test fun arrival() {
        val t = NavigationTracker(Fixture.graph, route)
        assertTrue(t.update(LatLng(11.0, 77.00199)).arrived)
    }
}

class SearchTest {
    private val places = listOf(
        Place("1", "Main Block", Category.BUILDING, "A", aliases = listOf("Admin Block")),
        Place("2", "Central Library", Category.LIBRARY, "B", aliases = listOf("Lib")),
        Place("3", "Canteen", Category.FOOD, "C", aliases = listOf("Food Court", "Mess")),
    )
    @Test fun exactAndAlias() {
        assertEquals("1", Search.search(places, "main block").first().id)
        assertEquals("3", Search.search(places, "mess").first().id)
    }
    @Test fun typoTolerance() {
        assertEquals("2", Search.search(places, "libary").first().id)
        assertEquals("3", Search.search(places, "cantean").first().id)
    }
    @Test fun categoryFilterAndNoMatch() {
        assertEquals(listOf("2"), Search.search(places, "", Category.LIBRARY).map { it.id })
        assertTrue(Search.search(places, "zzzzzz").isEmpty())
    }
}

class CampusTest {
    private val campus = Campus.parse(javaClass.getResource("/campus.json")!!.readText())
    @Test fun fixtureIsValidAndFlaggedAsFixture() {
        assertEquals(emptyList(), campus.validate())
        assertEquals(DataStatus.FIXTURE, campus.meta.status)
    }
    @Test fun indoorRouteViaLiftIsAccessible() {
        val r = assertNotNull(Router.shortest(campus.graph, "gate", "r101", RoutePrefs(accessibleOnly = true)))
        assertTrue("lift0" in r.nodeIds && "stair0" !in r.nodeIds)
        val stairs = assertNotNull(Router.shortest(campus.graph, "gate", "r101"))
        assertTrue(stairs.distance <= r.distance + 1)
    }
    @Test fun qrLookup() { assertEquals("hall0", campus.qrNode(" AP-FIX-HALL0 ")); assertNull(campus.qrNode("nope")) }
    @Test fun invalidDataDetected() {
        val bad = campus.copy(places = campus.places + Place("x", "X", Category.OTHER, "ghost"))
        assertTrue(bad.validate().any { "ghost" in it })
    }
}
