package com.ap.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.core.content.ContextCompat

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()
    private lateinit var loc: LocationTracker
    private lateinit var compass: CompassTracker

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        loc = LocationTracker(this) { vm.onFix(it) }
        compass = CompassTracker(this) { vm.heading = it }
        vm.permissionGranted = hasLocation()
        setContent {
            val dark = when (vm.theme) { 1 -> false; 2 -> true; else -> isSystemInDarkTheme() }
            val scheme = if (dark) darkColorScheme(
                primary = Color(0xFF8AB4F8), onPrimary = Color(0xFF062E6F), surface = Color(0xFF1B1F27),
                background = Color(0xFF14181F), surfaceVariant = Color(0xFF2A303B), primaryContainer = Color(0xFF0842A0),
            ) else lightColorScheme(
                primary = Color(0xFF0B57D0), surface = Color.White, background = Color(0xFFF6F8FB),
                surfaceVariant = Color(0xFFE9EEF6), primaryContainer = Color(0xFFD3E3FD),
            )
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, if (vm.largeText) 1.3f else d.fontScale)) {
                MaterialTheme(colorScheme = scheme) {
                    AppRoot(
                        vm, dark,
                        requestLocation = { startLocation() },
                        openUrl = { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(it))) },
                    )
                }
            }
        }
    }

    private fun hasLocation() =
        ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun startLocation() {
        vm.permissionGranted = hasLocation()
        if (vm.permissionGranted) { loc.start(); vm.gpsEnabled = loc.gpsEnabled; compass.start() }
    }

    override fun onStart() { super.onStart(); startLocation() }
    override fun onStop() { super.onStop(); if (vm.navRoute == null) { loc.stop(); compass.stop() } }
    override fun onDestroy() { loc.stop(); compass.stop(); super.onDestroy() }
}
