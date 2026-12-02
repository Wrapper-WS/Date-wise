package com.example.ui.components

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.view.MotionEvent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.data.local.PlaceReminderEntity
import com.example.ui.theme.DatewiseThemeTokens
import org.osmdroid.config.Configuration
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.events.MapListener
import org.osmdroid.events.ScrollEvent
import org.osmdroid.events.ZoomEvent
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polygon
import java.io.File
import android.graphics.Color as AndroidColor

private const val PURPLE_HEX = 0xFF9B7BEA.toInt()
private const val PURPLE_FILL = 0x309B7BEA
private const val PURPLE_STROKE = 0xCC9B7BEA.toInt()

// Default centre: Abuja, Nigeria
const val DEFAULT_MAP_LAT = 9.0765
const val DEFAULT_MAP_LNG = 7.3986
const val DEFAULT_MAP_ZOOM = 12.0
const val FOCUSED_MAP_ZOOM = 16.0

private const val TILE_CACHE_MAX_BYTES = 200L * 1024L * 1024L // 200 MB
private const val TILE_CACHE_TRIM_BYTES = 160L * 1024L * 1024L // 160 MB

/**
 * Plain mutable holder for current map center so panning the map never triggers Compose recompositions.
 */
class MapCenterHolder(
    var lat: Double = DEFAULT_MAP_LAT,
    var lng: Double = DEFAULT_MAP_LNG,
)

private var osmConfigured = false

@Synchronized
private fun ensureOsmConfigured(context: Context) {
    val appCtx = context.applicationContext
    val cfg = Configuration.getInstance()
    if (!osmConfigured) {
        cfg.load(appCtx, appCtx.getSharedPreferences("osmdroid_prefs", Context.MODE_PRIVATE))
        osmConfigured = true
    }
    // Always enforce package-name User-Agent and private cache folder before MapView creation
    cfg.userAgentValue = appCtx.packageName
    val baseDir = File(appCtx.cacheDir, "osmdroid").apply { mkdirs() }
    val tileDir = File(baseDir, "tiles").apply { mkdirs() }
    cfg.osmdroidBasePath = baseDir
    cfg.osmdroidTileCache = tileDir
    cfg.tileFileSystemCacheMaxBytes = TILE_CACHE_MAX_BYTES
    cfg.tileFileSystemCacheTrimBytes = TILE_CACHE_TRIM_BYTES
}

private fun createPurplePinDrawable(context: Context): Drawable {
    val density = context.resources.displayMetrics.density
    val widthPx = (36 * density).toInt().coerceAtLeast(36)
    val heightPx = (44 * density).toInt().coerceAtLeast(44)
    val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)

    val cx = widthPx / 2f
    val circleRadius = widthPx * 0.36f
    val circleCy = circleRadius + 2 * density

    val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = PURPLE_HEX
        style = Paint.Style.FILL
    }
    val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.WHITE
        style = Paint.Style.STROKE
        strokeWidth = 2.2f * density
    }

    val pinPath = Path().apply {
        addCircle(cx, circleCy, circleRadius, Path.Direction.CW)
        moveTo(cx - circleRadius * 0.65f, circleCy + circleRadius * 0.55f)
        lineTo(cx, heightPx - 2f * density)
        lineTo(cx + circleRadius * 0.65f, circleCy + circleRadius * 0.55f)
        close()
    }
    canvas.drawPath(pinPath, fillPaint)
    canvas.drawCircle(cx, circleCy, circleRadius, strokePaint)

    val innerDot = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.WHITE
        style = Paint.Style.FILL
    }
    canvas.drawCircle(cx, circleCy, circleRadius * 0.35f, innerDot)

    return BitmapDrawable(context.resources, bitmap)
}

private fun applyDarkMapFilter(mapView: MapView, isDark: Boolean) {
    val tilesOverlay = mapView.overlayManager.tilesOverlay
    if (isDark) {
        val matrix = ColorMatrix(
            floatArrayOf(
                -0.82f, 0f, 0f, 0f, 220f,
                0f, -0.82f, 0f, 0f, 224f,
                0f, 0f, -0.78f, 0f, 232f,
                0f, 0f, 0f, 1f, 0f,
            ),
        )
        tilesOverlay.setColorFilter(ColorMatrixColorFilter(matrix))
    } else {
        tilesOverlay.setColorFilter(null)
    }
}

