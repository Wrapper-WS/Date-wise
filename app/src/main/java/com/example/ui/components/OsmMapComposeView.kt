package com.example.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.LocationOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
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

// Default centre: Abuja, Nigeria (central for Nigeria-first audience)
const val DEFAULT_MAP_LAT = 9.0765
const val DEFAULT_MAP_LNG = 7.3986

private fun ensureOsmConfigured(context: Context) {
    val cfg = Configuration.getInstance()
    cfg.userAgentValue = "DatewiseAndroid/1.0 (Wrapper Web Studio)"
    val baseDir = File(context.cacheDir, "osmdroid").apply { mkdirs() }
    val tileDir = File(baseDir, "tiles").apply { mkdirs() }
    cfg.osmdroidBasePath = baseDir
    cfg.osmdroidTileCache = tileDir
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
        // Soft inverted + dimmed filter so OpenStreetMap blends calmly with Night theme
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

/**
 * Single-pin interactive OpenStreetMap view for creating or editing a Place reminder.
 * Supports long-press to drop pin, dragging the pin, pinch-to-zoom, and a live purple radius circle.
 */
@Composable
fun OsmSinglePinMap(
    latitude: Double?,
    longitude: Double?,
    radiusMeters: Int,
    cameraTarget: Pair<Double, Double>?,
    cameraMoveNonce: Int,
    isDarkTheme: Boolean,
    onPinMoved: (Double, Double) -> Unit,
    onMapCenterChanged: (Double, Double) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentOnPinMoved by rememberUpdatedState(onPinMoved)
    val currentOnCenterChanged by rememberUpdatedState(onMapCenterChanged)

    var mapFailed by remember { mutableStateOf(false) }
    var lastHandledNonce by remember { mutableStateOf(-1) }
    var mapViewRef by remember { mutableStateOf<MapView?>(null) }

    DisposableEffect(lifecycleOwner, mapViewRef) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> mapViewRef?.onResume()
                Lifecycle.Event.ON_PAUSE -> mapViewRef?.onPause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            mapViewRef?.onDetach()
        }
    }

    if (mapFailed) {
        MapLoadFallback(modifier = modifier)
        return
    }

    AndroidView(
        modifier = modifier
            .fillMaxSize()
            .testTag("osm_single_pin_map"),
        factory = { ctx ->
            runCatching {
                ensureOsmConfigured(ctx)
                MapView(ctx).apply {
                    setTileSource(TileSourceFactory.MAPNIK)
                    setMultiTouchControls(true)
                    zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
                    minZoomLevel = 4.0
                    maxZoomLevel = 19.5
                    val startLat = latitude ?: cameraTarget?.first ?: DEFAULT_MAP_LAT
                    val startLng = longitude ?: cameraTarget?.second ?: DEFAULT_MAP_LNG
                    controller.setZoom(if (latitude != null) 16.0 else 12.0)
                    controller.setCenter(GeoPoint(startLat, startLng))
                    applyDarkMapFilter(this, isDarkTheme)
                    mapViewRef = this
                }
            }.getOrElse {
                mapFailed = true
                MapView(ctx)
            }
        },
        update = { mapView ->
            if (mapFailed) return@AndroidView
            runCatching {
                applyDarkMapFilter(mapView, isDarkTheme)

                // Move camera when requested (search selection, "Use where I am now", My place tap)
                if (cameraTarget != null && cameraMoveNonce != lastHandledNonce) {
                    lastHandledNonce = cameraMoveNonce
                    val pt = GeoPoint(cameraTarget.first, cameraTarget.second)
                    mapView.controller.setZoom(16.2)
                    mapView.controller.animateTo(pt)
                }

                val center = mapView.mapCenter
                currentOnCenterChanged(center.latitude, center.longitude)

                // Rebuild overlays cleanly: events listener + purple circle + draggable purple pin
                mapView.overlays.clear()

                val tapOverlay = MapEventsOverlay(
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
                mapView.overlays.add(tapOverlay)

                if (latitude != null && longitude != null) {
                    val pinPoint = GeoPoint(latitude, longitude)

                    val circle = Polygon(mapView).apply {
                        points = Polygon.pointsAsCircle(pinPoint, radiusMeters.toDouble())
                        fillPaint.color = PURPLE_FILL
                        outlinePaint.color = PURPLE_STROKE
                        outlinePaint.strokeWidth = 3f
                    }
                    mapView.overlays.add(circle)

                    val marker = Marker(mapView).apply {
                        position = pinPoint
                        setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                        icon = createPurplePinDrawable(context)
                        isDraggable = true
                        setOnMarkerDragListener(
                            object : Marker.OnMarkerDragListener {
                                override fun onMarkerDrag(m: Marker?) = Unit
                                override fun onMarkerDragStart(m: Marker?) = Unit
                                override fun onMarkerDragEnd(m: Marker?) {
                                    val pos = m?.position ?: return
                                    currentOnPinMoved(pos.latitude, pos.longitude)
                                }
                            },
                        )
                    }
                    mapView.overlays.add(marker)
                }

                mapView.invalidate()
            }.onFailure {
                mapFailed = true
            }
        },
    )
}

