package com.ap.core

import java.util.PriorityQueue

data class RoutePrefs(
    val accessibleOnly: Boolean = false,
    /** Edge keys ("from>to") the user/system has flagged blocked at runtime. */
    val blockedKeys: Set<String> = emptySet(),
)

data class Route(val nodeIds: List<String>, val arcs: List<Graph.Arc>, val distance: Double) {
    /** Walking time at given speed (m/s). Stairs are slowed. */
    fun seconds(speed: Double = 1.25): Double =
        arcs.sumOf { it.length / (if (it.edge.type == EdgeType.STAIRS) speed * 0.6 else speed) }
}

object Router {
    fun key(from: String, to: String) = "$from>$to"

    private fun usable(a: Graph.Arc, from: String, p: RoutePrefs): Boolean {
        if (a.edge.blocked) return false
        if (key(from, a.to) in p.blockedKeys || key(a.to, from) in p.blockedKeys) return false
        if (p.accessibleOnly && (!a.edge.accessible || a.edge.type == EdgeType.STAIRS)) return false
        return true
    }

    /** A* shortest path. [penalty] multiplies the cost of specific edge keys (used for alternatives). */
    fun shortest(
        g: Graph, start: String, goal: String, prefs: RoutePrefs = RoutePrefs(),
        penalty: Map<String, Double> = emptyMap(),
    ): Route? {
        if (start !in g.nodes || goal !in g.nodes) return null
        val goalLL = g.latLng(goal)
        val dist = HashMap<String, Double>().apply { put(start, 0.0) }
        val prev = HashMap<String, Pair<String, Graph.Arc>>()
        val pq = PriorityQueue<Pair<String, Double>>(compareBy { it.second })
        pq.add(start to Geo.distance(g.latLng(start), goalLL))
        val done = HashSet<String>()
        while (pq.isNotEmpty()) {
            val (u, _) = pq.poll()
            if (!done.add(u)) continue
            if (u == goal) break
            for (a in g.arcs(u)) {
                if (!usable(a, u, prefs) || a.to in done) continue
                val cost = a.length * (penalty[key(u, a.to)] ?: penalty[key(a.to, u)] ?: 1.0)
                val nd = dist.getValue(u) + cost
                if (nd < (dist[a.to] ?: Double.MAX_VALUE)) {
                    dist[a.to] = nd; prev[a.to] = u to a
                    pq.add(a.to to nd + Geo.distance(g.latLng(a.to), goalLL))
                }
            }
        }
        if (goal != start && goal !in prev) return null
        val ids = ArrayDeque<String>(); val arcs = ArrayDeque<Graph.Arc>()
        var cur = goal; ids.addFirst(cur)
        while (cur != start) { val (p, a) = prev.getValue(cur); arcs.addFirst(a); ids.addFirst(p); cur = p }
        return Route(ids.toList(), arcs.toList(), arcs.sumOf { it.length })
    }

    /**
     * Alternative routes via iterative edge penalisation. Alternatives must be genuinely different
     * (<= 70% shared length with each already-chosen route) and no longer than 1.6x the shortest.
     */
    fun alternatives(g: Graph, start: String, goal: String, prefs: RoutePrefs = RoutePrefs(), max: Int = 3): List<Route> {
        val best = shortest(g, start, goal, prefs) ?: return emptyList()
        val result = mutableListOf(best)
        val pen = HashMap<String, Double>()
        var attempts = 0
        while (result.size < max && attempts++ < 8) {
            result.last().arcs.forEachIndexed { i, _ ->
                val k = key(result.last().nodeIds[i], result.last().nodeIds[i + 1])
                pen[k] = (pen[k] ?: 1.0) * 2.5
            }
            val cand = shortest(g, start, goal, prefs, pen) ?: break
            if (cand.distance > best.distance * 1.6) continue
            if (result.none { overlap(it, cand) > 0.7 }) result += cand
        }
        return result.sortedBy { it.distance }
    }

    private fun overlap(a: Route, b: Route): Double {
        val ea = a.nodeIds.zipWithNext { x, y -> setOf(x, y) }.toSet()
        var shared = 0.0
        b.nodeIds.zipWithNext().forEachIndexed { i, (x, y) -> if (setOf(x, y) in ea) shared += b.arcs[i].length }
        return if (b.distance == 0.0) 1.0 else shared / b.distance
    }
}
