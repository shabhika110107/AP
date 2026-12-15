package com.ap.app

import android.graphics.PointF
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.ap.core.*
import org.json.JSONArray
import org.json.JSONObject
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.android.geometry.LatLng as MLatLng

/** Neutral regional viewport used only when the campus has not been surveyed. It is not a user location. */
private val REGION_VIEWPORT = MLatLng(11.0168, 76.9558)

private fun styleJson(dark: Boolean, osm: Boolean): String {
    val bg = if (dark) "#10151C" else "#EFEDE6"
    val fill = if (dark) "#2C3A52" else "#D7DEEA"
    val outline = if (dark) "#7C93BA" else "#7288AE"
    val line = if (dark) "#566075" else "#FFFFFF"
    val casing = if (dark) "#323A49" else "#C6C2B6"
    val empty = """{"type":"geojson","data":{"type":"FeatureCollection","features":[]}}"""
    return """{"version":8,"name":"ap",
"sources":{"osm":{"type":"raster","tiles":["https://tile.openstreetmap.org/{z}/{x}/{y}.png"],"tileSize":256,"maxzoom":19,"attribution":"© OpenStreetMap contributors"},
"boundary":$empty,"footprints":$empty,"paths":$empty,"route":$empty,"places":$empty,"user":$empty,"accuracy":$empty},
"layers":[
{"id":"bg","type":"background","paint":{"background-color":"$bg"}},
{"id":"osm","type":"raster","source":"osm","layout":{"visibility":"${if (osm) "visible" else "none"}"},"paint":{"raster-opacity":${if (dark) 0.3 else 0.8},"raster-saturation":-0.3,"raster-brightness-max":${if (dark) 0.5 else 1.0}}},
{"id":"boundary-fill","type":"fill","source":"boundary","paint":{"fill-color":"#C8963E","fill-opacity":0.06}},
{"id":"boundary-line","type":"line","source":"boundary","paint":{"line-color":"#C8963E","line-width":2.5,"line-dasharray":[3,2]}},
{"id":"fp-fill","type":"fill","source":"footprints","paint":{"fill-color":"$fill","fill-opacity":0.92}},
{"id":"fp-line","type":"line","source":"footprints","paint":{"line-color":"$outline","line-width":1.4}},
{"id":"paths-casing","type":"line","source":"paths","layout":{"line-cap":"round","line-join":"round"},"paint":{"line-color":"$casing","line-width":["interpolate",["linear"],["zoom"],15,3,20,10]}},
{"id":"paths","type":"line","source":"paths","layout":{"line-cap":"round","line-join":"round"},"paint":{"line-color":"$line","line-width":["interpolate",["linear"],["zoom"],15,1.5,20,6]}},
{"id":"route-casing","type":"line","source":"route","layout":{"line-cap":"round","line-join":"round"},"paint":{"line-color":"#0842A0","line-width":["interpolate",["linear"],["zoom"],15,7,20,16]}},
{"id":"route","type":"line","source":"route","layout":{"line-cap":"round","line-join":"round"},"paint":{"line-color":["case",["==",["get","alt"],1],"#8AB4F8","#1A73E8"],"line-width":["interpolate",["linear"],["zoom"],15,4,20,11]}},
{"id":"accuracy","type":"circle","source":"accuracy","paint":{"circle-radius":["get","r"],"circle-color":"#1A73E8","circle-opacity":0.14,"circle-stroke-color":"#1A73E8","circle-stroke-opacity":0.35,"circle-stroke-width":1}},
{"id":"places","type":"circle","source":"places","paint":{"circle-radius":["case",["==",["get","sel"],1],12,7],"circle-color":["get","color"],"circle-stroke-color":"#FFFFFF","circle-stroke-width":2.5}},
{"id":"user-halo","type":"circle","source":"user","paint":{"circle-radius":14,"circle-color":"#FFFFFF","circle-opacity":0.97}},
{"id":"user","type":"circle","source":"user","paint":{"circle-radius":9,"circle-color":["get","color"]}}
]}"""
}

