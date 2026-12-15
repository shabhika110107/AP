package com.ap.app

import android.app.Application
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import com.ap.core.*
import org.json.JSONArray
import org.json.JSONObject

enum class Tab { EXPLORE, SAVED, TOUR, SETTINGS }
enum class Screen { HOME, SEARCH, DETAILS, ROUTES, NAV, SCAN, ABOUT, SURVEY, BUILDING, GPS_STATUS, ACCESSIBILITY, TOUR_VIEW }
enum class PosSource { GPS, QR, MANUAL }

data class UserPos(
    val pos: LatLng, val accuracy: Double, val source: PosSource,
    val nodeId: String? = null, val floor: Int = 0, val building: String? = null,
)

data class SurveyPoint(val type: String, val name: String, val lat: Double, val lng: Double, val accuracy: Double, val samples: Int)

class AppViewModel(app: Application) : AndroidViewModel(app), LocationHub.Listener {
    private val ctx = app
    val prefs = Prefs(app)
    val voice = Voice(app).also { it.muted = !prefs.voice }
    val campus: Campus = CampusRepo.get(app)
    val dataProblems = campus.validate()

    var tab by mutableStateOf(Tab.EXPLORE)
    var screen by mutableStateOf(Screen.HOME)
    var onboarding by mutableStateOf(!prefs.onboarded)
    var query by mutableStateOf("")
    var category by mutableStateOf<Category?>(null)
    var selected by mutableStateOf<Place?>(null)
    var heading by mutableStateOf<Float?>(null)

    // ---- device location: only ever real platform fixes ----
    var fix by mutableStateOf<RawFix?>(null)
    var gpsState by mutableStateOf(GpsState.SEARCHING)
    var motion by mutableStateOf(Motion.UNKNOWN)
    var hasFine by mutableStateOf(false)
    var coarseOnly by mutableStateOf(false)
    var hasBackground by mutableStateOf(false)
    var notificationsOk by mutableStateOf(true)
    var locationServiceOn by mutableStateOf(true)
    /** Live position (GPS, QR or manual). GPS positions are cleared when the fix goes stale. */
    var user by mutableStateOf<UserPos?>(null)
    var campusState by mutableStateOf(prefs.campusState)
    /** Metres inside(+)/outside(-) the surveyed boundary using the latest usable fix. */
    var campusDistance by mutableStateOf<Double?>(null)
    var nearestPlace by mutableStateOf<Place?>(null)
    var welcomeBanner by mutableStateOf(false)
    private var lastCampusTick = 0L

    var accessible by mutableStateOf(prefs.accessible)
    var muted by mutableStateOf(!prefs.voice)
    var osm by mutableStateOf(prefs.osm)
    var theme by mutableStateOf(prefs.theme)
    var largeText by mutableStateOf(prefs.largeText)
    var welcomeEnabled by mutableStateOf(prefs.welcomeEnabled)
    var favorites by mutableStateOf(prefs.favorites)
    var recentPlaces by mutableStateOf(prefs.recentPlaces)
    var recentQueries by mutableStateOf(prefs.recentSearches)

    // routing
    var startPlace by mutableStateOf<Place?>(null)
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
    var offRoute by mutableStateOf(false)
    var rerouting by mutableStateOf(false)
    var arrived by mutableStateOf(false)
    var toast by mutableStateOf<String?>(null)
    private var tracker: NavigationTracker? = null
    private var announcedNear = -1

    // map focus
    var focusBuilding by mutableStateOf<String?>(null)
    var floor by mutableStateOf(0)
    var followUser by mutableStateOf(false)
    var viewedBuilding by mutableStateOf<BuildingInfo?>(null)
    var viewedScene by mutableStateOf<TourScene?>(null)

    // survey (staff tool)
    var surveyPoints by mutableStateOf(loadSurvey())
    var surveyCollecting by mutableStateOf<Pair<String, String>?>(null)
    var surveyProgress by mutableStateOf(0)
    private val surveySamples = mutableListOf<RawFix>()

    init {
        LocationHub.add(this)
        refreshEnvironment()
        LocationHub.best?.let { onFix(it) }
    }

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
    fun updateWelcome(v: Boolean) { welcomeEnabled = v; prefs.welcomeEnabled = v; CampusGeofence.register(ctx, campus) }

