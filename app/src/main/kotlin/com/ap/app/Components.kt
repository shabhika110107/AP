package com.ap.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ap.core.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal fun fmtDist(m: Double) = if (m < 1000) "${Math.round(m / 5.0) * 5} m" else "%.1f km".format(m / 1000)
internal fun fmtTime(s: Double) = Math.max(1, Math.round(s / 60.0)).toString() + " min"
internal fun catLabel(c: Category) = when (c) {
    Category.WASHROOM -> "Washrooms"; Category.CLASSROOM -> "Classrooms"; Category.LAB -> "Labs"; Category.OFFICE -> "Offices"
    else -> c.name.lowercase().replaceFirstChar { it.uppercase() }
}
internal fun catIcon(c: Category): ImageVector = when (c) {
    Category.FOOD -> Icons.Default.Restaurant; Category.LIBRARY -> Icons.Default.LocalLibrary
    Category.PARKING -> Icons.Default.LocalParking; Category.WASHROOM -> Icons.Default.Wc
    Category.EMERGENCY -> Icons.Default.LocalHospital; Category.HOSTEL -> Icons.Default.Hotel
    Category.SPORTS -> Icons.Default.SportsSoccer; Category.ENTRANCE -> Icons.Default.Login
    Category.CLASSROOM -> Icons.Default.MeetingRoom; Category.LAB -> Icons.Default.Science
    Category.AUDITORIUM -> Icons.Default.TheaterComedy; Category.OFFICE -> Icons.Default.Business
    Category.DEPARTMENT -> Icons.Default.School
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
internal fun mediaLabel(k: MediaKind) = when (k) {
    MediaKind.ENTRANCE -> "Entrance"; MediaKind.STAIRS -> "Staircase"; MediaKind.LIFT -> "Lift"; MediaKind.CORRIDOR -> "Corridor"
    MediaKind.JUNCTION -> "Junction"; MediaKind.DESTINATION -> "Destination"; MediaKind.LANDMARK -> "Landmark"; MediaKind.PANORAMA -> "Panorama"
}

/** Decodes a packaged campus photo, downsampled to the target width. Returns null if the file is missing. */
@Composable
internal fun rememberAssetBitmap(path: String, targetWidthPx: Int = 1080): Bitmap? {
    val ctx = LocalContext.current
    val state = produceState<Bitmap?>(null, path) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val full = "media/$path"
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                ctx.assets.open(full).use { BitmapFactory.decodeStream(it, null, opts) }
                var sample = 1
                while (opts.outWidth / (sample * 2) >= targetWidthPx) sample *= 2
                ctx.assets.open(full).use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
            }.getOrNull()
        }
    }
    return state.value
}

/** Real campus photograph. Renders nothing special if the asset is missing: never a stock substitute. */
@Composable
internal fun CampusPhoto(item: MediaItem, modifier: Modifier = Modifier, height: Dp = 180.dp) {
    val bmp = rememberAssetBitmap(item.asset)
    Box(modifier.height(height).clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
        if (bmp != null) {
            Image(bmp.asImageBitmap(), item.caption.ifBlank { mediaLabel(item.kind) }, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC000000)), startY = 120f)))
            Column(Modifier.align(Alignment.BottomStart).padding(14.dp)) {
                Text(mediaLabel(item.kind).uppercase(), color = Color(0xFFF3E6CC), style = MaterialTheme.typography.labelSmall)
                if (item.caption.isNotBlank()) Text(item.caption, color = Color.White, style = MaterialTheme.typography.titleSmall)
            }
        } else {
            Icon(Icons.Default.ImageNotSupported, null, Modifier.align(Alignment.Center), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Horizontally pannable wide image (equirectangular strips and panoramas). Honest pan, not a fake 3D sphere. */
@Composable
internal fun PanoramaPan(asset: String, modifier: Modifier = Modifier) {
    val bmp = rememberAssetBitmap(asset, 3000)
    val scroll = rememberScrollState()
    if (bmp == null) { Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant)); return }
    Image(
        bmp.asImageBitmap(), null, modifier.horizontalScroll(scroll), contentScale = ContentScale.FillHeight,
    )
}

@Composable
internal fun MapButton(icon: ImageVector, desc: String, onClick: () -> Unit, tint: Color = MaterialTheme.colorScheme.onSurface, container: Color = MaterialTheme.colorScheme.surface) {
    Surface(shape = CircleShape, shadowElevation = 6.dp, color = container, modifier = Modifier.size(52.dp).semantics { contentDescription = desc }) {
        IconButton(onClick = onClick, Modifier.fillMaxSize()) { Icon(icon, null, tint = tint) }
    }
}