private fun fc(features: List<JSONObject>) = JSONObject().put("type", "FeatureCollection").put("features", JSONArray(features)).toString()
private fun feature(geom: JSONObject, props: Map<String, Any> = emptyMap()) = JSONObject().put("type", "Feature").put("geometry", geom).put("properties", JSONObject(props))
private fun point(lat: Double, lng: Double) = JSONObject().put("type", "Point").put("coordinates", JSONArray(listOf(lng, lat)))
private fun line(pts: List<LatLng>) = JSONObject().put("type", "LineString").put("coordinates", JSONArray(pts.map { JSONArray(listOf(it.lng, it.lat)) }))
private fun ring(pts: List<List<Double>>) = JSONObject().put("type", "Polygon").put("coordinates", JSONArray().put(JSONArray(pts.map { JSONArray(it) })))

private fun categoryColor(c: Category) = when (c) {
    Category.BUILDING, Category.DEPARTMENT -> "#123B6D"; Category.FOOD -> "#D98A1F"; Category.LIBRARY -> "#7B4FA3"
    Category.PARKING -> "#1A73E8"; Category.EMERGENCY -> "#B3382C"; Category.WASHROOM -> "#00796B"
    Category.HOSTEL -> "#8D6E63"; Category.SPORTS -> "#2F7D5B"; Category.ENTRANCE -> "#202124"; else -> "#5F6368"
}

fun legend(): List<Pair<String, String>> = listOf(
    "Building / department" to "#123B6D", "Food" to "#D98A1F", "Library" to "#7B4FA3", "Parking" to "#1A73E8",
    "Emergency" to "#B3382C", "Washroom" to "#00796B", "Sports" to "#2F7D5B", "Entrance" to "#202124",
)

private data class Label(val text: String, val x: Float, val y: Float)

