package com.example.ui.components

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.example.BuildConfig
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapProperties
import com.google.maps.android.compose.MapType
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.rememberCameraPositionState
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.abs

private const val MAPS_TAG = "DeliveryGoogleMap"

fun isGoogleMapsKeyConfigured(): Boolean {
    val key = BuildConfig.MAPS_API_KEY.trim()
    return key.isNotBlank() &&
        !key.equals("YOUR_GOOGLE_MAPS_API_KEY", ignoreCase = true) &&
        !key.startsWith("\${")
}

fun openCoordinatesInGoogleMaps(
    context: Context,
    latitude: Double,
    longitude: Double,
    label: String
) {
    val encodedLabel = Uri.encode(label.ifBlank { "Delivery Location" })
    val geoUri = Uri.parse("geo:$latitude,$longitude?q=$latitude,$longitude($encodedLabel)")
    val mapsAppIntent = Intent(Intent.ACTION_VIEW, geoUri).apply {
        setPackage("com.google.android.apps.maps")
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    try {
        if (mapsAppIntent.resolveActivity(context.packageManager) != null) {
            context.startActivity(mapsAppIntent)
            return
        }
    } catch (e: Exception) {
        Log.w(MAPS_TAG, "Google Maps app intent failed; falling back to web/generic intent", e)
    }

    val webUri = Uri.parse("https://www.google.com/maps/search/?api=1&query=$latitude,$longitude")
    val fallbackIntent = Intent(Intent.ACTION_VIEW, webUri).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(fallbackIntent) }
        .onFailure { Log.w(MAPS_TAG, "Unable to open Google Maps link", it) }
}

@Composable
fun DeliveryGoogleMapCanvas(
    pinLat: Double,
    pinLon: Double,
    mapZoom: Float,
    isDragging: Boolean,
    showDragTooltip: Boolean,
    onCoordinatesChange: (Double, Double) -> Unit,
    onZoomChange: (Float) -> Unit,
    onDraggingChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    if (!isGoogleMapsKeyConfigured()) {
        InteractiveMovablePinMap(
            pinLat = pinLat,
            pinLon = pinLon,
            mapZoom = mapZoom,
            isDragging = isDragging,
            showDragTooltip = showDragTooltip,
            onCoordinatesChange = onCoordinatesChange,
            onZoomChange = onZoomChange,
            onDraggingChange = onDraggingChange,
            modifier = modifier
        )
        return
    }

    val scope = rememberCoroutineScope()
    val cameraPositionState = rememberCameraPositionState {
        position = CameraPosition.fromLatLngZoom(LatLng(pinLat, pinLon), mapZoom.coerceIn(4f, 20f))
    }

    // Sync user pan/zoom movement from Google Maps camera back to pin state
    LaunchedEffect(cameraPositionState) {
        snapshotFlow {
            Triple(
                cameraPositionState.isMoving,
                cameraPositionState.position.target,
                cameraPositionState.position.zoom
            )
        }
            .distinctUntilChanged()
            .collect { (moving, target, zoom) ->
                onDraggingChange(moving)
                onCoordinatesChange(target.latitude, target.longitude)
                onZoomChange(zoom.coerceIn(4f, 20f))
            }
    }

    // Animate Google Maps camera when coordinates/zoom change externally (search, GPS, +/- buttons)
    LaunchedEffect(pinLat, pinLon, mapZoom) {
        val currentTarget = cameraPositionState.position.target
        val currentZoom = cameraPositionState.position.zoom
        val latDelta = abs(currentTarget.latitude - pinLat)
        val lonDelta = abs(currentTarget.longitude - pinLon)
        val zoomDelta = abs(currentZoom - mapZoom)
        if (!cameraPositionState.isMoving && (latDelta > 0.00015 || lonDelta > 0.00015 || zoomDelta > 0.35f)) {
            cameraPositionState.animate(
                update = CameraUpdateFactory.newLatLngZoom(
                    LatLng(pinLat, pinLon),
                    mapZoom.coerceIn(4f, 20f)
                ),
                durationMs = 280
            )
        }
    }

    val mapProperties = remember {
        MapProperties(
            mapType = MapType.NORMAL,
            isBuildingEnabled = true,
            isMyLocationEnabled = false
        )
    }
    val mapUiSettings = remember {
        MapUiSettings(
            zoomControlsEnabled = false,
            myLocationButtonEnabled = false,
            compassEnabled = true,
            mapToolbarEnabled = false,
            rotationGesturesEnabled = true,
            scrollGesturesEnabled = true,
            zoomGesturesEnabled = true,
            tiltGesturesEnabled = true
        )
    }

    Box(modifier = modifier) {
        GoogleMap(
            modifier = Modifier
                .fillMaxSize()
                .testTag("google_map_pin_canvas"),
            cameraPositionState = cameraPositionState,
            properties = mapProperties,
            uiSettings = mapUiSettings,
            onMapClick = { latLng ->
                scope.launch {
                    cameraPositionState.animate(
                        update = CameraUpdateFactory.newLatLng(latLng),
                        durationMs = 250
                    )
                }
            }
        )

        MovableDeliveryPinOverlay(
            isDragging = isDragging,
            showDragTooltip = showDragTooltip,
            modifier = Modifier
                .align(Alignment.Center)
                .testTag("movable_location_pin")
        )
    }
}
