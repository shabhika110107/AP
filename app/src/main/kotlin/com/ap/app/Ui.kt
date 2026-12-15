package com.ap.app

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ap.core.*

internal fun fmtDist(m: Double) = if (m < 1000) "${Math.round(m / 5.0) * 5} m" else "%.1f km".format(m / 1000)
internal fun fmtTime(s: Double) = Math.max(1, Math.round(s / 60.0)).toString() + " min"
internal fun catLabel(c: Category) = c.name.lowercase().replaceFirstChar { it.uppercase() }
internal fun catIcon(c: Category): ImageVector = when (c) {
    Category.FOOD -> Icons.Default.Restaurant; Category.LIBRARY -> Icons.Default.LocalLibrary
    Category.PARKING -> Icons.Default.LocalParking; Category.WASHROOM -> Icons.Default.Wc
    Category.EMERGENCY -> Icons.Default.LocalHospital; Category.HOSTEL -> Icons.Default.Hotel
    Category.SPORTS -> Icons.Default.SportsSoccer; Category.ENTRANCE -> Icons.Default.Login
    Category.CLASSROOM -> Icons.Default.MeetingRoom; Category.LAB -> Icons.Default.Science
    Category.AUDITORIUM -> Icons.Default.TheaterComedy; Category.OFFICE -> Icons.Default.Business
    else -> Icons.Default.Apartment
}
internal fun maneuverIcon(m: Maneuver): ImageVector = when (m) {
    Maneuver.LEFT, Maneuver.SHARP_LEFT -> Icons.Default.TurnLeft
    Maneuver.SLIGHT_LEFT -> Icons.Default.TurnSlightLeft
    Maneuver.RIGHT, Maneuver.SHARP_RIGHT -> Icons.Default.TurnRight
    Maneuver.SLIGHT_RIGHT -> Icons.Default.TurnSlightRight
    Maneuver.UTURN -> Icons.Default.UTurnLeft
    Maneuver.ARRIVE -> Icons.Default.Flag
    Maneuver.STAIRS_UP, Maneuver.STAIRS_DOWN -> Icons.Default.Stairs
    Maneuver.LIFT_UP, Maneuver.LIFT_DOWN -> Icons.Default.Elevator
    Maneuver.ENTER_BUILDING, Maneuver.EXIT_BUILDING -> Icons.Default.MeetingRoom
    else -> Icons.Default.ArrowUpward
}

@Composable
fun AppRoot(vm: AppViewModel, dark: Boolean, requestLocation: () -> Unit, openUrl: (String) -> Unit) {
    var recenter by remember { mutableIntStateOf(0) }
    val snackbar = remember { SnackbarHostState() }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { requestLocation() }
    val askLocation = { permLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)) }
    LaunchedEffect(vm.toast) { vm.toast?.let { snackbar.showSnackbar(it); vm.consumeToast() } }
    BackHandler(enabled = vm.screen != Screen.HOME && !vm.onboarding) {
        when (vm.screen) {
            Screen.NAV -> vm.stopNavigation()
            Screen.ROUTES -> vm.screen = Screen.DETAILS
            Screen.DETAILS -> { vm.selected = null; vm.screen = Screen.HOME }
            Screen.ABOUT -> vm.screen = Screen.SETTINGS
            Screen.SCAN -> vm.screen = if (vm.navRoute != null) Screen.NAV else Screen.HOME
            else -> vm.screen = Screen.HOME
        }
    }
    Box(Modifier.fillMaxSize()) {
        CampusMap(vm, dark, recenter = recenter) { vm.open(it) }
        when (vm.screen) {
            Screen.HOME -> HomeOverlay(vm, onRecenter = { requestLocation(); recenter++ }, onLocate = askLocation)
            Screen.DETAILS -> DetailsSheet(vm, openUrl)
            Screen.ROUTES -> RoutesSheet(vm)
            Screen.NAV -> NavOverlay(vm, onRecenter = { recenter++ })
            else -> {}
        }
        AnimatedVisibility(vm.screen == Screen.SEARCH, enter = fadeIn() + slideInVertically { it / 8 }, exit = fadeOut()) { SearchScreen(vm) }
        AnimatedVisibility(vm.screen == Screen.FAVORITES, enter = fadeIn(), exit = fadeOut()) { FavoritesScreen(vm) }
        AnimatedVisibility(vm.screen == Screen.SETTINGS, enter = fadeIn(), exit = fadeOut()) { SettingsScreen(vm) }
        AnimatedVisibility(vm.screen == Screen.ABOUT, enter = fadeIn(), exit = fadeOut()) { AboutScreen(vm, openUrl) }
        if (vm.screen == Screen.SCAN) ScanScreen(vm)
        if (vm.onboarding) Onboarding(vm, onGrant = askLocation)
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(16.dp))
    }
}