@SuppressLint("ClickableViewAccessibility")
@Composable
private fun rememberConfiguredMapView(
    initialLat: Double,
    initialLng: Double,
    initialZoom: Double,
    isDarkTheme: Boolean,
): MapView {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val mapView = remember(context) {
        ensureOsmConfigured(context)
        MapView(context).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
            isTilesScaledToDpi = true
            minZoomLevel = 4.0
            maxZoomLevel = 19.5
            controller.setZoom(initialZoom)
            controller.setCenter(GeoPoint(initialLat, initialLng))
            applyDarkMapFilter(this, isDarkTheme)

            // Keep pinch, drag, and tap-and-hold strictly inside the map
            setOnTouchListener { v, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN,
                    MotionEvent.ACTION_MOVE,
                    MotionEvent.ACTION_POINTER_DOWN,
                    -> v.parent?.requestDisallowInterceptTouchEvent(true)
                    MotionEvent.ACTION_UP,
                    MotionEvent.ACTION_CANCEL,
                    -> v.parent?.requestDisallowInterceptTouchEvent(false)
                }
                false
            }
        }
    }

    LaunchedEffect(isDarkTheme) {
        applyDarkMapFilter(mapView, isDarkTheme)
        mapView.invalidate()
    }

    DisposableEffect(lifecycleOwner, mapView) {
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            mapView.onResume()
        }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            mapView.onPause()
            mapView.onDetach()
        }
    }

    return mapView
}

@Composable
private fun rememberIsOnline(): Boolean {
    val context = LocalContext.current
    val cm = remember(context) {
        context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    }

    fun checkNow(): Boolean {
        val active = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(active) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    var online by remember { mutableStateOf(checkNow()) }

    DisposableEffect(cm) {
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                online = true
            }

            override fun onLost(network: Network) {
                online = checkNow()
            }

            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                online = networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            }
        }
        runCatching { cm.registerDefaultNetworkCallback(callback) }
        onDispose {
            runCatching { cm.unregisterNetworkCallback(callback) }
        }
    }

    return online
}

@Composable
private fun MapOfflineNoticePill(
    modifier: Modifier = Modifier,
) {
    val semantic = DatewiseThemeTokens.semantic
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
        border = BorderStroke(1.dp, semantic.cardBorder),
        modifier = modifier.testTag("map_offline_notice"),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.WifiOff,
                contentDescription = null,
                tint = semantic.headsUp,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = stringResource(R.string.place_map_offline_short),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

/**
 * Single-pin interactive OpenStreetMap view for creating or editing a Place reminder.
 * Created once and never recreated on redraws; moves camera only on explicit cameraMoveNonce updates.
 */
@Composable
fun OsmSinglePinMap(
    latitude: Double?,
    longitude: Double?,
    radiusMeters: Int,
    cameraTarget: Pair<Double, Double>?,
    cameraZoom: Double,
    cameraMoveNonce: Int,
    isDarkTheme: Boolean,
    centerHolder: MapCenterHolder,
    onPinMoved: (Double, Double) -> Unit,
    offlineBannerTopPadding: Dp = 120.dp,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val isOnline = rememberIsOnline()
    val currentOnPinMoved by rememberUpdatedState(onPinMoved)

    val initialLat = remember { latitude ?: cameraTarget?.first ?: DEFAULT_MAP_LAT }
    val initialLng = remember { longitude ?: cameraTarget?.second ?: DEFAULT_MAP_LNG }
    val initialZoom = remember { if (latitude != null) FOCUSED_MAP_ZOOM else DEFAULT_MAP_ZOOM }

    val mapView = rememberConfiguredMapView(
        initialLat = initialLat,
        initialLng = initialLng,
        initialZoom = initialZoom,
        isDarkTheme = isDarkTheme,
    )

    val pinDrawable = remember(context) { createPurplePinDrawable(context) }

    // Persistent overlay objects so we never clear & rebuild everything on unrelated recompositions
    val circleOverlay = remember(mapView) {
        Polygon(mapView).apply {
            fillPaint.color = PURPLE_FILL
            outlinePaint.color = PURPLE_STROKE
            outlinePaint.strokeWidth = 3f
        }
    }

    // Track current radius for live drag circle updates without reattaching listeners
    val currentRadiusRef = remember { mutableStateOf(radiusMeters) }
    currentRadiusRef.value = radiusMeters

    val markerOverlay = remember(mapView) {
        Marker(mapView).apply {
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
            icon = pinDrawable
            isDraggable = true
            setOnMarkerDragListener(
                object : Marker.OnMarkerDragListener {
                    override fun onMarkerDragStart(m: Marker?) = Unit
                    override fun onMarkerDrag(m: Marker?) {
                        val pos = m?.position ?: return
                        circleOverlay.points = Polygon.pointsAsCircle(pos, currentRadiusRef.value.toDouble())
                        mapView.invalidate()
                    }

                    override fun onMarkerDragEnd(m: Marker?) {
                        val pos = m?.position ?: return
                        currentOnPinMoved(pos.latitude, pos.longitude)
                    }
                },
            )
        }
    }

    // Attach tap-and-hold overlay and silent map center listener once
    DisposableEffect(mapView) {
        val eventsOverlay = MapEventsOverlay(
            object : MapEventsReceiver {
                override fun singleTapConfirmedHelper(p: GeoPoint?): Boolean = false
                override fun longPressHelper(p: GeoPoint?): Boolean {
                    if (p != null) {
                        currentOnPinMoved(p.latitude, p.longitude)
                    }
                    return true
                }
            },
        )
        if (!mapView.overlays.contains(eventsOverlay)) {
            mapView.overlays.add(0, eventsOverlay)
        }

        val listener = object : MapListener {
            override fun onScroll(event: ScrollEvent?): Boolean {
                val c = mapView.mapCenter
                centerHolder.lat = c.latitude
                centerHolder.lng = c.longitude
                return false
            }

            override fun onZoom(event: ZoomEvent?): Boolean {
                val c = mapView.mapCenter
                centerHolder.lat = c.latitude
                centerHolder.lng = c.longitude
                return false
            }
        }
        mapView.addMapListener(listener)

        onDispose {
            mapView.removeMapListener(listener)
            mapView.overlays.remove(eventsOverlay)
        }
    }

    // Move camera ONLY when explicitly requested (search, chip, Use where I am now, locate, or initial last-known)
    LaunchedEffect(cameraMoveNonce) {
        val target = cameraTarget
        if (cameraMoveNonce > 0 && target != null) {
            val pt = GeoPoint(target.first, target.second)
            mapView.controller.setZoom(cameraZoom)
            mapView.controller.animateTo(pt)
            centerHolder.lat = target.first
            centerHolder.lng = target.second
        }
    }

    // Update pin & circle ONLY when pin coordinates or radius change
    LaunchedEffect(latitude, longitude, radiusMeters) {
        if (latitude != null && longitude != null) {
            val pt = GeoPoint(latitude, longitude)
            circleOverlay.points = Polygon.pointsAsCircle(pt, radiusMeters.toDouble())
            markerOverlay.position = pt
            if (!mapView.overlays.contains(circleOverlay)) {
                mapView.overlays.add(circleOverlay)
            }
            if (!mapView.overlays.contains(markerOverlay)) {
                mapView.overlays.add(markerOverlay)
            }
        } else {
            mapView.overlays.remove(circleOverlay)
            mapView.overlays.remove(markerOverlay)
        }
        mapView.invalidate()
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds(),
    ) {
        AndroidView(
            modifier = Modifier
                .fillMaxSize()
                .testTag("osm_single_pin_map"),
            factory = { mapView },
            update = { /* All updates handled by targeted LaunchedEffects — zero redraw churn */ },
        )

        if (!isOnline) {
            MapOfflineNoticePill(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = offlineBannerTopPadding, start = 16.dp, end = 16.dp),
            )
        }
    }
}

