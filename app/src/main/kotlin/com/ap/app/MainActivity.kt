package com.ap.app

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen

/** Everything the UI needs from the platform, so composables stay free of Activity references. */
class Actions(
    val requestLocation: () -> Unit,
    val requestBackground: () -> Unit,
    val requestNotifications: () -> Unit,
    val openAppSettings: () -> Unit,
    val openLocationSettings: () -> Unit,
    val openUrl: (String) -> Unit,
    val share: (String, String) -> Unit,
)

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()
    private lateinit var compass: CompassTracker
    private var holdingLocation = false

    private val fineLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { vm.onPermissionResult() }
    private val bgLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { vm.onPermissionResult() }
    private val notifLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { vm.refreshEnvironment() }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Notifications.ensureChannels(this)
        compass = CompassTracker(this) { vm.heading = it }
        val actions = Actions(
            requestLocation = { fineLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)) },
            requestBackground = { if (Build.VERSION.SDK_INT >= 29) bgLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION) },
            requestNotifications = { if (Build.VERSION.SDK_INT >= 33) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
            openAppSettings = { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))) },
            openLocationSettings = { startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) },
            openUrl = { runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(it))) } },
            share = { title, text ->
                startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, title).putExtra(Intent.EXTRA_TEXT, text), title))
            },
        )
        setContent { ApTheme(vm.theme, vm.largeText) { AppRoot(vm, actions) } }
    }

    override fun onStart() {
        super.onStart()
        vm.refreshEnvironment()
        if (!holdingLocation) { LocationHub.acquire(this); holdingLocation = true }
        compass.start()
        CampusGeofence.register(this, vm.campus)
    }

    override fun onStop() {
        super.onStop()
        // The navigation foreground service holds its own reference, so guidance continues with the screen off.
        if (holdingLocation) { LocationHub.release(); holdingLocation = false }
        compass.stop()
    }
}