@Composable
internal fun DataBanner(vm: AppViewModel) {
    if (vm.campus.meta.status != DataStatus.VERIFIED || vm.dataProblems.isNotEmpty()) {
        Surface(color = MaterialTheme.colorScheme.errorContainer, shape = RoundedCornerShape(12.dp)) {
            Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Warning, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onErrorContainer)
                Spacer(Modifier.width(8.dp))
                Text(
                    if (vm.dataProblems.isNotEmpty()) "Map data has errors: ${vm.dataProblems.first()}" else "Unverified test data. Not the real campus.",
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
        }
    }
}

@Composable
internal fun MapButton(icon: ImageVector, desc: String, onClick: () -> Unit, tint: Color = MaterialTheme.colorScheme.onSurface) {
    Surface(shape = CircleShape, shadowElevation = 4.dp, color = MaterialTheme.colorScheme.surface, modifier = Modifier.size(52.dp).semantics { contentDescription = desc }) {
        IconButton(onClick = onClick) { Icon(icon, null, tint = tint) }
    }
}

@Composable
private fun HomeOverlay(vm: AppViewModel, onRecenter: () -> Unit, onLocate: () -> Unit) {
    var showLegend by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().statusBarsPadding().padding(12.dp)) {
        Surface(
            shape = RoundedCornerShape(28.dp), shadowElevation = 6.dp, color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth().height(56.dp).clickable { vm.screen = Screen.SEARCH }.semantics { contentDescription = "Search campus" },
        ) {
            Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Search, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(12.dp))
                Text("Search SECE campus", Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
                IconButton(onClick = { vm.screen = Screen.FAVORITES }) { Icon(Icons.Default.Star, "Favourites and recents") }
                IconButton(onClick = { vm.screen = Screen.SETTINGS }) { Icon(Icons.Default.Settings, "Settings") }
            }
        }
        Spacer(Modifier.height(8.dp))
        DataBanner(vm)
        Spacer(Modifier.height(8.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(listOf(Category.FOOD, Category.LIBRARY, Category.PARKING, Category.WASHROOM, Category.EMERGENCY, Category.ENTRANCE, Category.HOSTEL, Category.SPORTS)) { c ->
                AssistChip(
                    onClick = { vm.category = c; vm.query = ""; vm.screen = Screen.SEARCH }, label = { Text(catLabel(c)) },
                    leadingIcon = { Icon(catIcon(c), null, Modifier.size(18.dp)) },
                    colors = AssistChipDefaults.assistChipColors(containerColor = MaterialTheme.colorScheme.surface),
                )
            }
        }
        Spacer(Modifier.weight(1f))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (showLegend) LegendCard()
                MapButton(Icons.Default.Info, "Map legend", { showLegend = !showLegend })
            }
            Spacer(Modifier.weight(1f))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.End) {
                MapButton(Icons.Default.QrCodeScanner, "Scan QR code to set indoor position", { vm.screen = Screen.SCAN })
                MapButton(
                    if (vm.user != null) Icons.Default.MyLocation else Icons.Default.LocationSearching, "My location",
                    { if (vm.permissionGranted) onRecenter() else onLocate() }, MaterialTheme.colorScheme.primary,
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        if (vm.permissionGranted) GpsChip(vm)
        else Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface, shadowElevation = 3.dp, modifier = Modifier.clickable { onLocate() }) {
            Text("Location is off. Tap to enable.", Modifier.padding(12.dp), fontSize = 13.sp)
        }
        Spacer(Modifier.navigationBarsPadding())
    }
}