/**
 * Multi-pin OpenStreetMap overview showing all active Place reminders with purple pins and circles.
 * Created once and never recreated on redraws; moves camera only on explicit cameraMoveNonce updates.
 */
@Composable
fun OsmOverviewMap(
    reminders: List<PlaceReminderEntity>,
    cameraTarget: Pair<Double, Double>?,
    cameraZoom: Double,
    cameraMoveNonce: Int,
    isDarkTheme: Boolean,
    onSelectReminder: (PlaceReminderEntity) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val isOnline = rememberIsOnline()
    val currentOnSelect by rememberUpdatedState(onSelectReminder)

    val initialLat = remember { cameraTarget?.first ?: DEFAULT_MAP_LAT }
    val initialLng = remember { cameraTarget?.second ?: DEFAULT_MAP_LNG }
    val initialZoom = remember { if (cameraTarget != null) cameraZoom else DEFAULT_MAP_ZOOM }

    val mapView = rememberConfiguredMapView(
        initialLat = initialLat,
        initialLng = initialLng,
        initialZoom = initialZoom,
        isDarkTheme = isDarkTheme,
    )

    val pinDrawable = remember(context) { createPurplePinDrawable(context) }

    // Move camera ONLY when explicitly requested
    LaunchedEffect(cameraMoveNonce) {
        val target = cameraTarget
        if (cameraMoveNonce > 0 && target != null) {
            mapView.controller.setZoom(cameraZoom)
            mapView.controller.animateTo(GeoPoint(target.first, target.second))
        }
    }

    // Update reminder pins & circles ONLY when the active reminders list changes
    LaunchedEffect(reminders) {
        mapView.overlays.clear()
        reminders.forEach { reminder ->
            val pt = GeoPoint(reminder.latitude, reminder.longitude)
            val circle = Polygon(mapView).apply {
                points = Polygon.pointsAsCircle(pt, reminder.radiusMeters.toDouble())
                fillPaint.color = PURPLE_FILL
                outlinePaint.color = PURPLE_STROKE
                outlinePaint.strokeWidth = 2.5f
            }
            mapView.overlays.add(circle)

            val marker = Marker(mapView).apply {
                position = pt
                title = reminder.name
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                icon = pinDrawable
                setOnMarkerClickListener { _, _ ->
                    currentOnSelect(reminder)
                    true
                }
            }
            mapView.overlays.add(marker)
        }
        mapView.invalidate()
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds(),
    ) {
        AndroidView(
            modifier = Modifier
                .fillMaxSize()
                .testTag("osm_overview_map"),
            factory = { mapView },
            update = { /* All updates handled by targeted LaunchedEffects */ },
        )

        if (!isOnline) {
            MapOfflineNoticePill(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(top = 12.dp, start = 16.dp, end = 72.dp),
            )
        }
    }
}
