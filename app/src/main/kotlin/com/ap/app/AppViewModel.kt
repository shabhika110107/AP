package com.ap.app

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import com.ap.core.*

enum class Screen { HOME, SEARCH, DETAILS, ROUTES, NAV, FAVORITES, SETTINGS, ABOUT, SCAN, TOUR }
enum class PosSource { GPS, QR, MANUAL }

data class UserPos(val pos: LatLng, val accuracy: Double, val source: PosSource, val nodeId: String? = null, val floor: Int = 0, val building: String? = null)

class AppViewModel(app: Application) : AndroidViewModel(app) {
    val prefs = Prefs(app)
    val voice = Voice(app).also { it.muted = !prefs.voice }
    val campus: Campus = Campus.parse(app.assets.open("campus.json").bufferedReader().readText())
    val dataProblems = campus.validate()

    var screen by mutableStateOf(Screen.HOME)
    var onboarding by mutableStateOf(!prefs.onboarded)
    var query by mutableStateOf("")
    var category by mutableStateOf<Category?>(null)
    var selected by mutableStateOf<Place?>(null)
    var user by mutableStateOf<UserPos?>(null)
    var heading by mutableStateOf<Float?>(null)
    var gpsEnabled by mutableStateOf(true)
    var permissionGranted by mutableStateOf(false)

    var accessible by mutableStateOf(prefs.accessible)
    var muted by mutableStateOf(!prefs.voice)
    var osm by mutableStateOf(prefs.osm)
    var theme by mutableStateOf(prefs.theme)
    var largeText by mutableStateOf(prefs.largeText)
    var favorites by mutableStateOf(prefs.favorites)
    var recentPlaces by mutableStateOf(prefs.recentPlaces)
    var recentQueries by mutableStateOf(prefs.recentSearches)

    // routing
    var startPlace by mutableStateOf<Place?>(null)   // null = my position
    var routes by mutableStateOf<List<Route>>(emptyList())
    var routeIdx by mutableStateOf(0)
    var routeError by mutableStateOf<String?>(null)
    val blocked = mutableSetOf<String>()

    // navigation
    var steps by mutableStateOf<List<Step>>(emptyList())
    var stepIdx by mutableStateOf(0)
    var navRoute by mutableStateOf<Route?>(null)
    var remaining by mutableStateOf(0.0)
    var toNextStep by mutableStateOf(0.0)
    var rerouting by mutableStateOf(false)
    var arrived by mutableStateOf(false)
    var toast by mutableStateOf<String?>(null)
    private var tracker: NavigationTracker? = null
    private var announcedFor = -1
    private var announcedNear = -1

    // map focus
    var focusBuilding by mutableStateOf<String?>(null)
    var floor by mutableStateOf(0)
    var followUser by mutableStateOf(false)

    val results: List<Place> get() = Search.search(campus.places, query, category)
    fun isFav(p: Place) = p.id in favorites
    fun toggleFav(p: Place) { favorites = if (isFav(p)) favorites - p.id else favorites + p.id; prefs.favorites = favorites }

    fun open(p: Place) {
        selected = p
        recentPlaces = (listOf(p.id) + recentPlaces.filter { it != p.id }).take(10); prefs.recentPlaces = recentPlaces
        if (query.isNotBlank()) { recentQueries = (listOf(query.trim()) + recentQueries.filter { it != query.trim() }).take(8); prefs.recentSearches = recentQueries }
        focusBuilding = p.building; floor = p.floor
        screen = Screen.DETAILS
    }
    fun clearRecents() { recentPlaces = emptyList(); recentQueries = emptyList(); prefs.recentPlaces = emptyList(); prefs.recentSearches = emptyList() }
    fun updateAccessible(v: Boolean) { accessible = v; prefs.accessible = v; if (screen == Screen.ROUTES) computeRoutes() }
    fun updateMuted(v: Boolean) { muted = v; voice.muted = v; prefs.voice = !v; if (v) voice.stop() }
    fun updateOsm(v: Boolean) { osm = v; prefs.osm = v }
    fun updateTheme(v: Int) { theme = v; prefs.theme = v }
    fun updateLarge(v: Boolean) { largeText = v; prefs.largeText = v }

