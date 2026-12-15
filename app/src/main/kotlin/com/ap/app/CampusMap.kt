package com.ap.app

import android.graphics.PointF
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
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
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.android.geometry.LatLng as MLatLng

private fun styleJson(dark: Boolean, osm: Boolean): String {
    val bg = if (dark) "#14181F" else "#EDF0EA"
    val fill = if (dark) "#2C3A52" else "#C7D3E8"
    val line = if (dark) "#5B6577" else "#FFFFFF"
    val casing = if (dark) "#3A4252" else "#B8BFC9"
    val empty = """{"type":"geojson","data":{"type":"FeatureCollection","features":[]}}"""
    return """{"version":8,"name":"ap",
"sources":{"osm":{"type":"raster","tiles":["https://tile.openstreetmap.org/{z}/{x}/{y}.png"],"tileSize":256,"maxzoom":19,"attribution":"© OpenStreetMap contributors"},
"footprints":$empty,"paths":$empty,"route":$empty,"routeDone":$empty,"places":$empty,"user":$empty,"accuracy":$empty},
"layers":[
{"id":"bg","type":"background","paint":{"background-color":"$bg"}},
{"id":"osm","type":"raster","source":"osm","layout":{"visibility":"${if (osm) "visible" else "none"}"},"paint":{"raster-opacity":${if (dark) 0.35 else 0.85},"raster-brightness-max":${if (dark) 0.5 else 1.0}}},
{"id":"fp-fill","type":"fill","source":"footprints","paint":{"fill-color":"$fill","fill-opacity":0.85}},
{"id":"fp-line","type":"line","source":"footprints","paint":{"line-color":"#6B84B3","line-width":1.5}},
{"id":"paths-casing","type":"line","source":"paths","layout":{"line-cap":"round","line-join":"round"},"paint":{"line-color":"$casing","line-width":["interpolate",["linear"],["zoom"],15,3,20,10]}},
{"id":"paths","type":"line","source":"paths","layout":{"line-cap":"round","line-join":"round"},"paint":{"line-color":"$line","line-width":["interpolate",["linear"],["zoom"],15,1.5,20,6]}},
{"id":"route-casing","type":"line","source":"route","layout":{"line-cap":"round","line-join":"round"},"paint":{"line-color":"#0842A0","line-width":["interpolate",["linear"],["zoom"],15,7,20,16]}},
{"id":"route","type":"line","source":"route","layout":{"line-cap":"round","line-join":"round"},"paint":{"line-color":["case",["==",["get","alt"],1],"#8AB4F8","#1A73E8"],"line-width":["interpolate",["linear"],["zoom"],15,4,20,11]}},
{"id":"accuracy","type":"circle","source":"accuracy","paint":{"circle-radius":["get","r"],"circle-color":"#1A73E8","circle-opacity":0.15,"circle-pitch-alignment":"map"}},
{"id":"places","type":"circle","source":"places","paint":{"circle-radius":["case",["==",["get","sel"],1],11,7],"circle-color":["get","color"],"circle-stroke-color":"#FFFFFF","circle-stroke-width":2}},
{"id":"user-halo","type":"circle","source":"user","paint":{"circle-radius":13,"circle-color":"#FFFFFF","circle-opacity":0.95}},
{"id":"user","type":"circle","source":"user","paint":{"circle-radius":8,"circle-color":["get","color"]}}
]}"""
}

private fun fc(features: List<JSONObject>) = JSONObject().put("type", "FeatureCollection").put("features", JSONArray(features)).toString()
private fun feature(geom: JSONObject, props: Map<String, Any> = emptyMap()) =
    JSONObject().put("type", "Feature").put("geometry", geom).put("properties", JSONObject(props))
private fun point(lat: Double, lng: Double) = JSONObject().put("type", "Point").put("coordinates", JSONArray(listOf(lng, lat)))
private fun line(pts: List<LatLng>) = JSONObject().put("type", "LineString").put("coordinates", JSONArray(pts.map { JSONArray(listOf(it.lng, it.lat)) }))

private fun categoryColor(c: Category) = when (c) {
    Category.BUILDING, Category.DEPARTMENT -> "#5F6368"; Category.FOOD -> "#E8710A"; Category.LIBRARY -> "#7B1FA2"
    Category.PARKING -> "#1967D2"; Category.EMERGENCY -> "#D93025"; Category.WASHROOM -> "#00796B"
    Category.HOSTEL -> "#8D6E63"; Category.SPORTS -> "#188038"; Category.ENTRANCE -> "#202124"; else -> "#5F6368"
}

fun legend(): List<Pair<String, String>> = listOf(
    "Building / department" to "#5F6368", "Food" to "#E8710A", "Library" to "#7B1FA2", "Parking" to "#1967D2",
    "Emergency" to "#D93025", "Washroom" to "#00796B", "Sports" to "#188038", "Entrance" to "#202124",
)