@Composable
internal fun SheetSurface(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp), shadowElevation = 16.dp, tonalElevation = 0.dp,
        color = MaterialTheme.colorScheme.surface, modifier = modifier.fillMaxWidth(),
    ) {
        Column {
            Box(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 4.dp), contentAlignment = Alignment.Center) {
                Box(Modifier.size(36.dp, 4.dp).clip(CircleShape).background(MaterialTheme.colorScheme.outline))
            }
            content()
        }
    }
}

@Composable
internal fun Chip(text: String, icon: ImageVector? = null, color: Color = MaterialTheme.colorScheme.surfaceVariant, onColor: Color = MaterialTheme.colorScheme.onSurfaceVariant, onClick: (() -> Unit)? = null) {
    Surface(shape = RoundedCornerShape(50), color = color, modifier = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) { Icon(icon, null, Modifier.size(18.dp), tint = onColor); Spacer(Modifier.width(6.dp)) }
            Text(text, color = onColor, style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
    }
}

@Composable
internal fun Banner(text: String, icon: ImageVector, tone: Color, actionLabel: String? = null, onAction: (() -> Unit)? = null, modifier: Modifier = Modifier) {
    Surface(shape = RoundedCornerShape(16.dp), color = tone.copy(alpha = 0.14f), modifier = modifier.fillMaxWidth()) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = tone, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(12.dp))
            Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
            if (actionLabel != null && onAction != null) { Spacer(Modifier.width(8.dp)); TextButton(onAction) { Text(actionLabel, color = tone, fontWeight = FontWeight.Bold) } }
        }
    }
}

@Composable
internal fun SectionTitle(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier.padding(horizontal = 20.dp, vertical = 8.dp), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)

@Composable
internal fun PlaceRow(p: Place, vm: AppViewModel, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
            Icon(catIcon(p.category), null, tint = MaterialTheme.colorScheme.primary)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(p.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(catLabel(p.category), p.building?.let { vm.campus.building(it)?.name ?: it }, if (p.building != null) floorLabel(p.floor) else null).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        if (vm.isFav(p)) Icon(Icons.Default.Star, "Favourite", tint = LocalApExtra.current.gold, modifier = Modifier.size(20.dp))
    }
}

internal fun floorLabel(f: Int) = when (f) { 0 -> "Ground floor"; 1 -> "1st floor"; 2 -> "2nd floor"; 3 -> "3rd floor"; else -> "${f}th floor" }

@Composable
internal fun FloorPicker(vm: AppViewModel, modifier: Modifier = Modifier) {
    val b = vm.campus.building(vm.focusBuilding) ?: return
    if (b.floors.size < 2) return
    Surface(shape = RoundedCornerShape(20.dp), shadowElevation = 6.dp, color = MaterialTheme.colorScheme.surface, modifier = modifier) {
        Column(Modifier.padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(b.name, style = MaterialTheme.typography.labelSmall, modifier = Modifier.widthIn(max = 64.dp).padding(4.dp), maxLines = 2, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
            b.floors.sortedDescending().forEach { f ->
                val sel = vm.floor == f
                Box(
                    Modifier.padding(2.dp).size(48.dp).clip(CircleShape)
                        .background(if (sel) MaterialTheme.colorScheme.primary else Color.Transparent)
                        .clickable { vm.floor = f }.semantics { contentDescription = floorLabel(f) },
                    contentAlignment = Alignment.Center,
                ) { Text(if (f == 0) "G" else "$f", color = if (sel) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.titleMedium) }
            }
        }
    }
}

@Composable
internal fun ScreenScaffold(title: String, onBack: (() -> Unit)?, bottomInset: Boolean = true, content: @Composable ColumnScope.() -> Unit) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.statusBarsPadding().then(if (bottomInset) Modifier.navigationBarsPadding() else Modifier)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (onBack != null) IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } else Spacer(Modifier.width(12.dp))
                Text(title, style = MaterialTheme.typography.headlineSmall)
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), content = content)
        }
    }
}

@Composable
internal fun SwitchRow(title: String, sub: String? = null, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(enabled = enabled) { onChange(!checked) }.padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            if (sub != null) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked, onChange, enabled = enabled)
    }
}

@Composable
internal fun NavRow(title: String, sub: String? = null, icon: ImageVector, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            if (sub != null) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