    /** Node the route starts from, or null with a reason when we cannot honestly place the user. */
    private fun startNode(): Pair<String?, String?> {
        startPlace?.let { return it.nodeId to null }
        val u = user ?: return null to "Waiting for your location. Turn on GPS, scan a QR code, or choose a starting point."
        u.nodeId?.let { return it to null }
        val n = campus.graph.nearestNode(u.pos) { it.building == null }
        if (n == null || Geo.distance(u.pos, LatLng(n.lat, n.lng)) > 150)
            return null to "You appear to be away from the mapped campus paths. Choose a starting point."
        return n.id to null
    }

    fun computeRoutes() {
        val dest = selected ?: return
        val (s, err) = startNode()
        if (s == null) { routes = emptyList(); routeError = err; return }
        val alts = Router.alternatives(campus.graph, s, dest.nodeId, RoutePrefs(accessibleOnly = accessible, blockedKeys = blocked))
        routes = alts; routeIdx = 0
        routeError = if (alts.isEmpty()) (if (accessible) "No verified accessible route exists to ${dest.name}. Turn off accessible routing to see other routes." else "No walkable route found to ${dest.name}.") else null
        if (s == dest.nodeId) routeError = "You are already at ${dest.name}."
    }

    fun showRoutes() { startPlace = startPlace; screen = Screen.ROUTES; computeRoutes() }

    fun startNavigation() {
        val r = routes.getOrNull(routeIdx) ?: return
        beginRoute(r, speak = true)
        screen = Screen.NAV; followUser = true
    }

    private fun beginRoute(r: Route, speak: Boolean) {
        val dest = selected ?: return
        navRoute = r; steps = Instructions.build(campus.graph, r, dest.name); stepIdx = 0; arrived = false
        tracker = NavigationTracker(campus.graph, r); remaining = r.distance; toNextStep = steps.firstOrNull { it.nodeIndex > 0 }?.let { stepDistance(r, 0, it.nodeIndex) } ?: r.distance
        announcedFor = -1; announcedNear = -1
        if (speak) { say(spoken(steps.getOrNull(0)), force = true); announcedFor = 0 }
    }

    fun stopNavigation() { tracker = null; navRoute = null; steps = emptyList(); arrived = false; followUser = false; voice.stop(); screen = if (selected != null) Screen.DETAILS else Screen.HOME }

    private fun stepDistance(r: Route, fromNode: Int, toNode: Int) = (fromNode until toNode).sumOf { r.arcs[it].length }

    fun say(t: String?, force: Boolean = false) { if (t != null) voice.say(t) }
    fun repeatInstruction() { voice.muted.let { if (!it) voice.say(spoken(steps.getOrNull(stepIdx)) ?: "") else toast = steps.getOrNull(stepIdx)?.text } }
    private fun spoken(s: Step?): String? = s?.text

    /** Called with every real GPS fix. */
    fun onFix(f: Fix) {
        val prev = user
        // Do not let a GPS fix override a fresher QR/manual indoor position while the user is indoors.
        val indoorHold = prev != null && prev.source != PosSource.GPS && prev.building != null && screen == Screen.NAV && f.accuracy > 15
        if (!indoorHold) user = UserPos(f.pos, f.accuracy, PosSource.GPS)
        gpsEnabled = true
        val t = tracker ?: return
        val r = navRoute ?: return
        if (indoorHold) return
        val p = t.update(f.pos, f.accuracy)
        remaining = p.remainingMeters
        if (p.arrived) { onArrive(); return }
        // current step = first step whose maneuver node is ahead of the matched segment
        val idx = steps.indexOfFirst { it.nodeIndex > p.segmentIndex }.let { if (it < 0) steps.lastIndex else it }
        if (idx != stepIdx) stepIdx = idx
        val step = steps[stepIdx]
        val toNode = Geo.distance(p.snapped, campus.graph.latLng(r.nodeIds[(p.segmentIndex + 1).coerceAtMost(r.nodeIds.lastIndex)])) +
            stepDistance(r, (p.segmentIndex + 1).coerceAtMost(step.nodeIndex), step.nodeIndex)
        toNextStep = toNode
        if (announcedNear != stepIdx && toNode < 40 && step.maneuver != Maneuver.DEPART) { announcedNear = stepIdx; say("In ${roundM(toNode)} meters, ${step.text.replaceFirstChar { it.lowercase() }}") }
        if (p.offRoute && !rerouting) reroute(f.pos)
    }

