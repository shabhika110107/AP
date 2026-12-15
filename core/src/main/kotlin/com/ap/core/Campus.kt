package com.ap.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class CampusMeta(
    val name: String,
    /** VERIFIED only when every coordinate was confirmed on site. FIXTURE data must never ship as real. */
    val status: DataStatus,
    val version: String = "0",
    val note: String = "",
    val centerLat: Double,
    val centerLng: Double,
    val defaultZoom: Double = 17.0,
)

@Serializable
data class BuildingInfo(
    val id: String,
    val name: String,
    /** Footprint ring as [lng, lat] pairs; empty if unknown. */
    val footprint: List<List<Double>> = emptyList(),
    val floors: List<Int> = listOf(0),
    val tourUrl: String? = null,
)

/** A printed QR code placed at a surveyed spot; scanning it gives a trustworthy indoor position. */
@Serializable
data class QrAnchor(val code: String, val nodeId: String)

@Serializable
data class Campus(
    val meta: CampusMeta,
    val buildings: List<BuildingInfo> = emptyList(),
    val nodes: List<Node>,
    val edges: List<Edge>,
    val places: List<Place>,
    val qr: List<QrAnchor> = emptyList(),
) {
    val graph: Graph by lazy { Graph(nodes, edges) }
    fun place(id: String) = places.firstOrNull { it.id == id }
    fun building(id: String?) = buildings.firstOrNull { it.id == id }
    fun qrNode(code: String) = qr.firstOrNull { it.code == code.trim() }?.nodeId

    /** Returns a list of data problems; empty means structurally valid. */
    fun validate(): List<String> {
        val problems = mutableListOf<String>()
        val ids = nodes.map { it.id }
        if (ids.size != ids.toSet().size) problems += "Duplicate node ids"
        val idSet = ids.toSet()
        edges.forEach { if (it.from !in idSet || it.to !in idSet) problems += "Edge ${it.from}>${it.to} references unknown node" }
        places.forEach { if (it.nodeId !in idSet) problems += "Place ${it.id} references unknown node ${it.nodeId}" }
        qr.forEach { if (it.nodeId !in idSet) problems += "QR ${it.code} references unknown node" }
        if (problems.isEmpty()) {
            val seen = HashSet<String>(); val stack = ArrayDeque<String>()
            stack.add(ids.first()); seen.add(ids.first())
            while (stack.isNotEmpty()) { val u = stack.removeLast(); graph.arcs(u).forEach { if (seen.add(it.to)) stack.add(it.to) } }
            if (seen.size != idSet.size) problems += "Graph is not connected (${idSet.size - seen.size} unreachable nodes)"
        }
        return problems
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }
        fun parse(text: String): Campus = json.decodeFromString(serializer(), text)
    }
}
