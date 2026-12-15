package com.ap.app

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import java.util.concurrent.Executors

@Composable
private fun SubScreen(title: String, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                Text(title, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            }
            Column(Modifier.verticalScroll(rememberScrollState()), content = content)
        }
    }
}

@Composable
internal fun FavoritesScreen(vm: AppViewModel) = SubScreen("Favourites & recents", { vm.screen = Screen.HOME }) {
    val favs = vm.favorites.mapNotNull { vm.campus.place(it) }
    val rec = vm.recentPlaces.mapNotNull { vm.campus.place(it) }
    Text("Favourites", Modifier.padding(16.dp, 8.dp), fontWeight = FontWeight.Bold)
    if (favs.isEmpty()) Text("Tap the star on any place to save it here.", Modifier.padding(16.dp, 0.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
    favs.forEach { PlaceRow(it, vm) { vm.open(it) } }
    Row(Modifier.padding(16.dp, 16.dp, 16.dp, 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Recent destinations", Modifier.weight(1f), fontWeight = FontWeight.Bold)
        if (rec.isNotEmpty()) TextButton({ vm.clearRecents() }) { Text("Clear") }
    }
    if (rec.isEmpty()) Text("Places you open will appear here.", Modifier.padding(16.dp, 0.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
    rec.forEach { PlaceRow(it, vm) { vm.open(it) } }
}

@Composable
private fun SettingRow(title: String, sub: String? = null, trailing: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(16.dp, 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title)
            if (sub != null) Text(sub, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        trailing()
    }
}

@Composable
internal fun SettingsScreen(vm: AppViewModel) = SubScreen("Settings", { vm.screen = Screen.HOME }) {
    Text("Navigation", Modifier.padding(16.dp, 8.dp), fontWeight = FontWeight.Bold)
    SettingRow("Accessible routes", "Avoid stairs; use only verified step-free paths") { Switch(vm.accessible, { vm.updateAccessible(it) }) }
    SettingRow("Voice guidance", "Spoken turn-by-turn instructions") { Switch(!vm.muted, { vm.updateMuted(!it) }) }
    Text("Display", Modifier.padding(16.dp, 16.dp, 16.dp, 8.dp), fontWeight = FontWeight.Bold)
    SettingRow("Theme") {
        Row { listOf("Auto", "Light", "Dark").forEachIndexed { i, l -> FilterChip(vm.theme == i, { vm.updateTheme(i) }, label = { Text(l) }, modifier = Modifier.padding(start = 4.dp)) } }
    }
    SettingRow("Large text", "Increase text size across the app") { Switch(vm.largeText, { vm.updateLarge(it) }) }
    SettingRow("OpenStreetMap background", "Needs internet. Off = fully offline campus map") { Switch(vm.osm, { vm.updateOsm(it) }) }
    Text("Help", Modifier.padding(16.dp, 16.dp, 16.dp, 8.dp), fontWeight = FontWeight.Bold)
    SettingRow("About AccessPath") { IconButton({ vm.screen = Screen.ABOUT }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Open") } }
}

@Composable
internal fun AboutScreen(vm: AppViewModel, openUrl: (String) -> Unit) = SubScreen("About AccessPath", { vm.screen = Screen.SETTINGS }) {
    val m = vm.campus.meta
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("AP — AccessPath", fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Text("Version ${BuildConfig.VERSION_NAME}")
        Text("Offline-first campus navigation: outdoor GPS routes, indoor guidance with QR positioning, and accessible routing.")
        HorizontalDivider()
        Text("Campus data", fontWeight = FontWeight.Bold)
        Text("${m.name}\nStatus: ${m.status}   Dataset: ${m.version}")
        if (m.note.isNotBlank()) Text(m.note, fontSize = 13.sp)
        Text("Routes and accessibility flags are only as accurate as the surveyed data. GPS cannot identify rooms; indoor position comes from QR codes or your own confirmation.", fontSize = 13.sp)
        HorizontalDivider()
        Text("Map data © OpenStreetMap contributors (when the background is enabled). Rendering by MapLibre.", fontSize = 13.sp)
        TextButton({ openUrl("https://campustour.sece.ac.in/") }) { Text("Open official SECE 360° campus tour") }
        TextButton({ openUrl("https://github.com/shabhika110107/AP/issues/new") }) { Text("Report an issue or wrong route") }
    }
}

@Composable
internal fun Onboarding(vm: AppViewModel, onGrant: () -> Unit) {
    var page by remember { mutableIntStateOf(0) }
    val pages = listOf(
        Triple(Icons.Default.Map, "Find your way", "Search any building, lab, room or facility on campus and get walking directions."),
        Triple(Icons.Default.QrCodeScanner, "Indoors too", "GPS can't see inside buildings. Scan QR codes at entrances and stairs to place yourself, then follow floor-by-floor guidance."),
        Triple(Icons.Default.Accessible, "Accessible routes", "Choose step-free routes. We only call a path accessible when the campus data verifies it."),
        Triple(Icons.Default.LocationOn, "Allow location", "AP uses your device's real GPS to show where you are and to guide you. Your location stays on your phone."),
    )
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.statusBarsPadding().navigationBarsPadding().padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.weight(1f))
            val (ic, t, d) = pages[page]
            Box(Modifier.size(120.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
                Icon(ic, null, Modifier.size(60.dp), tint = MaterialTheme.colorScheme.primary)
            }
            Spacer(Modifier.height(32.dp))
            Text(t, fontSize = 28.sp, fontWeight = FontWeight.Bold); Spacer(Modifier.height(12.dp))
            Text(d, fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            Spacer(Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pages.indices.forEach { Box(Modifier.size(if (it == page) 24.dp else 8.dp, 8.dp).clip(CircleShape).background(if (it == page) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)) }
            }
            Spacer(Modifier.height(24.dp))
            val last = page == pages.lastIndex
            Button({ if (last) { onGrant(); vm.prefs.onboarded = true; vm.onboarding = false } else page++ }, Modifier.fillMaxWidth().height(54.dp)) { Text(if (last) "Allow location" else "Next") }
            if (last) TextButton({ vm.prefs.onboarded = true; vm.onboarding = false }) { Text("Not now") }
        }
    }
}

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
                Text("Scan AccessPath QR", fontSize = 20.sp, fontWeight = FontWeight.Bold)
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
                Text("Or enter the code printed on the sign", fontSize = 13.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(manual, { manual = it }, Modifier.weight(1f), singleLine = true, label = { Text("Code") })
                    Button({ handle(manual) }, enabled = manual.isNotBlank()) { Text("Use") }
                }
            }
        }
    }
}