    private fun reroute(from: LatLng) {
        val dest = selected ?: return
        val n = campus.graph.nearestNode(from) { it.building == null } ?: return
        if (Geo.distance(from, LatLng(n.lat, n.lng)) > 150) { toast = "You are far from the mapped paths."; return }
        rerouting = true
        val alts = Router.shortest(campus.graph, n.id, dest.nodeId, RoutePrefs(accessibleOnly = accessible, blockedKeys = blocked))
        if (alts == null) { toast = "No route from here."; rerouting = false; return }
        say("Rerouting.")
        beginRoute(alts, speak = false)
        rerouting = false
    }

    fun reportBlocked() {
        val r = navRoute ?: return
        val i = (steps.getOrNull(stepIdx)?.nodeIndex ?: 1).coerceIn(1, r.nodeIds.lastIndex)
        blocked += Router.key(r.nodeIds[i - 1], r.nodeIds[i])
        val here = user?.nodeId ?: r.nodeIds[i - 1]
        val nr = Router.shortest(campus.graph, here, selected!!.nodeId, RoutePrefs(accessible, blocked))
        if (nr == null) toast = "No other route is available." else { say("Path blocked. Rerouting."); beginRoute(nr, false) }
    }

    /** Advance manually through steps (indoor, where GPS cannot place the user). */
    fun nextStep() {
        if (stepIdx < steps.lastIndex) { stepIdx++; toNextStep = 0.0; say(steps[stepIdx].text) } else onArrive()
    }
    fun prevStep() { if (stepIdx > 0) stepIdx-- }

    private fun onArrive() {
        if (arrived) return
        arrived = true; remaining = 0.0
        say("You have arrived at ${selected?.name ?: "your destination"}.")
    }

    /** QR scan: a surveyed anchor gives a trustworthy position and floor. */
    fun onQr(code: String): Boolean {
        val id = campus.qrNode(code)
        if (id == null) { toast = "This QR code is not part of AccessPath."; return false }
        val n = campus.graph.nodes.getValue(id)
        user = UserPos(LatLng(n.lat, n.lng), 2.0, PosSource.QR, id, n.floor, n.building)
        focusBuilding = n.building; floor = n.floor
        toast = "Position set from QR: ${n.name ?: id}"
        val r = navRoute
        if (r != null && screen == Screen.NAV) {
            val i = r.nodeIds.indexOf(id)
            if (i >= 0) { stepIdx = steps.indexOfFirst { it.nodeIndex > i }.let { s -> if (s < 0) steps.lastIndex else s }; tracker = NavigationTracker(campus.graph, r); remaining = (i until r.arcs.size).sumOf { r.arcs[it].length } }
            else { val nr = Router.shortest(campus.graph, id, selected!!.nodeId, RoutePrefs(accessible, blocked)); if (nr != null) { say("Route updated."); beginRoute(nr, false) } }
        }
        return true
    }

    fun setManualStart(p: Place?) { startPlace = p; if (screen == Screen.ROUTES) computeRoutes() }
    fun consumeToast() { toast = null }
    private fun roundM(d: Double) = (Math.round(d / 5.0) * 5).toInt().coerceAtLeast(5)
    override fun onCleared() { voice.shutdown() }
}

