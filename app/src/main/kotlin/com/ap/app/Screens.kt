package com.ap.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.ap.core.*
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import java.util.concurrent.Executors

private const val OFFICIAL_TOUR = "https://campustour.sece.ac.in/"

/** Tab pages sit above the map and leave room for the bottom bar. */
@Composable
private fun TabPage(title: String, content: @Composable ColumnScope.() -> Unit) {
    ScreenScaffold(title, null, bottomInset = false) {
        content()
        Spacer(Modifier.height(88.dp).navigationBarsPadding())
    }
}

// ------------------------------------------------------------------ Saved

@Composable
internal fun SavedPage(vm: AppViewModel) = TabPage("Saved") {
    val favs = vm.favorites.mapNotNull { vm.campus.place(it) }
    val rec = vm.recentPlaces.mapNotNull { vm.campus.place(it) }
    SectionTitle("Favourites")
    if (favs.isEmpty()) EmptyState(Icons.Default.StarBorder, "Nothing saved yet", "Tap the star on any place to keep it here for quick access.")
    favs.forEach { PlaceRow(it, vm) { vm.open(it) } }
    Row(Modifier.fillMaxWidth().padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { SectionTitle("Recent destinations") }
        if (rec.isNotEmpty()) TextButton({ vm.clearRecents() }) { Text("Clear") }
    }
    if (rec.isEmpty()) Text("Places you open will appear here.", Modifier.padding(horizontal = 20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
    rec.forEach { PlaceRow(it, vm) { vm.open(it) } }
}

// ------------------------------------------------------------------ 360 tour

@Composable
internal fun TourPage(vm: AppViewModel, a: Actions) = TabPage("Campus tour") {
    val scenes = vm.campus.tour.filter { it.verified }
    Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (scenes.isEmpty()) {
            EmptyState(Icons.Default.ViewInAr, "Offline 360° scenes are not installed yet",
                "Scenes are only added once they are linked to verified campus locations. Nothing is guessed or mocked.")
        } else scenes.forEach { s ->
            NavRow(s.title, s.building?.let { vm.campus.building(it)?.name }, Icons.Default.Panorama) { vm.viewedScene = s; vm.screen = Screen.TOUR_VIEW }
        }
        HorizontalDivider()
        Text("Official online tour", style = MaterialTheme.typography.titleMedium)
        Text("The college's own 360° tour opens in your browser and needs an internet connection.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FilledTonalButton({ a.openUrl(OFFICIAL_TOUR) }, Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(16.dp)) {
            Icon(Icons.Default.OpenInNew, null); Spacer(Modifier.width(8.dp)); Text("Open campustour.sece.ac.in")
        }
    }
}

@Composable
internal fun TourViewer(vm: AppViewModel) {
    val s = vm.viewedScene ?: run { vm.screen = Screen.HOME; return }
    ScreenScaffold(s.title, { vm.screen = Screen.HOME; vm.tab = Tab.TOUR }) {
        Text("Drag sideways to look around. This is a flat panorama image, not a live 3D view.", Modifier.padding(horizontal = 20.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
        PanoramaPan(s.asset, Modifier.fillMaxWidth().height(320.dp))
        s.nodeId?.let { id ->
            vm.campus.places.firstOrNull { it.nodeId == id }?.let { p ->
                Button({ vm.open(p) }, Modifier.padding(20.dp).fillMaxWidth().height(52.dp), shape = RoundedCornerShape(16.dp)) { Icon(Icons.Default.Directions, null); Spacer(Modifier.width(8.dp)); Text("Go to ${p.name}") }
            }
        }
    }
}

// ------------------------------------------------------------------ Settings

@Composable
internal fun SettingsPage(vm: AppViewModel, a: Actions) = TabPage("Settings") {
    SectionTitle("Location")
    NavRow("GPS & permissions", gpsPresentation(vm).first, Icons.Default.GpsFixed) { vm.screen = Screen.GPS_STATUS }
    SwitchRow("Campus welcome notification", "Notify me when I arrive at campus. Needs 'Allow all the time' location and notifications.", vm.welcomeEnabled) { vm.updateWelcome(it) }
    SectionTitle("Navigation")
    SwitchRow("Step-free routes only", "Use only paths verified as step-free", vm.accessible) { vm.updateAccessible(it) }
    SwitchRow("Voice guidance", if (vm.voice.available) "Spoken turn-by-turn instructions" else "No speech engine found on this phone", !vm.muted, vm.voice.available) { vm.updateMuted(!it) }
    NavRow("Accessibility", "What 'accessible' means in AccessPath", Icons.Default.Accessible) { vm.screen = Screen.ACCESSIBILITY }
    SectionTitle("Display")
    Row(Modifier.padding(horizontal = 20.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("Auto", "Light", "Dark").forEachIndexed { i, l -> FilterChip(vm.theme == i, { vm.updateTheme(i) }, label = { Text(l) }) }
    }
    SwitchRow("Large text", "Increase text size across the app", vm.largeText) { vm.updateLarge(it) }
    SwitchRow("OpenStreetMap background", "Needs internet. Off gives the fully offline campus map.", vm.osm) { vm.updateOsm(it) }
    SectionTitle("More")
    NavRow("Campus survey tool", "Record real GPS points to build verified campus data", Icons.Default.Straighten) { vm.screen = Screen.SURVEY }
    NavRow("About AccessPath", "Version ${BuildConfig.VERSION_NAME}", Icons.Default.Info) { vm.screen = Screen.ABOUT }
}

// ------------------------------------------------------------------ GPS status

@Composable
private fun StatusRow(label: String, value: String, ok: Boolean?) {
    val x = LocalApExtra.current
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(when (ok) { true -> x.good; false -> x.bad; null -> MaterialTheme.colorScheme.outline }))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.titleSmall)
            Text(value, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun GpsStatusScreen(vm: AppViewModel, a: Actions) {
    val (headline, color, icon) = gpsPresentation(vm)
    val f = vm.fix
    val age = f?.let { ((SystemClock.elapsedRealtime() - it.elapsedMs) / 1000).coerceAtLeast(0) }
    ScreenScaffold("GPS status", { vm.screen = Screen.HOME }) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
            Surface(shape = RoundedCornerShape(20.dp), color = color.copy(alpha = 0.14f), modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(icon, null, tint = color, modifier = Modifier.size(32.dp)); Spacer(Modifier.width(14.dp))
                    Text(headline, style = MaterialTheme.typography.titleLarge)
                }
            }
        }
        StatusRow("Precise location permission", if (vm.hasFine) "Granted" else if (vm.coarseOnly) "Only approximate location is allowed" else "Not granted", vm.hasFine)
        StatusRow("Phone location switch", if (vm.locationServiceOn) "On" else "Off", vm.locationServiceOn)
        StatusRow("Latest fix", if (f == null) "None received yet" else "±${f.accuracy.toInt()} m, ${age}s ago, ${f.provider}", f != null && vm.gpsState == GpsState.GOOD)
        StatusRow("Movement", when (vm.motion) { Motion.MOVING -> "Moving"; Motion.STATIONARY -> "Stationary"; Motion.UNKNOWN -> "Unknown" }, null)
        StatusRow("Campus boundary", when {
            vm.campus.polygon == null -> "Not surveyed yet, so arrival detection is unavailable"
            else -> when (vm.campusState) { CampusState.INSIDE -> "You are inside the campus"; CampusState.OUTSIDE -> "You are outside the campus"; CampusState.UNKNOWN -> "Not determined yet" }
        }, if (vm.campus.polygon == null) false else null)
        StatusRow("Background location ('Allow all the time')", if (vm.hasBackground) "Granted. Arrival alerts can work with the app closed" else "Not granted. Arrival alerts only work while AccessPath is open", vm.hasBackground)
        StatusRow("Notifications", if (vm.notificationsOk) "Allowed" else "Blocked", vm.notificationsOk)
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (!vm.hasFine) Button({ if (vm.coarseOnly) a.openAppSettings() else a.requestLocation() }, Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(16.dp)) { Text(if (vm.coarseOnly) "Allow precise location in Settings" else "Allow location") }
            if (!vm.locationServiceOn) Button({ a.openLocationSettings() }, Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(16.dp)) { Text("Turn on location") }
            if (vm.hasFine && !vm.hasBackground) OutlinedButton({ a.requestBackground() }, Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(16.dp)) { Text("Allow arrival alerts (all the time)") }
            if (!vm.notificationsOk) OutlinedButton({ a.requestNotifications() }, Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(16.dp)) { Text("Allow notifications") }
            OutlinedButton({ a.openAppSettings() }, Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(16.dp)) { Text("Open app settings") }
            Text("GPS works best outdoors with a clear view of the sky. It cannot locate you inside buildings. AccessPath never shows a made-up position.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// ------------------------------------------------------------------ Accessibility

@Composable
internal fun AccessibilityScreen(vm: AppViewModel) = ScreenScaffold("Accessibility", { vm.screen = Screen.HOME; vm.tab = Tab.SETTINGS }) {
    val g = vm.campus.graph
    val total = g.edges.size
    val ok = g.edges.count { it.accessible }
    val lifts = g.edges.count { it.type == EdgeType.LIFT && it.accessible }
    SwitchRow("Step-free routes only", "Routes avoid stairs and any path not verified step-free", vm.accessible) { vm.updateAccessible(it) }
    SwitchRow("Large text", null, vm.largeText) { vm.updateLarge(it) }
    SwitchRow("Voice guidance", "Instructions are also readable on screen", !vm.muted, vm.voice.available) { vm.updateMuted(!it) }
    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("What we know", style = MaterialTheme.typography.titleMedium)
        if (total == 0) Text("No campus paths have been surveyed yet, so there is no accessibility information. AccessPath will not claim any route is step-free until it is verified on site.", style = MaterialTheme.typography.bodyMedium)
        else {
            Text("$ok of $total mapped path segments are marked step-free, including $lifts lift connection${if (lifts == 1) "" else "s"}.", style = MaterialTheme.typography.bodyMedium)
            Text("A segment is only marked step-free when it was checked on site. Anything unchecked is treated as not accessible.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// ------------------------------------------------------------------ Building / floors

@Composable
internal fun BuildingScreen(vm: AppViewModel, a: Actions) {
    val b = vm.viewedBuilding ?: run { vm.screen = Screen.HOME; return }
    var floor by remember(b.id) { mutableIntStateOf(b.floors.minOrNull() ?: 0) }
    val photos = vm.campus.media.filter { it.verified && vm.campus.graph.nodes[it.nodeId]?.building == b.id }
    ScreenScaffold(b.name, { vm.screen = Screen.HOME }) {
        if (b.description.isNotBlank()) Text(b.description, Modifier.padding(horizontal = 20.dp, vertical = 4.dp), style = MaterialTheme.typography.bodyMedium)
        photos.firstOrNull { it.kind == MediaKind.ENTRANCE }?.let { CampusPhoto(it, Modifier.padding(20.dp).fillMaxWidth(), 170.dp) }
        SectionTitle("Floors")
        LazyRow(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(b.floors.sortedDescending()) { f -> FilterChip(floor == f, { floor = f }, label = { Text(floorLabel(f)) }) }
        }
        val here = vm.campus.places.filter { it.building == b.id && it.floor == floor }
        if (here.isEmpty()) Text("No rooms recorded on this floor yet.", Modifier.padding(20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        here.forEach { PlaceRow(it, vm) { vm.open(it) } }
        OutlinedButton({ vm.focusBuilding = b.id; vm.floor = floor; vm.screen = Screen.HOME; vm.tab = Tab.EXPLORE }, Modifier.padding(20.dp).fillMaxWidth().height(52.dp), shape = RoundedCornerShape(16.dp)) {
            Icon(Icons.Default.Map, null); Spacer(Modifier.width(8.dp)); Text("Show ${floorLabel(floor)} on map")
        }
        b.tourUrl?.let { u -> TextButton({ a.openUrl(u) }, Modifier.padding(horizontal = 12.dp)) { Text("Open online tour (needs internet)") } }
    }
}

// ------------------------------------------------------------------ About

@Composable
internal fun AboutScreen(vm: AppViewModel, a: Actions) = ScreenScaffold("About AccessPath", { vm.screen = Screen.HOME; vm.tab = Tab.SETTINGS }) {
    val m = vm.campus.meta
    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("AccessPath", style = MaterialTheme.typography.headlineLarge)
        Text("Version ${BuildConfig.VERSION_NAME}", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("Offline-first campus navigation with real GPS outdoors, QR-assisted positioning indoors and step-free routing.")
        HorizontalDivider()
        Text("Campus data", style = MaterialTheme.typography.titleMedium)
        Text("${m.name}\nStatus: ${m.status}   Dataset: ${m.version}")
        if (m.note.isNotBlank()) Text(m.note, style = MaterialTheme.typography.bodySmall)
        if (m.status != DataStatus.VERIFIED) Banner("This dataset is not verified. Treat routes as unconfirmed.", Icons.Default.Warning, LocalApExtra.current.warn)
        if (vm.dataProblems.isNotEmpty()) Text("Data problems: ${vm.dataProblems.size}", color = MaterialTheme.colorScheme.error)
        Text("GPS cannot identify rooms. Indoor position comes from QR codes or your own confirmation.", style = MaterialTheme.typography.bodySmall)
        HorizontalDivider()
        Text("Map data © OpenStreetMap contributors when the background is on. Rendering by MapLibre. Typeface: Plus Jakarta Sans (SIL OFL).", style = MaterialTheme.typography.bodySmall)
        TextButton({ a.openUrl(OFFICIAL_TOUR) }) { Text("Open the official SECE 360° campus tour") }
        TextButton({ a.openUrl("https://github.com/shabhika110107/AP/issues/new") }) { Text("Report an issue or wrong route") }
    }
}

// ------------------------------------------------------------------ Survey (staff)

@Composable
internal fun SurveyScreen(vm: AppViewModel, a: Actions) {
    val types = listOf("BOUNDARY", "ENTRANCE", "JUNCTION", "BUILDING_CORNER", "DOOR", "STAIRS", "LIFT", "ROOM", "OTHER")
    var type by remember { mutableStateOf(types[0]) }
    var name by remember { mutableStateOf("") }
    val busy = vm.surveyCollecting != null
    val ready = vm.gpsState == GpsState.GOOD
    ScreenScaffold("Campus survey tool", { vm.screen = Screen.HOME; vm.tab = Tab.SETTINGS }) {
        Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Stand on the exact spot outdoors with a good GPS fix. AccessPath averages ${AppViewModel.SURVEY_SAMPLES} real fixes (each within ±20 m) and records the result. Nothing is simulated.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { items(types) { t -> FilterChip(type == t, { type = t }, label = { Text(t.lowercase().replace('_', ' ')) }) } }
            OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Name (e.g. Main gate, corner 1)") })
            if (busy) {
                LinearProgressIndicator(progress = { vm.surveyProgress / AppViewModel.SURVEY_SAMPLES.toFloat() }, Modifier.fillMaxWidth())
                Text("Collecting ${vm.surveyProgress}/${AppViewModel.SURVEY_SAMPLES} fixes. Stay still.")
                OutlinedButton({ vm.cancelSurveyCapture() }) { Text("Cancel") }
            } else {
                Button({ vm.startSurveyCapture(type, name.ifBlank { type.lowercase() }) }, Modifier.fillMaxWidth().height(52.dp), enabled = ready, shape = RoundedCornerShape(16.dp)) { Text(if (ready) "Record this point" else "Waiting for a good GPS fix (±20 m)") }
            }
            HorizontalDivider()
            Text("Recorded points (${vm.surveyPoints.size})", style = MaterialTheme.typography.titleMedium)
        }
        vm.surveyPoints.forEach { p ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("${p.type.lowercase().replace('_', ' ')} · ${p.name}", style = MaterialTheme.typography.titleSmall)
                    Text("%.6f, %.6f  ±%.0f m".format(p.lat, p.lng, p.accuracy), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton({ vm.deleteSurveyPoint(p) }) { Icon(Icons.Default.Delete, "Delete point") }
            }
        }
        Row(Modifier.padding(20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button({ a.share("AccessPath survey", vm.surveyExport()) }, enabled = vm.surveyPoints.isNotEmpty(), shape = RoundedCornerShape(16.dp)) { Icon(Icons.Default.Share, null); Spacer(Modifier.width(6.dp)); Text("Export") }
            OutlinedButton({ vm.clearSurvey() }, enabled = vm.surveyPoints.isNotEmpty(), shape = RoundedCornerShape(16.dp)) { Text("Clear all") }
        }
    }
}

// ------------------------------------------------------------------ Onboarding + permissions

@Composable
internal fun Onboarding(vm: AppViewModel, a: Actions) {
    var page by remember { mutableIntStateOf(0) }
    val pages: List<Triple<ImageVector, String, String>> = listOf(
        Triple(Icons.Default.Explore, "Find your way", "Search any building, lab, room or facility and get walking directions across campus."),
        Triple(Icons.Default.QrCodeScanner, "Indoors too", "GPS can't see inside buildings. Scan QR codes at entrances and stairs to place yourself, then follow floor-by-floor guidance."),
        Triple(Icons.Default.Accessible, "Honest accessibility", "Step-free routes use only paths that were verified on site. If we don't know, we say so."),
        Triple(Icons.Default.LocationOn, "Your location, your phone", "AccessPath uses your phone's real GPS. Your location is never uploaded."),
    )
    val last = page == pages.lastIndex
    val view = androidx.compose.ui.platform.LocalView.current
    DisposableEffect(Unit) {
        val w = (view.context as? android.app.Activity)?.window
        val c = w?.let { androidx.core.view.WindowCompat.getInsetsController(it, view) }
        val prev = c?.isAppearanceLightStatusBars
        c?.isAppearanceLightStatusBars = false
        onDispose { if (prev != null) c.isAppearanceLightStatusBars = prev }
    }
    Surface(Modifier.fillMaxSize(), color = ApColors.NavyDeep) {
        Column(Modifier.statusBarsPadding().navigationBarsPadding().padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.weight(1f))
            val (ic, t, d) = pages[page]
            Box(Modifier.size(128.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.10f)), contentAlignment = Alignment.Center) {
                Icon(ic, null, Modifier.size(64.dp), tint = ApColors.Gold)
            }
            Spacer(Modifier.height(36.dp))
            Text(t, style = MaterialTheme.typography.headlineLarge, color = Color.White, textAlign = TextAlign.Center)
            Spacer(Modifier.height(12.dp))
            Text(d, style = MaterialTheme.typography.bodyLarge, color = Color(0xFFD5DEEC), textAlign = TextAlign.Center)
            Spacer(Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pages.indices.forEach { Box(Modifier.size(if (it == page) 24.dp else 8.dp, 8.dp).clip(CircleShape).background(if (it == page) ApColors.Gold else Color.White.copy(alpha = 0.25f))) }
            }
            Spacer(Modifier.height(24.dp))
            fun finish() { vm.prefs.onboarded = true; vm.onboarding = false }
            Button(
                { if (last) { a.requestLocation(); finish() } else page++ },
                Modifier.fillMaxWidth().height(56.dp), shape = RoundedCornerShape(18.dp),
                colors = ButtonDefaults.buttonColors(containerColor = ApColors.Gold, contentColor = Color(0xFF2B1D00)),
            ) { Text(if (last) "Allow location" else "Next", style = MaterialTheme.typography.titleMedium) }
            if (last) TextButton({ finish() }) { Text("Not now", color = Color.White) } else TextButton({ finish() }) { Text("Skip", color = Color.White) }
        }
    }
}

// ------------------------------------------------------------------ QR scan

/** Camera QR scanner (ML Kit bundled model; works offline) with a manual-entry fallback. */
@Composable
internal fun ScanScreen(vm: AppViewModel) {
    val ctx = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current
    var granted by remember { mutableStateOf(ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    var manual by remember { mutableStateOf("") }
    val done = remember { java.util.concurrent.atomic.AtomicBoolean(false) }
    fun close() { vm.screen = if (vm.navRoute != null) Screen.NAV else Screen.HOME }
    fun handle(code: String) { if (vm.onQr(code)) close() }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.statusBarsPadding().navigationBarsPadding().imePadding()) {
            Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton({ close() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                Text("Scan AccessPath QR", style = MaterialTheme.typography.headlineSmall)
            }
            if (!granted) {
                Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Default.CameraAlt, null, Modifier.size(48.dp))
                    Text("Camera access is needed to scan QR codes. You can also type the code printed under the QR.", Modifier.padding(vertical = 12.dp), textAlign = TextAlign.Center)
                    Button({ launcher.launch(Manifest.permission.CAMERA) }) { Text("Allow camera") }
                }
            } else {
                val executor = remember { Executors.newSingleThreadExecutor() }
                val scanner = remember { BarcodeScanning.getClient(BarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build()) }
                DisposableEffect(Unit) { onDispose { scanner.close(); executor.shutdown() } }
                AndroidView(
                    factory = { c ->
                        val pv = PreviewView(c)
                        val fut = ProcessCameraProvider.getInstance(c)
                        fut.addListener({
                            val provider = fut.get()
                            val preview = Preview.Builder().build().also { it.setSurfaceProvider(pv.surfaceProvider) }
                            val analysis = ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
                            analysis.setAnalyzer(executor) { proxy ->
                                val img = proxy.image
                                if (img == null || done.get()) { proxy.close(); return@setAnalyzer }
                                scanner.process(InputImage.fromMediaImage(img, proxy.imageInfo.rotationDegrees))
                                    .addOnSuccessListener { codes ->
                                        val v = codes.firstNotNullOfOrNull { it.rawValue }
                                        if (v != null && done.compareAndSet(false, true)) pv.post { handle(v); done.set(false) }
                                    }
                                    .addOnCompleteListener { proxy.close() }
                            }
                            provider.unbindAll()
                            provider.bindToLifecycle(lifecycle, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
                        }, ContextCompat.getMainExecutor(c))
                        pv
                    },
                    modifier = Modifier.fillMaxWidth().height(340.dp),
                )
            }
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Or enter the code printed on the sign", style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(manual, { manual = it }, Modifier.weight(1f), singleLine = true, label = { Text("Code") })
                    Button({ handle(manual) }, enabled = manual.isNotBlank()) { Text("Use") }
                }
            }
        }
    }
}