@Composable
fun CampusMap(vm: AppViewModel, dark: Boolean, modifier: Modifier = Modifier, recenter: Int, bottomPad: Int, onPlaceTap: (Place) -> Unit) {
    val ctx = LocalContext.current
    val density = LocalDensity.current
    val mapView = remember { MapView(ctx) }
    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    var styleReady by remember { mutableStateOf(false) }
    var labels by remember { mutableStateOf<List<Label>>(emptyList()) }
    var userScreen by remember { mutableStateOf<PointF?>(null) }
    var bearing by remember { mutableStateOf(0.0) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_START -> mapView.onStart(); Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause(); Lifecycle.Event.ON_STOP -> mapView.onStop()
                else -> {}
            }
        }
        lifecycle.addObserver(obs); mapView.onCreate(null)
        onDispose { lifecycle.removeObserver(obs); mapView.onDestroy() }
    }
    val tap by rememberUpdatedState(onPlaceTap)
    val c = vm.campus
    val userState by rememberUpdatedState(vm.user)

    // Anchors for building labels: footprint centroid, else mean of that building's ground-floor nodes.
    val anchors = remember(c) {
        c.buildings.mapNotNull { b ->
            val fp = b.footprint.dropLast(if (b.footprint.size > 3 && b.footprint.first() == b.footprint.last()) 1 else 0)
            val ll = if (fp.size >= 3) MLatLng(fp.map { it[1] }.average(), fp.map { it[0] }.average())
            else c.nodes.filter { it.building == b.id }.takeIf { it.isNotEmpty() }?.let { MLatLng(it.map { n -> n.lat }.average(), it.map { n -> n.lng }.average()) }
            ll?.let { b.name to it }
        }
    }

    fun refreshOverlay(m: MapLibreMap) {
        bearing = m.cameraPosition.bearing
        labels = if (m.cameraPosition.zoom < 16.3) emptyList() else anchors.map { (n, ll) -> m.projection.toScreenLocation(ll).let { Label(n, it.x, it.y) } }
        userState?.let { u -> userScreen = m.projection.toScreenLocation(MLatLng(u.pos.lat, u.pos.lng)) } ?: run { userScreen = null }
    }

    LaunchedEffect(Unit) {
        mapView.getMapAsync { m ->
            map = m
            m.uiSettings.isLogoEnabled = false; m.uiSettings.isAttributionEnabled = true; m.uiSettings.isCompassEnabled = false
            m.uiSettings.setAttributionMargins(24, 0, 0, 0)
            m.setMinZoomPreference(3.0); m.setMaxZoomPreference(21.0)
            val centre = if (c.meta.centerLat != null && c.meta.centerLng != null) MLatLng(c.meta.centerLat!!, c.meta.centerLng!!) else REGION_VIEWPORT
            m.cameraPosition = CameraPosition.Builder().target(centre).zoom(if (c.meta.centerLat != null) c.meta.defaultZoom else 12.0).build()
            m.addOnMapClickListener { ll ->
                val f = m.queryRenderedFeatures(m.projection.toScreenLocation(ll).let { PointF(it.x, it.y) }, "places").firstOrNull()
                val p = f?.getStringProperty("id")?.let { c.place(it) }
                if (p != null) { tap(p); true } else false
            }
            m.addOnCameraMoveListener { refreshOverlay(m) }
            m.addOnCameraIdleListener { refreshOverlay(m) }
        }
    }
    LaunchedEffect(map, bottomPad) { map?.setPadding(0, 0, 0, bottomPad); map?.let { refreshOverlay(it) } }
    LaunchedEffect(map, dark, vm.osm) {
        val m = map ?: return@LaunchedEffect
        styleReady = false
        m.setStyle(Style.Builder().fromJson(styleJson(dark, vm.osm))) { styleReady = true; refreshOverlay(m) }
    }
    // Fit the surveyed boundary once the style is ready.
    LaunchedEffect(styleReady) {
        val m = map ?: return@LaunchedEffect; if (!styleReady) return@LaunchedEffect
        c.polygon?.let { poly ->
            val b = LatLngBounds.Builder(); poly.ring.forEach { b.include(MLatLng(it.lat, it.lng)) }
            runCatching { m.moveCamera(CameraUpdateFactory.newLatLngBounds(b.build(), 80)) }
        }
        m.getStyle { st ->
            st.getSourceAs<GeoJsonSource>("boundary")?.setGeoJson(fc(if (c.boundary.size >= 3) listOf(feature(ring(c.boundary + listOf(c.boundary.first())))) else emptyList()))
            st.getSourceAs<GeoJsonSource>("footprints")?.setGeoJson(fc(c.buildings.filter { it.footprint.size >= 4 }.map { feature(ring(it.footprint), mapOf("id" to it.id)) }))
        }
    }
    // paths / places / route (floor-aware)
    LaunchedEffect(styleReady, vm.focusBuilding, vm.floor, vm.selected, vm.navRoute, vm.routes, vm.routeIdx, vm.screen) {
        val m = map ?: return@LaunchedEffect; if (!styleReady) return@LaunchedEffect
        m.getStyle { st ->
            val g = c.graph
            val fb = vm.focusBuilding
            fun visible(n: Node) = n.building == null || (n.building == fb && n.floor == vm.floor)
            st.getSourceAs<GeoJsonSource>("paths")?.setGeoJson(fc(g.edges.filter { visible(g.nodes.getValue(it.from)) && visible(g.nodes.getValue(it.to)) && it.type != EdgeType.STAIRS && it.type != EdgeType.LIFT }
                .map { feature(line(listOf(g.latLng(it.from), g.latLng(it.to)))) }))
            st.getSourceAs<GeoJsonSource>("places")?.setGeoJson(fc(c.places.filter { p -> visible(g.nodes.getValue(p.nodeId)) }.map {
                val n = g.nodes.getValue(it.nodeId)
                feature(point(n.lat, n.lng), mapOf("id" to it.id, "color" to categoryColor(it.category), "sel" to if (vm.selected?.id == it.id) 1 else 0))
            }))
            val active = vm.navRoute ?: vm.routes.getOrNull(vm.routeIdx)
            val feats = mutableListOf<JSONObject>()
            fun addRoute(r: Route, alt: Int) {
                var cur = mutableListOf<LatLng>()
                r.nodeIds.forEach { id ->
                    val n = g.nodes.getValue(id)
                    if (visible(n)) cur += LatLng(n.lat, n.lng) else { if (cur.size > 1) feats += feature(line(cur), mapOf("alt" to alt)); cur = mutableListOf() }
                }
                if (cur.size > 1) feats += feature(line(cur), mapOf("alt" to alt))
            }
            if (vm.navRoute == null) vm.routes.forEachIndexed { i, r -> if (i != vm.routeIdx) addRoute(r, 1) }
            active?.let { addRoute(it, 0) }
            st.getSourceAs<GeoJsonSource>("route")?.setGeoJson(fc(feats))
        }
    }
    // user position + accuracy ring
    LaunchedEffect(styleReady, vm.user) {
        val m = map ?: return@LaunchedEffect; if (!styleReady) return@LaunchedEffect
        m.getStyle { st ->
            val u = vm.user
            val color = when (u?.source) { PosSource.QR -> "#2F7D5B"; PosSource.MANUAL -> "#D98A1F"; else -> "#1A73E8" }
            st.getSourceAs<GeoJsonSource>("user")?.setGeoJson(fc(if (u == null) emptyList() else listOf(feature(point(u.pos.lat, u.pos.lng), mapOf("color" to color)))))
            val metersPerPx = 156543.03 * Math.cos(Math.toRadians(u?.pos?.lat ?: 11.0)) / Math.pow(2.0, m.cameraPosition.zoom)
            st.getSourceAs<GeoJsonSource>("accuracy")?.setGeoJson(fc(if (u == null || u.source != PosSource.GPS) emptyList() else listOf(feature(point(u.pos.lat, u.pos.lng), mapOf("r" to (u.accuracy / metersPerPx).coerceIn(5.0, 140.0))))))
            if (vm.followUser && u != null) {
                val b = vm.heading?.toDouble() ?: m.cameraPosition.bearing
                m.easeCamera(CameraUpdateFactory.newCameraPosition(CameraPosition.Builder().target(MLatLng(u.pos.lat, u.pos.lng)).zoom(maxOf(m.cameraPosition.zoom, 18.5)).bearing(b).tilt(35.0).build()), 700)
            }
            refreshOverlay(m)
        }
    }
    LaunchedEffect(recenter) {
        val m = map ?: return@LaunchedEffect; if (recenter == 0) return@LaunchedEffect
        val u = vm.user
        if (u != null) m.animateCamera(CameraUpdateFactory.newLatLngZoom(MLatLng(u.pos.lat, u.pos.lng), 18.5))
        else c.polygon?.let { poly ->
            val b = LatLngBounds.Builder(); poly.ring.forEach { b.include(MLatLng(it.lat, it.lng)) }
            runCatching { m.animateCamera(CameraUpdateFactory.newLatLngBounds(b.build(), 80)) }
        }
    }
    LaunchedEffect(map, vm.selected, vm.routes, vm.routeIdx, vm.screen) {
        val m = map ?: return@LaunchedEffect
        val r = vm.routes.getOrNull(vm.routeIdx)
        if (vm.screen == Screen.ROUTES && r != null) {
            val b = LatLngBounds.Builder(); r.nodeIds.forEach { id -> c.graph.latLng(id).let { b.include(MLatLng(it.lat, it.lng)) } }
            runCatching { m.animateCamera(CameraUpdateFactory.newLatLngBounds(b.build(), 100)) }
        } else if (vm.screen == Screen.DETAILS) vm.selected?.let { p -> c.graph.latLng(p.nodeId).let { m.animateCamera(CameraUpdateFactory.newLatLngZoom(MLatLng(it.lat, it.lng), 18.5)) } }
    }
    LaunchedEffect(map, vm.followUser) {
        if (!vm.followUser) map?.let { m -> m.easeCamera(CameraUpdateFactory.newCameraPosition(CameraPosition.Builder(m.cameraPosition).tilt(0.0).bearing(0.0).build()), 400) }
    }

    Box(modifier.fillMaxSize()) {
        AndroidView(factory = { mapView }, modifier = Modifier.fillMaxSize())
        // Building labels (offline: drawn here rather than from map glyph files)
        labels.forEach { l ->
            Surface(
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f), shape = RoundedCornerShape(8.dp),
                modifier = Modifier.offset { IntOffset((l.x - 60.dp.toPx()).toInt(), (l.y - 12.dp.toPx()).toInt()) },
            ) { Text(l.text, Modifier.padding(horizontal = 8.dp, vertical = 3.dp), style = MaterialTheme.typography.labelSmall, maxLines = 1) }
        }
        // Heading cone drawn from the device compass (supporting information only; position is from GPS).
        val us = userScreen; val h = vm.heading
        if (us != null && h != null && vm.user?.source == PosSource.GPS) {
            Canvas(Modifier.fillMaxSize()) {
                rotate((h - bearing).toFloat(), Offset(us.x, us.y)) {
                    val p = Path().apply {
                        moveTo(us.x, us.y - 14.dp.toPx()); lineTo(us.x - 20.dp.toPx(), us.y - 52.dp.toPx()); lineTo(us.x + 20.dp.toPx(), us.y - 52.dp.toPx()); close()
                    }
                    drawPath(p, Color(0x551A73E8))
                }
            }
        }
    }
}
