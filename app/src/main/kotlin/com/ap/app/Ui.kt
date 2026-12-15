package com.ap.app

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ap.core.*
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val NavBarHeight = 68.dp

@Composable
fun AppRoot(vm: AppViewModel, a: Actions) {
    val dark = isDark(vm.theme)
    var recenter by remember { mutableIntStateOf(0) }
    val snackbar = remember { SnackbarHostState() }
    val density = LocalDensity.current
    LaunchedEffect(vm.toast) { vm.toast?.let { snackbar.showSnackbar(it); vm.consumeToast() } }
    LaunchedEffect(Unit) { while (true) { delay(1000); vm.tick() } }
    BackHandler(enabled = vm.screen != Screen.HOME && !vm.onboarding) {
        when (vm.screen) {
            Screen.NAV -> vm.stopNavigation()
            Screen.ROUTES -> vm.screen = Screen.DETAILS
            Screen.DETAILS -> { vm.selected = null; vm.screen = Screen.HOME }
            Screen.ABOUT, Screen.SURVEY, Screen.GPS_STATUS, Screen.ACCESSIBILITY -> { vm.screen = Screen.HOME; vm.tab = Tab.SETTINGS }
            Screen.TOUR_VIEW -> { vm.screen = Screen.HOME; vm.tab = Tab.TOUR }
            Screen.BUILDING -> vm.screen = Screen.HOME
            Screen.SCAN -> vm.screen = if (vm.navRoute != null) Screen.NAV else Screen.HOME
            else -> vm.screen = Screen.HOME
        }
    }
    val mapPad = when (vm.screen) {
        Screen.NAV -> 300.dp; Screen.HOME -> if (vm.tab == Tab.EXPLORE) 330.dp else 0.dp
        Screen.DETAILS, Screen.ROUTES -> 340.dp; else -> 0.dp
    }
    Box(Modifier.fillMaxSize()) {
        CampusMap(vm, dark, recenter = recenter, bottomPad = with(density) { mapPad.roundToPx() }) { vm.open(it) }
        when (vm.screen) {
            Screen.HOME -> when (vm.tab) {
                Tab.EXPLORE -> ExploreOverlay(vm, a, onRecenter = { a.requestLocation(); recenter++ })
                Tab.SAVED -> SavedPage(vm)
                Tab.TOUR -> TourPage(vm, a)
                Tab.SETTINGS -> SettingsPage(vm, a)
            }
            Screen.DETAILS -> DetailsSheet(vm, a)
            Screen.ROUTES -> RoutesSheet(vm, a)
            Screen.NAV -> NavOverlay(vm, a, onRecenter = { recenter++ })
            else -> {}
        }
        AnimatedVisibility(vm.screen == Screen.SEARCH, enter = fadeIn() + slideInVertically { it / 10 }, exit = fadeOut()) { SearchScreen(vm) }
        if (vm.screen == Screen.BUILDING) BuildingScreen(vm, a)
        if (vm.screen == Screen.GPS_STATUS) GpsStatusScreen(vm, a)
        if (vm.screen == Screen.ACCESSIBILITY) AccessibilityScreen(vm)
        if (vm.screen == Screen.ABOUT) AboutScreen(vm, a)
        if (vm.screen == Screen.SURVEY) SurveyScreen(vm, a)
        if (vm.screen == Screen.TOUR_VIEW) TourViewer(vm)
        if (vm.screen == Screen.SCAN) ScanScreen(vm)
        if (vm.screen == Screen.HOME && !vm.onboarding) BottomBar(vm, Modifier.align(Alignment.BottomCenter))
        if (vm.onboarding) Onboarding(vm, a)
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = if (vm.screen == Screen.HOME) NavBarHeight else 0.dp).padding(16.dp))
    }
}

