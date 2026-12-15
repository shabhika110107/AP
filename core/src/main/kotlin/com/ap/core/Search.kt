package com.ap.core

import kotlinx.serialization.Serializable

enum class Category { BUILDING, DEPARTMENT, CLASSROOM, LAB, OFFICE, LIBRARY, FOOD, AUDITORIUM, HOSTEL, PARKING, WASHROOM, SPORTS, ENTRANCE, EMERGENCY, OTHER }

@Serializable
data class Place(
    val id: String,
    val name: String,
    val category: Category,
    /** Graph node that this place is reached at. */
    val nodeId: String,
    val aliases: List<String> = emptyList(),
    val description: String = "",
    val building: String? = null,
    val floor: Int = 0,
    val tourUrl: String? = null,
)

object Search {
    private fun norm(s: String) = s.lowercase().replace(Regex("[^a-z0-9 ]"), " ").replace(Regex("\\s+"), " ").trim()

    fun levenshtein(a: String, b: String): Int {
        if (a == b) return 0
        var prev = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val cur = IntArray(b.length + 1); cur[0] = i
            for (j in 1..b.length) cur[j] = minOf(cur[j - 1] + 1, prev[j] + 1, prev[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
            prev = cur
        }
        return prev[b.length]
    }

    /** Score of a query against one candidate string; higher is better, 0 = no match. */
    internal fun score(q: String, cand: String): Double {
        if (q.isEmpty()) return 0.0
        if (cand == q) return 100.0
        if (cand.startsWith(q)) return 90.0 - (cand.length - q.length) * 0.1
        val words = cand.split(' ')
        if (words.any { it.startsWith(q) }) return 80.0
        if (cand.contains(q)) return 70.0
        val qw = q.split(' ')
        // every query word must match some candidate word (prefix or within edit distance)
        var total = 0.0
        for (w in qw) {
            val best = words.maxOf { cw ->
                when {
                    cw == w -> 1.0
                    cw.startsWith(w) -> 0.9
                    w.length >= 4 && levenshtein(w, cw.take(w.length + 1)) <= (if (w.length >= 7) 2 else 1) -> 0.6
                    w.length >= 4 && levenshtein(w, cw) <= (if (w.length >= 7) 2 else 1) -> 0.6
                    else -> 0.0
                }
            }
            if (best == 0.0) return 0.0
            total += best
        }
        return 20.0 + 40.0 * total / qw.size
    }

    fun search(places: List<Place>, query: String, category: Category? = null, limit: Int = 20): List<Place> {
        val q = norm(query)
        val pool = if (category == null) places else places.filter { it.category == category }
        if (q.isEmpty()) return pool.take(limit)
        return pool.mapNotNull { p ->
            val s = (listOf(p.name) + p.aliases).maxOf { score(q, norm(it)) }
            if (s > 0) p to s else null
        }.sortedByDescending { it.second }.take(limit).map { it.first }
    }
}