@Composable
private fun GpsChip(vm: AppViewModel) {
    val u = vm.user
    val (text, color) = when {
        !vm.gpsEnabled && u == null -> "GPS is turned off" to Color(0xFFD93025)
        u == null -> "Searching for GPS…" to Color(0xFFE8710A)
        u.source == PosSource.QR -> "Position from QR code" to Color(0xFF188038)
        u.source == PosSource.MANUAL -> "Position chosen manually" to Color(0xFFE8710A)
        u.accuracy <= 10 -> "GPS good (±${u.accuracy.toInt()} m)" to Color(0xFF188038)
        u.accuracy <= 25 -> "GPS fair (±${u.accuracy.toInt()} m)" to Color(0xFFE8710A)
        else -> "GPS weak (±${u.accuracy.toInt()} m)" to Color(0xFFD93025)
    }
    Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.surface, shadowElevation = 3.dp) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(9.dp).clip(CircleShape).background(color)); Spacer(Modifier.width(8.dp)); Text(text, fontSize = 12.sp)
        }
    }
}

@Composable
private fun LegendCard() {
    Surface(shape = RoundedCornerShape(16.dp), shadowElevation = 4.dp, color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Legend", fontWeight = FontWeight.Bold, fontSize = 13.sp)
            (legend() + listOf("You (GPS)" to "#1A73E8", "You (QR)" to "#188038")).forEach { (n, c) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(12.dp).clip(CircleShape).background(Color(android.graphics.Color.parseColor(c)))); Spacer(Modifier.width(8.dp)); Text(n, fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
internal fun PlaceRow(p: Place, vm: AppViewModel, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
            Icon(catIcon(p.category), null, tint = MaterialTheme.colorScheme.primary)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(p.name, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(catLabel(p.category), p.building?.let { vm.campus.building(it)?.name ?: it }, if (p.building != null) "Floor ${p.floor}" else null).joinToString(" · "),
                fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (vm.isFav(p)) Icon(Icons.Default.Star, "Favourite", tint = Color(0xFFF9AB00), modifier = Modifier.size(18.dp))
    }
}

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
                Text("Recent searches", Modifier.padding(16.dp, 12.dp, 16.dp, 4.dp), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                vm.recentQueries.forEach { q ->
                    Row(Modifier.fillMaxWidth().clickable { vm.query = q }.padding(16.dp, 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.History, null); Spacer(Modifier.width(12.dp)); Text(q)
                    }
                }
            }
            if (res.isEmpty()) {
                Column(Modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Default.SearchOff, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("No places match “${vm.query}”", Modifier.padding(top = 8.dp))
                    Text("Check the spelling or try a category.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else LazyColumn { items(res, key = { it.id }) { p -> PlaceRow(p, vm) { vm.open(p) } } }
        }
    }
}

@Composable
private fun BottomSheetSurface(content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        Surface(shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp), shadowElevation = 12.dp, color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.navigationBarsPadding().padding(20.dp), content = content)
        }
    }
}