    // ---------------- location / environment ----------------

    fun refreshEnvironment() {
        hasFine = LocationHub.hasFine(ctx); coarseOnly = LocationHub.hasCoarseOnly(ctx)
        hasBackground = LocationHub.hasBackground(ctx); notificationsOk = Notifications.canPost(ctx)
        locationServiceOn = LocationHub.providerEnabled(ctx)
        updateGpsState()
    }

    /** Called about once a second by the UI so stale/timeout states appear without needing a new fix. */
    fun tick() {
        updateGpsState()
        if (gpsState == GpsState.STALE || gpsState == GpsState.TIMED_OUT) {
            user?.takeIf { it.source == PosSource.GPS }?.let { user = null }
            nearestPlace = null
        }
    }

    private fun updateGpsState() {
        gpsState = FixPolicy.classify(hasFine, locationServiceOn, LocationHub.best, SystemClock.elapsedRealtime(), LocationHub.searchingSinceMs)
    }

    override fun onEnvironmentChanged() { refreshEnvironment() }

    override fun onFix(fix: RawFix) { onFix2(fix) }

    private fun onFix2(f: RawFix) {
        this.fix = f
        motion = FixPolicy.motion(LocationHub.recentFixes())
        updateGpsState()
        collectSurvey(f)
        if (f.accuracy <= FixPolicy.DISPLAY_LIMIT) {
            val prev = user
            // A fresh QR/manual indoor position is held until the GPS fix is genuinely good (>= good accuracy).
            val hold = prev != null && prev.source != PosSource.GPS && prev.building != null && f.accuracy > FixPolicy.GOOD_ACCURACY
            if (!hold) user = UserPos(f.pos, f.accuracy, PosSource.GPS)
        }
        campusUpdate(f)
        navUpdate(f)
    }

    private fun campusUpdate(f: RawFix) {
        val poly = campus.polygon ?: return
        if (f.accuracy <= 50.0) {
            campusDistance = poly.signedDistance(f.pos)
            val ev = CampusMonitor.process(ctx, campus, f.pos, f.accuracy)
            campusState = prefs.campusState
            if (ev == CampusEvent.ENTERED) welcomeBanner = true
            if (ev == CampusEvent.LEFT) welcomeBanner = false
        }
        if (campusState == CampusState.INSIDE && f.accuracy <= FixPolicy.GOOD_ACCURACY * 1.5) {
            nearestPlace = campus.places.minByOrNull { Geo.distance(f.pos, campus.graph.latLng(it.nodeId)) }
                ?.takeIf { Geo.distance(f.pos, campus.graph.latLng(it.nodeId)) < 80 }
        } else nearestPlace = null
    }

    /** Called when permission was granted from a system dialog. */
    fun onPermissionResult() {
        refreshEnvironment()
        LocationHub.restartIfActive(ctx)
        CampusGeofence.register(ctx, campus)
    }

    // ---------------- routing ----------------

    /** Start node, or null with an honest reason. Never falls back to a made-up position. */
    private fun startNode(): Pair<String?, String?> {
        startPlace?.let { return it.nodeId to null }
        val u = user ?: return null to when (gpsState) {
            GpsState.NO_PERMISSION -> "Location permission is off. Allow it in Settings, or choose a starting point."
            GpsState.PROVIDER_OFF -> "Location is turned off on this phone. Turn it on, or choose a starting point."
            GpsState.TIMED_OUT -> "Couldn't get a GPS fix. Move outdoors, or choose a starting point."
            GpsState.STALE -> "GPS signal was lost. Wait for it to return, or choose a starting point."
            else -> "Still finding your location. Wait a moment, or choose a starting point."
        }
        u.nodeId?.let { return it to null }
        if (u.accuracy > 50) return null to "GPS accuracy is only ±${u.accuracy.toInt()} m. Wait for a better fix, or choose a starting point."
        val n = campus.graph.nearestNode(u.pos) { it.building == null }
        if (n == null || Geo.distance(u.pos, LatLng(n.lat, n.lng)) > 150)
            return null to "You're not near a mapped campus path. Choose a starting point."
        return n.id to null
    }