@Composable
fun CampusMap(vm: AppViewModel, dark: Boolean, modifier: Modifier = Modifier, recenter: Int, onPlaceTap: (Place) -> Unit) {
    val ctx = LocalContext.current
    val mapView = remember { MapView(ctx) }
    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    var styleReady by remember { mutableStateOf(false) }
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
    LaunchedEffect(Unit) {
        mapView.getMapAsync { m ->
            map = m
            m.uiSettings.isLogoEnabled = false; m.uiSettings.isAttributionEnabled = true; m.uiSettings.isCompassEnabled = true
            m.setMinZoomPreference(14.0); m.setMaxZoomPreference(21.0)
            m.cameraPosition = CameraPosition.Builder().target(MLatLng(c.meta.centerLat, c.meta.centerLng)).zoom(c.meta.defaultZoom).build()
            m.addOnMapClickListener { ll ->
                val f = m.queryRenderedFeatures(m.projection.toScreenLocation(ll).let { PointF(it.x, it.y) }, "places").firstOrNull()
                val id = f?.getStringProperty("id")
                val p = id?.let { c.place(it) }
                if (p != null) { tap(p); true } else false
            }
        }
    }
    LaunchedEffect(map, dark, vm.osm) {
        val m = map ?: return@LaunchedEffect
        styleReady = false
        m.setStyle(Style.Builder().fromJson(styleJson(dark, vm.osm))) { styleReady = true }
    }
    // static + floor-dependent layers
    LaunchedEffect(styleReady, vm.focusBuilding, vm.floor, vm.selected, vm.navRoute, vm.routes, vm.routeIdx, vm.screen) {
        val m = map ?: return@LaunchedEffect; if (!styleReady) return@LaunchedEffect
        m.getStyle { st ->
            val g = c.graph
            val fb = vm.focusBuilding
            fun visible(n: Node) = n.building == null || (n.building == fb && n.floor == vm.floor)
            st.getSourceAs<GeoJsonSource>("footprints")?.setGeoJson(fc(c.buildings.filter { it.footprint.size >= 4 }.map {
                feature(JSONObject().put("type", "Polygon").put("coordinates", JSONArray().put(JSONArray(it.footprint.map { p -> JSONArray(p) }))), mapOf("id" to it.id))
            }))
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
                r.nodeIds.forEachIndexed { i, id ->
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
    // user position
    LaunchedEffect(styleReady, vm.user) {
        val m = map ?: return@LaunchedEffect; if (!styleReady) return@LaunchedEffect
        m.getStyle { st ->
            val u = vm.user
            val color = when (u?.source) { PosSource.QR -> "#188038"; PosSource.MANUAL -> "#E8710A"; else -> "#1A73E8" }
            st.getSourceAs<GeoJsonSource>("user")?.setGeoJson(fc(if (u == null) emptyList() else listOf(feature(point(u.pos.lat, u.pos.lng), mapOf("color" to color)))))
            val metersPerPx = 156543.03 * Math.cos(Math.toRadians(u?.pos?.lat ?: 11.0)) / Math.pow(2.0, m.cameraPosition.zoom)
            st.getSourceAs<GeoJsonSource>("accuracy")?.setGeoJson(fc(if (u == null || u.source != PosSource.GPS) emptyList() else listOf(feature(point(u.pos.lat, u.pos.lng), mapOf("r" to (u.accuracy / metersPerPx).coerceIn(4.0, 120.0))))))
            if (vm.followUser && u != null) {
                val b = vm.heading?.toDouble() ?: m.cameraPosition.bearing
                m.easeCamera(CameraUpdateFactory.newCameraPosition(CameraPosition.Builder().target(MLatLng(u.pos.lat, u.pos.lng)).zoom(maxOf(m.cameraPosition.zoom, 18.5)).bearing(b).tilt(30.0).build()), 700)
            }
        }
    }
    // camera: focus a place / route / recenter
    LaunchedEffect(recenter) {
        val m = map ?: return@LaunchedEffect; if (recenter == 0) return@LaunchedEffect
        val u = vm.user
        if (u != null) m.animateCamera(CameraUpdateFactory.newLatLngZoom(MLatLng(u.pos.lat, u.pos.lng), 18.5))
        else m.animateCamera(CameraUpdateFactory.newLatLngZoom(MLatLng(c.meta.centerLat, c.meta.centerLng), c.meta.defaultZoom))
    }
    LaunchedEffect(map, vm.selected, vm.routes, vm.routeIdx) {
        val m = map ?: return@LaunchedEffect
        val r = vm.routes.getOrNull(vm.routeIdx)
        if (vm.screen == Screen.ROUTES && r != null) {
            val b = LatLngBounds.Builder(); r.nodeIds.forEach { id -> c.graph.latLng(id).let { b.include(MLatLng(it.lat, it.lng)) } }
            runCatching { m.animateCamera(CameraUpdateFactory.newLatLngBounds(b.build(), 120, 200, 120, 520)) }
        } else if (vm.screen == Screen.DETAILS) vm.selected?.let { p -> c.graph.latLng(p.nodeId).let { m.animateCamera(CameraUpdateFactory.newLatLngZoom(MLatLng(it.lat, it.lng), 18.5)) } }
    }
    LaunchedEffect(map, vm.followUser) { if (!vm.followUser) map?.let { m -> m.easeCamera(CameraUpdateFactory.newCameraPosition(CameraPosition.Builder(m.cameraPosition).tilt(0.0).bearing(0.0).build()), 400) } }
    AndroidView(factory = { mapView }, modifier = modifier.fillMaxSize())
}