/**
 * Multi-pin OpenStreetMap overview showing all active Place reminders with purple pins and circles.
 */
@Composable
fun OsmOverviewMap(
    reminders: List<PlaceReminderEntity>,
    cameraTarget: Pair<Double, Double>?,
    cameraMoveNonce: Int,
    isDarkTheme: Boolean,
    onSelectReminder: (PlaceReminderEntity) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentOnSelect by rememberUpdatedState(onSelectReminder)

    var mapFailed by remember { mutableStateOf(false) }
    var lastHandledNonce by remember { mutableStateOf(-1) }
    var mapViewRef by remember { mutableStateOf<MapView?>(null) }

    DisposableEffect(lifecycleOwner, mapViewRef) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> mapViewRef?.onResume()
                Lifecycle.Event.ON_PAUSE -> mapViewRef?.onPause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            mapViewRef?.onDetach()
        }
    }

    if (mapFailed) {
        MapLoadFallback(modifier = modifier)
        return
    }

    AndroidView(
        modifier = modifier
            .fillMaxSize()
            .testTag("osm_overview_map"),
        factory = { ctx ->
            runCatching {
                ensureOsmConfigured(ctx)
                MapView(ctx).apply {
                    setTileSource(TileSourceFactory.MAPNIK)
                    setMultiTouchControls(true)
                    zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
                    minZoomLevel = 4.0
                    maxZoomLevel = 19.5
                    val first = reminders.firstOrNull()
                    val startLat = cameraTarget?.first ?: first?.latitude ?: DEFAULT_MAP_LAT
                    val startLng = cameraTarget?.second ?: first?.longitude ?: DEFAULT_MAP_LNG
                    controller.setZoom(if (first != null) 13.5 else 11.5)
                    controller.setCenter(GeoPoint(startLat, startLng))
                    applyDarkMapFilter(this, isDarkTheme)
                    mapViewRef = this
                }
            }.getOrElse {
                mapFailed = true
                MapView(ctx)
            }
        },
        update = { mapView ->
            if (mapFailed) return@AndroidView
            runCatching {
                applyDarkMapFilter(mapView, isDarkTheme)

                if (cameraTarget != null && cameraMoveNonce != lastHandledNonce) {
                    lastHandledNonce = cameraMoveNonce
                    mapView.controller.setZoom(15.0)
                    mapView.controller.animateTo(GeoPoint(cameraTarget.first, cameraTarget.second))
                }

                mapView.overlays.clear()
                val pinDrawable = createPurplePinDrawable(context)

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
            }.onFailure {
                mapFailed = true
            }
        },
    )
}

@Composable
fun MapLoadFallback(modifier: Modifier = Modifier) {
    val semantic = DatewiseThemeTokens.semantic
    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        DatewiseCard {
            Column(
                modifier = Modifier.padding(vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.LocationOff,
                    contentDescription = null,
                    tint = semantic.place,
                    modifier = Modifier.size(32.dp),
                )
                Text(
                    text = stringResource(R.string.place_map_failed),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}
