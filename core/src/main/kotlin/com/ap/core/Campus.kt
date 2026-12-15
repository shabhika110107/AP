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
    /** Null until the campus location is surveyed. The app then shows a generic viewport, never a fake position. */
    val centerLat: Double? = null,
    val centerLng: Double? = null,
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
    val description: String = "",
)

/** A printed QR code placed at a surveyed spot; scanning it gives a trustworthy indoor position. */
@Serializable
data class QrAnchor(val code: String, val nodeId: String)

enum class MediaKind { ENTRANCE, STAIRS, LIFT, CORRIDOR, JUNCTION, DESTINATION, LANDMARK, PANORAMA }

/**
 * A real photograph (or panorama) taken on campus and tied to a graph node.
 * [asset] is a path under assets/media/. Only items with [verified]=true are ever shown to users.
 */
@Serializable
data class MediaItem(
    val id: String,
    val nodeId: String,
    val kind: MediaKind,
    val asset: String,
    val caption: String = "",
    val verified: Boolean = false,
    /** Optional compass direction (deg) the photo faces, to orient arrows. */
    val facing: Double? = null,
)

/** One scene of the (permitted, locally packaged) campus tour, linked to a verified location. */
@Serializable
data class TourScene(
    val id: String,
    val title: String,
    val asset: String,
    val nodeId: String? = null,
    val building: String? = null,
    val verified: Boolean = false,
)

@Serializable
data class Campus(
    val meta: CampusMeta,
    /** Boundary ring as [lng, lat] pairs. Empty until surveyed; geofencing is disabled without it. */
    val boundary: List<List<Double>> = emptyList(),
    val buildings: List<BuildingInfo> = emptyList(),
    val nodes: List<Node> = emptyList(),
    val edges: List<Edge> = emptyList(),
    val places: List<Place> = emptyList(),
    val qr: List<QrAnchor> = emptyList(),
    val media: List<MediaItem> = emptyList(),
    val tour: List<TourScene> = emptyList(),
) {
    val graph: Graph by lazy { Graph(nodes, edges) }
    val polygon: Polygon? by lazy {
        if (boundary.size >= 3) Polygon(boundary.map { LatLng(it[1], it[0]) }) else null
    }
    val hasData get() = nodes.isNotEmpty() && places.isNotEmpty()
    fun place(id: String) = places.firstOrNull { it.id == id }
    fun building(id: String?) = buildings.firstOrNull { it.id == id }
    fun qrNode(code: String) = qr.firstOrNull { it.code == code.trim() }?.nodeId

    /** Verified media for a node (never unverified items). */
    fun mediaAt(nodeId: String): List<MediaItem> = media.filter { it.nodeId == nodeId && it.verified }

    /** Returns a list of data problems; empty means structurally valid. */
    fun validate(): List<String> {
        val problems = mutableListOf<String>()
        val ids = nodes.map { it.id }
        if (ids.size != ids.toSet().size) problems += "Duplicate node ids"
        val idSet = ids.toSet()
        edges.forEach { if (it.from !in idSet || it.to !in idSet) problems += "Edge ${it.from}>${it.to} references unknown node" }
        places.forEach { if (it.nodeId !in idSet) problems += "Place ${it.id} references unknown node ${it.nodeId}" }
        qr.forEach { if (it.nodeId !in idSet) problems += "QR ${it.code} references unknown node" }
        media.forEach { if (it.nodeId !in idSet) problems += "Media ${it.id} references unknown node ${it.nodeId}" }
        tour.forEach { t -> if (t.nodeId != null && t.nodeId !in idSet) problems += "Tour scene ${t.id} references unknown node" }
        if (boundary.isNotEmpty() && boundary.size < 3) problems += "Boundary needs at least 3 points"
        if (boundary.any { it.size != 2 }) problems += "Boundary points must be [lng, lat]"
        if (problems.isEmpty() && ids.isNotEmpty()) {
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
