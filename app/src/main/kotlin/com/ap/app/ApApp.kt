package com.ap.app

import android.app.Application
import org.maplibre.android.MapLibre

class ApApp : Application() {
    override fun onCreate() { super.onCreate(); MapLibre.getInstance(this) }
}
