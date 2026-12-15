package com.ap.core

enum class Maneuver { DEPART, STRAIGHT, SLIGHT_LEFT, LEFT, SHARP_LEFT, SLIGHT_RIGHT, RIGHT, SHARP_RIGHT, UTURN, ENTER_BUILDING, EXIT_BUILDING, STAIRS_UP, STAIRS_DOWN, LIFT_UP, LIFT_DOWN, ARRIVE }

data class Step(
    val maneuver: Maneuver,
    val text: String,
    /** Index into route.nodeIds where this step's maneuver happens. */
    val nodeIndex: Int,
    /** Metres from the previous maneuver to this one. */
    val distance: Double,
    val toFloor: Int? = null,
)

object Instructions {
    private fun classify(angle: Double): Maneuver {
        val a = kotlin.math.abs(angle)
        return when {
            a < 20 -> Maneuver.STRAIGHT
            a < 60 -> if (angle > 0) Maneuver.SLIGHT_RIGHT else Maneuver.SLIGHT_LEFT
            a < 135 -> if (angle > 0) Maneuver.RIGHT else Maneuver.LEFT
            a < 170 -> if (angle > 0) Maneuver.SHARP_RIGHT else Maneuver.SHARP_LEFT
            else -> Maneuver.UTURN
        }
    }
    private fun phrase(m: Maneuver) = when (m) {
        Maneuver.STRAIGHT -> "Continue straight"
        Maneuver.SLIGHT_LEFT -> "Bear slightly left"
        Maneuver.LEFT -> "Turn left"
        Maneuver.SHARP_LEFT -> "Make a sharp left"
        Maneuver.SLIGHT_RIGHT -> "Bear slightly right"
        Maneuver.RIGHT -> "Turn right"
        Maneuver.SHARP_RIGHT -> "Make a sharp right"
        Maneuver.UTURN -> "Make a U-turn"
        else -> ""
    }

    /** Build turn-by-turn steps. Straight-through nodes are merged into one segment. */
    fun build(g: Graph, r: Route, destinationName: String): List<Step> {
        val steps = mutableListOf<Step>()
        if (r.nodeIds.size < 2) return listOf(Step(Maneuver.ARRIVE, "You are at $destinationName", 0, 0.0))
        var acc = 0.0
        fun flush(s: Step) { steps += s.copy(distance = acc); acc = 0.0 }
        val first = r.nodeIds[0]
        steps += Step(Maneuver.DEPART, "Head toward ${g.nodes.getValue(r.nodeIds[1]).name ?: "the path ahead"}", 0, 0.0)
        for (i in 1 until r.nodeIds.size) {
            val arc = r.arcs[i - 1]
            val node = g.nodes.getValue(r.nodeIds[i]); val prevNode = g.nodes.getValue(r.nodeIds[i - 1])
            acc += arc.length
            val isLast = i == r.nodeIds.size - 1
            when {
                arc.edge.type == EdgeType.STAIRS || arc.edge.type == EdgeType.LIFT -> {
                    val up = node.floor > prevNode.floor
                    val lift = arc.edge.type == EdgeType.LIFT
                    val m = if (lift) (if (up) Maneuver.LIFT_UP else Maneuver.LIFT_DOWN) else (if (up) Maneuver.STAIRS_UP else Maneuver.STAIRS_DOWN)
                    val how = if (lift) "Take the lift" else "Take the stairs"
                    flush(Step(m, "$how ${if (up) "up" else "down"} to floor ${node.floor}", i, 0.0, node.floor))
                }
                prevNode.building == null && node.building != null ->
                    flush(Step(Maneuver.ENTER_BUILDING, "Enter ${node.building} through ${prevNode.name ?: "the entrance"}", i, 0.0))
                prevNode.building != null && node.building == null ->
                    flush(Step(Maneuver.EXIT_BUILDING, "Exit the building", i, 0.0))
                isLast -> flush(Step(Maneuver.ARRIVE, "You have arrived at $destinationName", i, 0.0))
                else -> {
                    val next = g.nodes.getValue(r.nodeIds[i + 1])
                    if (next.floor != node.floor && r.arcs[i].edge.type != EdgeType.PATH) continue
                    val h1 = Geo.bearing(g.latLng(prevNode.id), g.latLng(node.id))
                    val h2 = Geo.bearing(g.latLng(node.id), g.latLng(next.id))
                    val m = classify(Geo.turnAngle(h1, h2))
                    if (m != Maneuver.STRAIGHT) flush(Step(m, phrase(m) + (node.name?.let { " at $it" } ?: ""), i, 0.0))
                }
            }
        }
        if (steps.last().maneuver != Maneuver.ARRIVE) steps += Step(Maneuver.ARRIVE, "You have arrived at $destinationName", r.nodeIds.lastIndex, acc)
        return steps
    }
}