    fun computeRoutes() {
        val dest = selected ?: return
        if (!campus.hasData) { routes = emptyList(); routeError = "Campus map data hasn't been installed yet."; return }
        val (s, err) = startNode()
        if (s == null) { routes = emptyList(); routeError = err; return }
        val alts = Router.alternatives(campus.graph, s, dest.nodeId, RoutePrefs(accessibleOnly = accessible, blockedKeys = blocked))
        routes = alts; routeIdx = 0
        routeError = if (alts.isEmpty()) (if (accessible) "No verified accessible route exists to ${dest.name}. Turn off accessible routing to see other routes." else "No verified walking path connects to ${dest.name}.") else null
        if (s == dest.nodeId) routeError = "You are already at ${dest.name}."
    }

    fun showRoutes() { screen = Screen.ROUTES; computeRoutes() }

    fun startNavigation() {
        val r = routes.getOrNull(routeIdx) ?: return
        beginRoute(r, speak = true)
        screen = Screen.NAV; followUser = true
        NavigationService.start(ctx, "Navigating to ${selected?.name ?: "destination"}", steps.firstOrNull()?.text ?: "")
    }

    private fun beginRoute(r: Route, speak: Boolean) {
        val dest = selected ?: return
        navRoute = r; steps = Instructions.build(campus.graph, r, dest.name); stepIdx = 0; arrived = false; offRoute = false
        tracker = NavigationTracker(campus.graph, r); remaining = r.distance
        toNextStep = steps.firstOrNull { it.nodeIndex > 0 }?.let { stepDistance(r, 0, it.nodeIndex) } ?: r.distance
        announcedNear = -1
        if (speak) say(steps.getOrNull(0)?.text)
    }

    fun stopNavigation() {
        tracker = null; navRoute = null; steps = emptyList(); arrived = false; offRoute = false; followUser = false; voice.stop()
        NavigationService.stop(ctx)
        screen = if (selected != null) Screen.DETAILS else Screen.HOME
    }

    private fun stepDistance(r: Route, fromNode: Int, toNode: Int) = (fromNode until toNode).sumOf { r.arcs[it].length }
    private fun say(t: String?) { if (t != null) voice.say(t) }
    fun repeatInstruction() { val s = steps.getOrNull(stepIdx) ?: return; if (!muted) voice.say(s.text) else toast = s.text }

    /** Verified photos for the current step's location (and the next, so users see what's ahead). */
    fun mediaForCurrentStep(): List<MediaItem> {
        val r = navRoute ?: return emptyList()
        val s = steps.getOrNull(stepIdx) ?: return emptyList()
        return campus.mediaAt(r.nodeIds[s.nodeIndex.coerceIn(0, r.nodeIds.lastIndex)])
    }

    private fun navUpdate(f: RawFix) {
        val t = tracker ?: return
        val r = navRoute ?: return
        val u = user ?: return
        if (u.source != PosSource.GPS) return
        val p = t.update(f.pos, f.accuracy)
        remaining = p.remainingMeters
        offRoute = p.offRoute
        if (p.arrived) { onArrive(); return }
        val idx = steps.indexOfFirst { it.nodeIndex > p.segmentIndex }.let { if (it < 0) steps.lastIndex else it }
        if (idx != stepIdx) { stepIdx = idx; Notifications.updateNavigation(ctx, "Navigating to ${selected?.name}", steps[idx].text) }
        val step = steps[stepIdx]
        toNextStep = Geo.distance(p.snapped, campus.graph.latLng(r.nodeIds[(p.segmentIndex + 1).coerceAtMost(r.nodeIds.lastIndex)])) +
            stepDistance(r, (p.segmentIndex + 1).coerceAtMost(step.nodeIndex), step.nodeIndex)
        if (announcedNear != stepIdx && toNextStep < 40 && step.maneuver != Maneuver.DEPART) {
            announcedNear = stepIdx; say("In ${roundM(toNextStep)} meters, ${step.text.replaceFirstChar { it.lowercase() }}")
        }
        // A user standing still with a drifting fix must not trigger a reroute.
        if (p.offRoute && !rerouting && motion != Motion.STATIONARY) reroute(f.pos)
    }

