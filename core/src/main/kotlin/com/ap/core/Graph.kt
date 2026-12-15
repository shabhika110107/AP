package com.ap.core

import kotlinx.serialization.Serializable

enum class EdgeType { PATH, ROAD, CORRIDOR, STAIRS, LIFT, RAMP, ENTRANCE }

/** Provenance of a data item. Only VERIFIED data may be presented as real campus truth. */
enum class DataStatus { VERIFIED, UNVERIFIED, FIXTURE }

@Serializable
data class Node(
    val id: String,
    val lat: Double,
    val lng: Double,
    /** null = outdoor. Otherwise building id. */
    val building: String? = null,
    val floor: Int = 0,
    val name: String? = null,
)

@Serializable
data class Edge(
    val from: String,
    val to: String,
    val type: EdgeType = EdgeType.PATH,
    /** Explicit length in metres; computed from coordinates when null (not for floor changes). */
    val length: Double? = null,
    /** True only when verified step-free. */
    /** Step-free ONLY if surveyed and confirmed. Unverified edges default to not accessible. */
    val accessible: Boolean = false,
    val blocked: Boolean = false,
    val oneWay: Boolean = false,
)

class Graph(nodes: List<Node>, edges: List<Edge>) {
    val nodes: Map<String, Node> = nodes.associateBy { it.id }
    data class Arc(val to: String, val length: Double, val edge: Edge)
    private val adj = HashMap<String, MutableList<Arc>>()
    val edges: List<Edge> = edges
    init {
        for (e in edges) {
            val a = this.nodes[e.from] ?: error("Edge references unknown node ${e.from}")
            val b = this.nodes[e.to] ?: error("Edge references unknown node ${e.to}")
            val len = e.length ?: Geo.distance(LatLng(a.lat, a.lng), LatLng(b.lat, b.lng))
            adj.getOrPut(e.from) { mutableListOf() }.add(Arc(e.to, len, e))
            if (!e.oneWay) adj.getOrPut(e.to) { mutableListOf() }.add(Arc(e.from, len, e))
        }
    }
    fun arcs(id: String): List<Arc> = adj[id] ?: emptyList()
    fun latLng(id: String) = nodes.getValue(id).let { LatLng(it.lat, it.lng) }
    fun nearestNode(p: LatLng, filter: (Node) -> Boolean = { true }): Node? =
        nodes.values.filter(filter).minByOrNull { Geo.distance(p, LatLng(it.lat, it.lng)) }
}