@Composable
internal fun FloorPicker(vm: AppViewModel, modifier: Modifier = Modifier) {
    val b = vm.campus.building(vm.focusBuilding) ?: return
    if (b.floors.size < 2) return
    Surface(shape = RoundedCornerShape(16.dp), shadowElevation = 4.dp, color = MaterialTheme.colorScheme.surface, modifier = modifier) {
        Column(Modifier.padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(b.name, fontSize = 10.sp, modifier = Modifier.padding(4.dp), maxLines = 1)
            b.floors.sortedDescending().forEach { f ->
                val sel = vm.floor == f
                Box(
                    Modifier.padding(2.dp).size(44.dp).clip(CircleShape)
                        .background(if (sel) MaterialTheme.colorScheme.primary else Color.Transparent)
                        .clickable { vm.floor = f }.semantics { contentDescription = "Floor $f" },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(if (f == 0) "G" else "$f", color = if (sel) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun DetailsSheet(vm: AppViewModel, openUrl: (String) -> Unit) {
    val p = vm.selected ?: return
    Box(Modifier.fillMaxSize()) { FloorPicker(vm, Modifier.align(Alignment.CenterEnd).padding(end = 12.dp)) }
    BottomSheetSurface {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text(p.name, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text(
                    listOfNotNull(catLabel(p.category), p.building?.let { vm.campus.building(it)?.name ?: it }, if (p.building != null) "Floor ${p.floor}" else null).joinToString(" · "),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton({ vm.toggleFav(p) }) {
                Icon(if (vm.isFav(p)) Icons.Default.Star else Icons.Default.StarBorder, if (vm.isFav(p)) "Remove favourite" else "Add favourite", tint = Color(0xFFF9AB00))
            }
            IconButton({ vm.selected = null; vm.screen = Screen.HOME }) { Icon(Icons.Default.Close, "Close") }
        }
        if (p.description.isNotBlank()) Text(p.description, Modifier.padding(top = 8.dp))
        val tour = p.tourUrl ?: vm.campus.building(p.building)?.tourUrl
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button({ vm.setManualStart(null); vm.showRoutes() }, Modifier.weight(1f).height(52.dp)) {
                Icon(Icons.Default.Directions, null); Spacer(Modifier.width(8.dp)); Text("Directions")
            }
            if (tour != null) OutlinedButton({ openUrl(tour) }, Modifier.height(52.dp)) {
                Icon(Icons.Default.ViewInAr, null); Spacer(Modifier.width(6.dp)); Text("360° view")
            }
        }
    }
}

@Composable
private fun RoutesSheet(vm: AppViewModel) {
    val dest = vm.selected ?: return
    var pickStart by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize()) { FloorPicker(vm, Modifier.align(Alignment.CenterEnd).padding(end = 12.dp)) }
    BottomSheetSurface {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton({ vm.screen = Screen.DETAILS }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
            Column(Modifier.weight(1f)) {
                Text("To ${dest.name}", fontWeight = FontWeight.Bold, fontSize = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "From: " + (vm.startPlace?.name ?: when (vm.user?.source) { PosSource.QR -> "QR position"; null -> "—"; else -> "My location" }),
                    fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton({ pickStart = true }) { Text("Change start") }
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
            Icon(Icons.Default.Accessible, null, tint = MaterialTheme.colorScheme.primary); Spacer(Modifier.width(8.dp))
            Text("Accessible route (no stairs)", Modifier.weight(1f)); Switch(vm.accessible, { vm.updateAccessible(it) })
        }
        vm.routeError?.let {
            Surface(color = MaterialTheme.colorScheme.errorContainer, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                Text(it, Modifier.padding(12.dp), color = MaterialTheme.colorScheme.onErrorContainer)
            }
        }
        vm.routes.forEachIndexed { i, r ->
            val sel = i == vm.routeIdx
            Surface(
                Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable { vm.routeIdx = i }, shape = RoundedCornerShape(16.dp),
                color = if (sel) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
            ) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(fmtTime(r.seconds()), fontWeight = FontWeight.Bold, fontSize = 20.sp)
                        Text(
                            listOfNotNull(fmtDist(r.distance), if (i == 0) "Fastest" else "Alternative",
                                if (r.arcs.any { it.edge.type == EdgeType.STAIRS }) "Stairs" else if (vm.accessible) "Accessible" else null).joinToString(" · "),
                            fontSize = 13.sp,
                        )
                    }
                    if (sel) Icon(Icons.Default.CheckCircle, "Selected", tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Button({ vm.startNavigation() }, Modifier.fillMaxWidth().height(54.dp), enabled = vm.routes.isNotEmpty()) {
            Icon(Icons.Default.Navigation, null); Spacer(Modifier.width(8.dp)); Text("Start navigation", fontSize = 16.sp)
        }
    }
    if (pickStart) AlertDialog(
        onDismissRequest = { pickStart = false }, confirmButton = { TextButton({ pickStart = false }) { Text("Cancel") } },
        title = { Text("Choose starting point") },
        text = {
            LazyColumn(Modifier.heightIn(max = 360.dp)) {
                item {
                    Row(Modifier.fillMaxWidth().clickable { vm.setManualStart(null); pickStart = false }.padding(12.dp)) {
                        Icon(Icons.Default.MyLocation, null); Spacer(Modifier.width(12.dp)); Text("My location")
                    }
                }
                items(vm.campus.places.filter { it.id != dest.id }) { p -> PlaceRow(p, vm) { vm.setManualStart(p); pickStart = false } }
            }
        },
    )
}

@Composable
private fun NavOverlay(vm: AppViewModel, onRecenter: () -> Unit) {
    val step = vm.steps.getOrNull(vm.stepIdx)
    val r = vm.navRoute
    val indoor = r != null && step != null && vm.campus.graph.nodes[r.nodeIds.getOrNull(step.nodeIndex)]?.building != null
    Box(Modifier.fillMaxSize()) {
        FloorPicker(vm, Modifier.align(Alignment.CenterEnd).padding(end = 12.dp))
        Column(Modifier.fillMaxWidth().statusBarsPadding().padding(12.dp)) {
            Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.primary, shadowElevation = 8.dp) {
                Row(Modifier.padding(16.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Icon(maneuverIcon(step?.maneuver ?: Maneuver.STRAIGHT), null, Modifier.size(44.dp), tint = MaterialTheme.colorScheme.onPrimary)
                    Spacer(Modifier.width(14.dp))
                    Column {
                        if (!vm.arrived) Text(if (vm.toNextStep > 1) fmtDist(vm.toNextStep) else "Now", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimary)
                        Text(if (vm.arrived) "You have arrived" else step?.text ?: "", fontSize = 16.sp, color = MaterialTheme.colorScheme.onPrimary)
                    }
                }
            }
            if (indoor && !vm.arrived) Surface(Modifier.padding(top = 8.dp), shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface, shadowElevation = 3.dp) {
                Text("Indoors, GPS can't tell your room. Tap Next step as you go, or scan a QR code to fix your position.", Modifier.padding(10.dp), fontSize = 12.sp)
            }
            if (vm.user?.source == PosSource.GPS && (vm.user?.accuracy ?: 0.0) > 25) Surface(Modifier.padding(top = 8.dp), shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.errorContainer) {
                Text("Weak GPS signal. Guidance may be less precise.", Modifier.padding(10.dp), fontSize = 12.sp)
            }
            if (vm.rerouting) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
        }
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().padding(end = 12.dp, bottom = 8.dp), horizontalArrangement = Arrangement.End) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    MapButton(Icons.Default.QrCodeScanner, "Scan QR code", { vm.screen = Screen.SCAN })
                    MapButton(Icons.Default.MyLocation, "Recenter", { vm.followUser = true; onRecenter() }, MaterialTheme.colorScheme.primary)
                }
            }
            Surface(shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp), shadowElevation = 12.dp, color = MaterialTheme.colorScheme.surface) {
                Column(Modifier.navigationBarsPadding().padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(if (vm.arrived) "Arrived" else "${fmtTime(vm.remaining / 1.25)} · ${fmtDist(vm.remaining)}", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                            Text(vm.selected?.name ?: "", color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        }
                        IconButton({ vm.updateMuted(!vm.muted) }) {
                            Icon(if (vm.muted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp, if (vm.muted) "Unmute voice" else "Mute voice")
                        }
                        IconButton({ vm.repeatInstruction() }) { Icon(Icons.Default.Replay, "Repeat instruction") }
                        IconButton({ vm.reportBlocked() }) { Icon(Icons.Default.Block, "Path blocked, find another route") }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                        OutlinedButton({ vm.prevStep() }, enabled = vm.stepIdx > 0, modifier = Modifier.height(48.dp)) { Text("Back") }
                        FilledTonalButton({ vm.nextStep() }, Modifier.weight(1f).height(48.dp), enabled = !vm.arrived) { Text("Next step") }
                        Button({ vm.stopNavigation() }, Modifier.height(48.dp), colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)) { Text(if (vm.arrived) "Done" else "End") }
                    }
                }
            }
        }
    }
}