    private fun reroute(from: LatLng) {
        val dest = selected ?: return
        val n = campus.graph.nearestNode(from) { it.building == null } ?: return
        if (Geo.distance(from, LatLng(n.lat, n.lng)) > 150) { toast = "You are far from the mapped paths."; return }
        rerouting = true
        val nr = Router.shortest(campus.graph, n.id, dest.nodeId, RoutePrefs(accessibleOnly = accessible, blockedKeys = blocked))
        if (nr == null) { toast = "No verified path from here."; rerouting = false; return }
        say("Rerouting.")
        beginRoute(nr, speak = false)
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

    fun nextStep() { if (stepIdx < steps.lastIndex) { stepIdx++; toNextStep = 0.0; say(steps[stepIdx].text) } else onArrive() }
    fun prevStep() { if (stepIdx > 0) stepIdx-- }

    private fun onArrive() {
        if (arrived) return
        arrived = true; remaining = 0.0
        say("You have arrived at ${selected?.name ?: "your destination"}.")
    }

    /** QR scan: a surveyed anchor gives a trustworthy position, floor and building at that moment only. */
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
            if (i >= 0) {
                stepIdx = steps.indexOfFirst { it.nodeIndex > i }.let { s -> if (s < 0) steps.lastIndex else s }
                tracker = NavigationTracker(campus.graph, r); remaining = (i until r.arcs.size).sumOf { r.arcs[it].length }
            } else {
                val nr = Router.shortest(campus.graph, id, selected!!.nodeId, RoutePrefs(accessible, blocked))
                if (nr != null) { say("Route updated."); beginRoute(nr, false) }
            }
        }
        return true
    }

    fun setManualStart(p: Place?) { startPlace = p; if (screen == Screen.ROUTES) computeRoutes() }
    fun consumeToast() { toast = null }
    private fun roundM(d: Double) = (Math.round(d / 5.0) * 5).toInt().coerceAtLeast(5)

    // ---------------- staff survey tool: records real GPS measurements, averaged ----------------

    private fun loadSurvey(): List<SurveyPoint> = prefs.survey.lines().filter { it.isNotBlank() }.mapNotNull {
        runCatching {
            val o = JSONObject(it)
            SurveyPoint(o.getString("type"), o.getString("name"), o.getDouble("lat"), o.getDouble("lng"), o.getDouble("accuracy"), o.getInt("samples"))
        }.getOrNull()
    }

    private fun saveSurvey() {
        prefs.survey = surveyPoints.joinToString("\n") {
            JSONObject().put("type", it.type).put("name", it.name).put("lat", it.lat).put("lng", it.lng).put("accuracy", it.accuracy).put("samples", it.samples).toString()
        }
    }

    fun startSurveyCapture(type: String, name: String) {
        surveySamples.clear(); surveyProgress = 0; surveyCollecting = type to name
    }

    private fun collectSurvey(f: RawFix) {
        val (type, name) = surveyCollecting ?: return
        if (f.accuracy > 20.0) return
        if (surveySamples.lastOrNull()?.elapsedMs == f.elapsedMs) return
        surveySamples += f; surveyProgress = surveySamples.size
        if (surveySamples.size >= SURVEY_SAMPLES) {
            val lat = surveySamples.map { it.pos.lat }.average(); val lng = surveySamples.map { it.pos.lng }.average()
            surveyPoints = surveyPoints + SurveyPoint(type, name, lat, lng, surveySamples.map { it.accuracy }.average(), surveySamples.size)
            saveSurvey(); surveyCollecting = null; surveySamples.clear(); surveyProgress = 0
            toast = "Saved \"$name\""
        }
    }

    fun cancelSurveyCapture() { surveyCollecting = null; surveySamples.clear(); surveyProgress = 0 }
    fun deleteSurveyPoint(p: SurveyPoint) { surveyPoints = surveyPoints - p; saveSurvey() }
    fun clearSurvey() { surveyPoints = emptyList(); saveSurvey() }

    /** JSON handed to the maintainer to build campus.json from real measurements. */
    fun surveyExport(): String {
        val arr = JSONArray()
        surveyPoints.forEach { arr.put(JSONObject().put("type", it.type).put("name", it.name).put("lat", it.lat).put("lng", it.lng).put("accuracyM", it.accuracy).put("samples", it.samples)) }
        return JSONObject().put("app", "AccessPath survey").put("version", BuildConfig.VERSION_NAME).put("points", arr).toString(2)
    }

    override fun onCleared() { LocationHub.remove(this); voice.shutdown() }

    companion object { const val SURVEY_SAMPLES = 10 }
}