@Composable
private fun BottomBar(vm: AppViewModel, modifier: Modifier) {
    Surface(modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surface, shadowElevation = 16.dp) {
        Row(Modifier.navigationBarsPadding().height(NavBarHeight).padding(horizontal = 8.dp), horizontalArrangement = Arrangement.SpaceAround, verticalAlignment = Alignment.CenterVertically) {
            listOf(
                Triple(Tab.EXPLORE, Icons.Default.Explore, "Explore"), Triple(Tab.SAVED, Icons.Default.Bookmark, "Saved"),
                Triple(Tab.TOUR, Icons.Default.ViewInAr, "Tour"), Triple(Tab.SETTINGS, Icons.Default.Tune, "Settings"),
            ).forEach { (t, icon, label) ->
                val sel = vm.tab == t
                Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).clickable { vm.tab = t }.padding(vertical = 6.dp).semantics { contentDescription = label },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(Modifier.clip(RoundedCornerShape(50)).background(if (sel) MaterialTheme.colorScheme.primaryContainer else Color.Transparent).padding(horizontal = 20.dp, vertical = 4.dp)) {
                        Icon(icon, null, tint = if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(label, style = MaterialTheme.typography.labelMedium, color = if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

// ------------------------------------------------------------------ GPS status presentation

@Composable
internal fun gpsPresentation(vm: AppViewModel): Triple<String, Color, ImageVector> {
    val x = LocalApExtra.current
    val acc = vm.fix?.accuracy?.toInt()
    return when {
        vm.user?.source == PosSource.QR -> Triple("Position from QR code", x.good, Icons.Default.QrCode2)
        vm.user?.source == PosSource.MANUAL -> Triple("Position chosen manually", x.warn, Icons.Default.TouchApp)
        vm.coarseOnly -> Triple("Precise location is off", x.bad, Icons.Default.LocationDisabled)
        else -> when (vm.gpsState) {
            GpsState.NO_PERMISSION -> Triple("Location access is off", x.bad, Icons.Default.LocationDisabled)
            GpsState.PROVIDER_OFF -> Triple("Location is turned off", x.bad, Icons.Default.LocationOff)
            GpsState.SEARCHING -> Triple("Finding your location…", x.warn, Icons.Default.LocationSearching)
            GpsState.TIMED_OUT -> Triple("No GPS fix yet", x.bad, Icons.Default.GpsOff)
            GpsState.STALE -> Triple("GPS signal lost", x.bad, Icons.Default.GpsOff)
            GpsState.WEAK -> Triple("Weak GPS (±$acc m)", x.warn, Icons.Default.GpsNotFixed)
            GpsState.GOOD -> Triple("GPS good (±$acc m)", x.good, Icons.Default.GpsFixed)
        }
    }
}

@Composable
internal fun GpsChip(vm: AppViewModel, onClick: () -> Unit) {
    val (text, color, icon) = gpsPresentation(vm)
    Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.surface, shadowElevation = 6.dp, modifier = Modifier.clickable(onClick = onClick)) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, Modifier.size(18.dp), tint = color); Spacer(Modifier.width(6.dp))
            Text(text, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun GpsProblemBanner(vm: AppViewModel, a: Actions) {
    val x = LocalApExtra.current
    when {
        vm.coarseOnly -> Banner("AccessPath needs precise location for walking directions.", Icons.Default.LocationDisabled, x.bad, "Settings", a.openAppSettings)
        vm.gpsState == GpsState.NO_PERMISSION -> Banner("Allow location so AccessPath can show where you are on campus.", Icons.Default.LocationDisabled, x.bad, "Allow", a.requestLocation)
        vm.gpsState == GpsState.PROVIDER_OFF -> Banner("Location is turned off on this phone.", Icons.Default.LocationOff, x.bad, "Turn on", a.openLocationSettings)
        vm.gpsState == GpsState.TIMED_OUT -> Banner("Couldn't get a GPS fix. Try moving outdoors, away from buildings.", Icons.Default.GpsOff, x.bad, "Retry", vm::onPermissionResult)
        vm.gpsState == GpsState.STALE -> Banner("GPS signal lost. Your last position is hidden until a new fix arrives.", Icons.Default.GpsOff, x.warn)
        vm.gpsState == GpsState.SEARCHING -> Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.5.dp); Spacer(Modifier.width(12.dp))
            Text("Finding your location…", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        vm.gpsState == GpsState.WEAK -> Banner("Weak GPS signal (±${vm.fix?.accuracy?.toInt()} m). Your position may be off.", Icons.Default.GpsNotFixed, x.warn)
    }
}

// ------------------------------------------------------------------ Explore

@Composable
private fun ExploreOverlay(vm: AppViewModel, a: Actions, onRecenter: () -> Unit) {
    var sheetH by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    var expanded by remember { mutableStateOf(false) }
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + NavBarHeight
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp)) {
            Surface(
                shape = RoundedCornerShape(28.dp), shadowElevation = 8.dp, color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(28.dp)).clickable { vm.screen = Screen.SEARCH }.semantics { contentDescription = "Search campus" },
            ) {
                Row(Modifier.padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Search, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(12.dp))
                    Text("Search rooms, labs, buildings", Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) { GpsChip(vm) { vm.screen = Screen.GPS_STATUS } }
        }
        Column(
            Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = bottomInset + with(density) { sheetH.toDp() } + 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            MapButton(Icons.Default.QrCodeScanner, "Scan QR code to set indoor position", { vm.screen = Screen.SCAN })
            MapButton(if (vm.user != null) Icons.Default.MyLocation else Icons.Default.LocationSearching, "My location", onRecenter, MaterialTheme.colorScheme.primary)
        }
        Box(Modifier.align(Alignment.BottomCenter).padding(bottom = bottomInset).onSizeChanged { sheetH = it.height }) {
            ExploreSheet(vm, a, expanded) { expanded = it }
        }
    }
}

@Composable
private fun ExploreSheet(vm: AppViewModel, a: Actions, expanded: Boolean, setExpanded: (Boolean) -> Unit) {
    val x = LocalApExtra.current
    Surface(
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp), shadowElevation = 16.dp, color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth().animateContentSize(),
    ) {
        Column {
            Box(
                Modifier.fillMaxWidth().pointerInput(Unit) { detectVerticalDragGestures { _, dy -> if (dy < -8) setExpanded(true) else if (dy > 8) setExpanded(false) } }
                    .clickable { setExpanded(!expanded) }.padding(top = 10.dp, bottom = 6.dp),
                contentAlignment = Alignment.Center,
            ) { Box(Modifier.size(40.dp, 4.dp).clip(CircleShape).background(MaterialTheme.colorScheme.outline)) }
            Column(
                Modifier.heightIn(max = if (expanded) 520.dp else 250.dp).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val c = vm.campus
                when {
                    !c.hasData -> {
                        Text("Campus map coming soon", style = MaterialTheme.typography.headlineSmall)
                        Text("Verified walking paths, rooms and photographs for ${c.meta.name} haven't been installed yet. Navigation stays off until real surveyed data is available. AccessPath never guesses.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        GpsProblemBanner(vm, a)
                    }
                    else -> {
                        GpsProblemBanner(vm, a)
                        val showCampusCard = vm.gpsState == GpsState.GOOD || vm.gpsState == GpsState.WEAK || vm.user?.source == PosSource.QR
                        when {
                            c.polygon == null -> Banner("The campus boundary hasn't been surveyed yet, so inside/outside detection is off.", Icons.Default.Map, x.warn)
                            vm.user?.source == PosSource.QR || vm.campusState == CampusState.INSIDE && showCampusCard -> {
                                if (vm.welcomeBanner) Banner("Welcome! AccessPath is ready.", Icons.Default.Celebration, x.gold)
                                Text("Welcome to SECE!", style = MaterialTheme.typography.headlineMedium)
                                Text("Where would you like to go today?", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            vm.campusState == CampusState.OUTSIDE && showCampusCard -> {
                                Text("You are currently outside ${c.meta.name}.", style = MaterialTheme.typography.titleLarge)
                                vm.campusDistance?.let { Text("About ${fmtDist(-it)} from the campus boundary.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilledTonalButton({ vm.tab = Tab.TOUR }) { Icon(Icons.Default.Info, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Campus information") }
                                }
                            }
                            else -> {
                                Text("Welcome to ${c.meta.name}", style = MaterialTheme.typography.titleLarge)
                                Text(
                                    if (vm.gpsState == GpsState.GOOD || vm.gpsState == GpsState.WEAK) "Checking whether you are on campus…" else "Search any place below. Directions need your location.",
                                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        vm.nearestPlace?.let { p ->
                            Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.fillMaxWidth().clickable { vm.open(p) }) {
                                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.NearMe, null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
                                    Spacer(Modifier.width(12.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text("Nearest mapped place", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
                                        Text(p.name, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
                                    }
                                }
                            }
                        }
                        val cats = c.places.map { it.category }.distinct()
                        if (cats.isNotEmpty()) {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(cats) { cat -> Chip(catLabel(cat), catIcon(cat), MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer) { vm.category = cat; vm.query = ""; vm.screen = Screen.SEARCH } }
                            }
                        }
                        if (expanded) {
                            val favs = vm.favorites.mapNotNull { c.place(it) }
                            if (favs.isNotEmpty()) { Text("Saved", style = MaterialTheme.typography.titleMedium); favs.take(4).forEach { PlaceRow(it, vm) { vm.open(it) } } }
                            val rec = vm.recentPlaces.mapNotNull { c.place(it) }
                            if (rec.isNotEmpty()) { Text("Recent", style = MaterialTheme.typography.titleMedium); rec.take(4).forEach { PlaceRow(it, vm) { vm.open(it) } } }
                            if (c.buildings.isNotEmpty()) {
                                Text("Buildings", style = MaterialTheme.typography.titleMedium)
                                c.buildings.forEach { b -> NavRow(b.name, "${b.floors.size} floor${if (b.floors.size == 1) "" else "s"}", Icons.Default.Apartment) { vm.viewedBuilding = b; vm.screen = Screen.BUILDING } }
                            }
                        }
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------------------ Search

@Composable
private fun SearchScreen(vm: AppViewModel) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.statusBarsPadding().imePadding()) {
            Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { vm.category = null; vm.screen = Screen.HOME }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                val focus = remember { FocusRequester() }
                OutlinedTextField(
                    vm.query, { vm.query = it }, Modifier.weight(1f).focusRequester(focus), singleLine = true,
                    placeholder = { Text("Search rooms, labs, buildings…") }, shape = RoundedCornerShape(28.dp),
                    trailingIcon = { if (vm.query.isNotEmpty()) IconButton({ vm.query = "" }) { Icon(Icons.Default.Close, "Clear") } },
                )
                LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
            }
            LazyRow(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item { FilterChip(vm.category == null, { vm.category = null }, label = { Text("All") }) }
                items(Category.values().filter { c -> vm.campus.places.any { it.category == c } }) { c ->
                    FilterChip(vm.category == c, { vm.category = if (vm.category == c) null else c }, label = { Text(catLabel(c)) })
                }
            }
            val res = vm.results
            if (vm.query.isBlank() && vm.category == null && vm.recentQueries.isNotEmpty()) {
                SectionTitle("Recent searches")
                vm.recentQueries.forEach { q ->
                    Row(Modifier.fillMaxWidth().clickable { vm.query = q }.padding(20.dp, 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.History, null, tint = MaterialTheme.colorScheme.onSurfaceVariant); Spacer(Modifier.width(14.dp)); Text(q)
                    }
                }
            }
            if (!vm.campus.hasData) EmptyState(Icons.Default.Map, "No campus data yet", "Search will list rooms and buildings once verified campus data is installed.")
            else if (res.isEmpty()) EmptyState(Icons.Default.SearchOff, "No places match “${vm.query}”", "Check the spelling or try a category.")
            else LazyColumn { items(res, key = { it.id }) { p -> PlaceRow(p, vm) { vm.open(p) } } }
        }
    }
}

@Composable
internal fun EmptyState(icon: ImageVector, title: String, body: String) {
    Column(Modifier.fillMaxWidth().padding(36.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(72.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(34.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(16.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Text(body, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

// ------------------------------------------------------------------ Details / routes

@Composable
private fun DetailsSheet(vm: AppViewModel, a: Actions) {
    val p = vm.selected ?: return
    val g = vm.campus
    val hero = g.mediaAt(p.nodeId).firstOrNull { it.kind == MediaKind.DESTINATION || it.kind == MediaKind.ENTRANCE } ?: g.mediaAt(p.nodeId).firstOrNull()
    val scene = g.tour.firstOrNull { it.verified && (it.nodeId == p.nodeId || (p.building != null && it.building == p.building)) }
    val tourUrl = p.tourUrl ?: g.building(p.building)?.tourUrl
    Box(Modifier.fillMaxSize()) {
        FloorPicker(vm, Modifier.align(Alignment.CenterEnd).padding(end = 12.dp))
        Box(Modifier.align(Alignment.BottomCenter)) {
            SheetSurface {
                Column(Modifier.navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (hero != null) CampusPhoto(hero, Modifier.fillMaxWidth(), 170.dp)
                    Row(verticalAlignment = Alignment.Top) {
                        Column(Modifier.weight(1f)) {
                            Text(p.name, style = MaterialTheme.typography.headlineMedium)
                            Text(
                                listOfNotNull(catLabel(p.category), p.building?.let { g.building(it)?.name ?: it }, if (p.building != null) floorLabel(p.floor) else null).joinToString(" · "),
                                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton({ vm.toggleFav(p) }) { Icon(if (vm.isFav(p)) Icons.Default.Star else Icons.Default.StarBorder, if (vm.isFav(p)) "Remove from saved" else "Save", tint = LocalApExtra.current.gold) }
                        IconButton({ vm.selected = null; vm.screen = Screen.HOME }) { Icon(Icons.Default.Close, "Close") }
                    }
                    if (p.description.isNotBlank()) Text(p.description, style = MaterialTheme.typography.bodyMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button({ vm.setManualStart(null); vm.showRoutes() }, Modifier.weight(1f).height(54.dp), shape = RoundedCornerShape(16.dp)) {
                            Icon(Icons.Default.Directions, null); Spacer(Modifier.width(8.dp)); Text("Directions", style = MaterialTheme.typography.titleSmall)
                        }
                        if (p.building != null) FilledTonalButton({ vm.viewedBuilding = g.building(p.building); if (vm.viewedBuilding != null) vm.screen = Screen.BUILDING }, Modifier.height(54.dp), shape = RoundedCornerShape(16.dp)) {
                            Icon(Icons.Default.Apartment, null); Spacer(Modifier.width(6.dp)); Text("Building")
                        }
                    }
                    if (scene != null) OutlinedButton({ vm.viewedScene = scene; vm.screen = Screen.TOUR_VIEW }, Modifier.fillMaxWidth().height(48.dp), shape = RoundedCornerShape(16.dp)) {
                        Icon(Icons.Default.ViewInAr, null); Spacer(Modifier.width(8.dp)); Text("Preview in 360°")
                    } else if (tourUrl != null) OutlinedButton({ a.openUrl(tourUrl) }, Modifier.fillMaxWidth().height(48.dp), shape = RoundedCornerShape(16.dp)) {
                        Icon(Icons.Default.OpenInNew, null); Spacer(Modifier.width(8.dp)); Text("Open online tour (needs internet)")
                    }
                }
            }
        }
    }
}

@Composable
private fun RoutesSheet(vm: AppViewModel, a: Actions) {
    val dest = vm.selected ?: return
    var pickStart by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize()) {
        FloorPicker(vm, Modifier.align(Alignment.CenterEnd).padding(end = 12.dp))
        Box(Modifier.align(Alignment.BottomCenter)) {
            SheetSurface {
                Column(Modifier.navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton({ vm.screen = Screen.DETAILS }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                        Column(Modifier.weight(1f)) {
                            Text("To ${dest.name}", style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "From " + (vm.startPlace?.name ?: when (vm.user?.source) { PosSource.QR -> "your QR position"; null -> "—"; else -> "your location" }),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        TextButton({ pickStart = true }) { Text("Change start") }
                    }
                    SwitchRow("Step-free route", "Only paths verified as step-free", vm.accessible) { vm.updateAccessible(it) }
                    vm.routeError?.let { Banner(it, Icons.Default.ErrorOutline, LocalApExtra.current.warn, if (vm.gpsState != GpsState.GOOD && vm.gpsState != GpsState.WEAK) "Fix" else null, onAction = { vm.screen = Screen.GPS_STATUS }) }
                    vm.routes.forEachIndexed { i, r ->
                        val sel = i == vm.routeIdx
                        Surface(
                            Modifier.fillMaxWidth().clickable { vm.routeIdx = i }, shape = RoundedCornerShape(18.dp),
                            color = if (sel) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                            border = if (sel) androidx.compose.foundation.BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
                        ) {
                            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.Bottom) {
                                        Text(fmtTime(r.seconds()), style = MaterialTheme.typography.headlineSmall); Spacer(Modifier.width(8.dp))
                                        Text(fmtDist(r.distance), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(bottom = 2.dp))
                                    }
                                    Text(
                                        listOfNotNull(if (i == 0) "Fastest" else "Alternative", if (r.arcs.any { it.edge.type == EdgeType.STAIRS }) "Includes stairs" else if (r.arcs.any { it.edge.type == EdgeType.LIFT }) "Uses lift" else null).joinToString(" · "),
                                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                if (sel) Icon(Icons.Default.CheckCircle, "Selected", tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                    Button({ vm.startNavigation() }, Modifier.fillMaxWidth().height(56.dp), enabled = vm.routes.isNotEmpty(), shape = RoundedCornerShape(18.dp)) {
                        Icon(Icons.Default.Navigation, null); Spacer(Modifier.width(8.dp)); Text("Start", style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        }
    }
    if (pickStart) AlertDialog(
        onDismissRequest = { pickStart = false }, confirmButton = { TextButton({ pickStart = false }) { Text("Cancel") } },
        title = { Text("Choose starting point") },
        text = {
            LazyColumn(Modifier.heightIn(max = 360.dp)) {
                item { NavRow("My location", null, Icons.Default.MyLocation) { vm.setManualStart(null); pickStart = false } }
                items(vm.campus.places.filter { it.id != dest.id }) { p -> PlaceRow(p, vm) { vm.setManualStart(p); pickStart = false } }
            }
        },
    )
}

// ------------------------------------------------------------------ Navigation

@Composable
private fun NavOverlay(vm: AppViewModel, a: Actions, onRecenter: () -> Unit) {
    val x = LocalApExtra.current
    val step = vm.steps.getOrNull(vm.stepIdx)
    val r = vm.navRoute
    val node = r?.let { vm.campus.graph.nodes[it.nodeIds.getOrNull(step?.nodeIndex ?: 0)] }
    val indoor = node?.building != null
    val media = vm.mediaForCurrentStep()
    val eta = remember(vm.remaining) { SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(System.currentTimeMillis() + (vm.remaining / 1.25 * 1000).toLong())) }
    val gpsBad = !indoor && (vm.gpsState == GpsState.STALE || vm.gpsState == GpsState.TIMED_OUT || vm.gpsState == GpsState.PROVIDER_OFF || vm.gpsState == GpsState.NO_PERMISSION)
    Box(Modifier.fillMaxSize()) {
        FloorPicker(vm, Modifier.align(Alignment.CenterEnd).padding(end = 12.dp))
        Column(Modifier.fillMaxWidth().statusBarsPadding().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Surface(shape = RoundedCornerShape(24.dp), color = ApColors.NavyDeep, shadowElevation = 10.dp) {
                Row(Modifier.padding(18.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(56.dp).clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
                        Icon(maneuverIcon(step?.maneuver ?: Maneuver.STRAIGHT), null, Modifier.size(36.dp), tint = Color.White)
                    }
                    Spacer(Modifier.width(16.dp))
                    Column {
                        if (!vm.arrived) Text(if (vm.toNextStep > 1) fmtDist(vm.toNextStep) else "Now", style = MaterialTheme.typography.headlineLarge, color = Color.White)
                        Text(if (vm.arrived) "You have arrived" else step?.text ?: "", style = MaterialTheme.typography.titleMedium, color = Color(0xFFE5ECF7), maxLines = 3)
                    }
                }
            }
            if (gpsBad) Banner("GPS signal lost. Guidance is paused until your location returns.", Icons.Default.GpsOff, x.bad, "Status", onAction = { vm.screen = Screen.GPS_STATUS })
            else if (vm.offRoute && vm.motion == Motion.STATIONARY) Banner("You seem off the route. Start walking and AccessPath will recalculate.", Icons.Default.WrongLocation, x.warn)
            else if (vm.gpsState == GpsState.WEAK && !indoor) Banner("Weak GPS (±${vm.fix?.accuracy?.toInt()} m). Guidance may be less precise.", Icons.Default.GpsNotFixed, x.warn)
            if (indoor && !vm.arrived) Banner("Indoors GPS can't tell your room. Tap Next step as you go, or scan a QR code to fix your position.", Icons.Default.QrCodeScanner, MaterialTheme.colorScheme.primary, "Scan", onAction = { vm.screen = Screen.SCAN })
            if (vm.rerouting) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (media.isNotEmpty() && !vm.arrived) CampusPhoto(media.first(), Modifier.fillMaxWidth(), 140.dp)
        }
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().padding(end = 16.dp, bottom = 12.dp), horizontalArrangement = Arrangement.End) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    MapButton(Icons.Default.QrCodeScanner, "Scan QR code", { vm.screen = Screen.SCAN })
                    MapButton(Icons.Default.MyLocation, "Recenter", { vm.followUser = true; onRecenter() }, MaterialTheme.colorScheme.primary)
                }
            }
            SheetSurface {
                Column(Modifier.navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(if (vm.arrived) "Arrived" else "${fmtTime(vm.remaining / 1.25)} · ${fmtDist(vm.remaining)}", style = MaterialTheme.typography.headlineSmall)
                            Text(if (vm.arrived) vm.selected?.name ?: "" else "Arrive $eta · ${vm.selected?.name ?: ""}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        IconButton({ vm.updateMuted(!vm.muted) }, Modifier.size(48.dp)) {
                            Icon(if (vm.muted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp, if (vm.muted) "Unmute voice" else "Mute voice")
                        }
                        IconButton({ vm.repeatInstruction() }, Modifier.size(48.dp)) { Icon(Icons.Default.Replay, "Repeat instruction") }
                        IconButton({ vm.reportBlocked() }, Modifier.size(48.dp)) { Icon(Icons.Default.Block, "Path blocked, find another route") }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton({ vm.prevStep() }, enabled = vm.stepIdx > 0, modifier = Modifier.height(52.dp), shape = RoundedCornerShape(16.dp)) { Text("Back") }
                        FilledTonalButton({ vm.nextStep() }, Modifier.weight(1f).height(52.dp), enabled = !vm.arrived, shape = RoundedCornerShape(16.dp)) { Text("Next step") }
                        Button({ vm.stopNavigation() }, Modifier.height(52.dp), shape = RoundedCornerShape(16.dp), colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)) { Text(if (vm.arrived) "Done" else "End") }
                    }
                }
            }
        }
    }
}
