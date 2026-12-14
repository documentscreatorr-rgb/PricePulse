package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Work
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.core.DeliveryLocation
import com.example.core.LocationHelper
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddAddressDetailsDialog(
    currentLocation: DeliveryLocation,
    refreshIntervalMinutes: Int,
    notificationsEnabled: Boolean,
    onRequestGpsCoordinates: suspend () -> Result<Pair<Double, Double>>,
    onSaveLocation: (DeliveryLocation) -> Unit,
    onUpdateRefreshSettings: (Int, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var pinLat by remember(currentLocation) { mutableDoubleStateOf(currentLocation.latitude) }
    var pinLon by remember(currentLocation) { mutableDoubleStateOf(currentLocation.longitude) }
    var mapZoom by remember { mutableFloatStateOf(16.0f) }
    var isDraggingMap by remember { mutableStateOf(false) }

    var resolvedLocation by remember(currentLocation) { mutableStateOf(currentLocation) }
    var isResolvingAddress by remember { mutableStateOf(false) }
    var isFetchingGps by remember { mutableStateOf(false) }
    var gpsError by remember { mutableStateOf<String?>(null) }

    var houseNoAndFloor by remember { mutableStateOf("") }
    var buildingAndBlock by remember { mutableStateOf("") }
    var landmarkAndArea by remember { mutableStateOf("") }
    var selectedLabel by remember { mutableStateOf("Home") }
    var customLabel by remember { mutableStateOf("") }

    var selectedInterval by remember(refreshIntervalMinutes) {
        mutableStateOf(refreshIntervalMinutes.coerceIn(1, 5))
    }
    var alertsEnabled by remember(notificationsEnabled) {
        mutableStateOf(notificationsEnabled)
    }

    var showFullMapChangePicker by remember { mutableStateOf(false) }
    var selectedLayer by remember { mutableStateOf(GoogleMapLayerStyle.DEFAULT) }
    var showGoogleMapsWebSync by remember { mutableStateOf(false) }

    // Reverse geocode whenever the preview map pin moves and settles
    LaunchedEffect(pinLat, pinLon, isDraggingMap) {
        if (isDraggingMap) return@LaunchedEffect
        val latDiff = kotlin.math.abs(pinLat - resolvedLocation.latitude)
        val lonDiff = kotlin.math.abs(pinLon - resolvedLocation.longitude)
        if (latDiff < 0.00005 && lonDiff < 0.00005) return@LaunchedEffect
        isResolvingAddress = true
        delay(350L)
        resolvedLocation = LocationHelper.reverseGeocode(context, pinLat, pinLon)
        isResolvingAddress = false
    }

    if (showFullMapChangePicker) {
        LocationPinPickerDialog(
            initialLocation = resolvedLocation.copy(latitude = pinLat, longitude = pinLon),
            onConfirmLocation = { updated ->
                pinLat = updated.latitude
                pinLon = updated.longitude
                resolvedLocation = updated
                mapZoom = 16.0f
                showFullMapChangePicker = false
            },
            onRequestGpsCoordinates = onRequestGpsCoordinates,
            onDismiss = { showFullMapChangePicker = false }
        )
    }

    if (showGoogleMapsWebSync) {
        GoogleMapsWebPinPickerDialog(
            initialLat = pinLat,
            initialLon = pinLon,
            onCoordinatesPicked = { lat, lon ->
                pinLat = lat
                pinLon = lon
                mapZoom = 16.5f
                showGoogleMapsWebSync = false
            },
            onDismiss = { showGoogleMapsWebSync = false }
        )
    }

    val accentRose = Color(0xFFE91E63)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = false
        )
    ) {
        BackHandler(onBack = onDismiss)

        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.surface
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .imePadding(),
                contentAlignment = Alignment.TopCenter
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 640.dp)
                        .fillMaxSize()
                ) {
                    // Clean Header matching "Add Address Details" reference
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.size(40.dp)
                        ) {
                            IconButton(
                                onClick = onDismiss,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("address_back_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                    contentDescription = "Back",
                                    tint = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                        Spacer(Modifier.width(14.dp))
                        Text(
                            text = "Add Address Details",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    // Scrollable Body
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        // Rounded Interactive Map Card with Movable Pin
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(225.dp)
                                .clip(RoundedCornerShape(20.dp))
                                .border(
                                    width = 1.dp,
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
                                    shape = RoundedCornerShape(20.dp)
                                )
                        ) {
                            val usingGoogleMaps = remember { isGoogleMapsKeyConfigured() }
                            DeliveryGoogleMapCanvas(
                                pinLat = pinLat,
                                pinLon = pinLon,
                                mapZoom = mapZoom,
                                isDragging = isDraggingMap,
                                showDragTooltip = false,
                                layerStyle = selectedLayer,
                                onCoordinatesChange = { lat, lon ->
                                    pinLat = lat
                                    pinLon = lon
                                },
                                onZoomChange = { z -> mapZoom = z },
                                onDraggingChange = { dragging -> isDraggingMap = dragging },
                                modifier = Modifier.fillMaxSize()
                            )

                            // Top-left Google Maps layer toggle (Default / Satellite)
                            MapMiniControlButton(
                                onClick = {
                                    selectedLayer = if (selectedLayer == GoogleMapLayerStyle.DEFAULT) {
                                        GoogleMapLayerStyle.SATELLITE
                                    } else {
                                        GoogleMapLayerStyle.DEFAULT
                                    }
                                },
                                testTag = "preview_toggle_layer",
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Layers,
                                    contentDescription = "Toggle map layer",
                                    tint = if (selectedLayer == GoogleMapLayerStyle.SATELLITE) {
                                        GoogleMapsBlue
                                    } else {
                                        GoogleMapsInk
                                    },
                                    modifier = Modifier.size(18.dp)
                                )
                            }

                            // Top-right button to open exact pin in Google Maps (or sync via live Google Maps Web)
                            Surface(
                                onClick = {
                                    if (!usingGoogleMaps) {
                                        showGoogleMapsWebSync = true
                                    } else {
                                        openCoordinatesInGoogleMaps(
                                            context = context,
                                            latitude = pinLat,
                                            longitude = pinLon,
                                            label = resolvedLocation.area.ifBlank { resolvedLocation.city }
                                        )
                                    }
                                },
                                color = Color(0xF5FFFFFF),
                                shape = RoundedCornerShape(18.dp),
                                shadowElevation = 4.dp,
                                border = BorderStroke(0.5.dp, Color(0x1F000000)),
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(10.dp)
                                    .testTag("preview_open_google_maps")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.OpenInNew,
                                        contentDescription = "Google Maps",
                                        tint = GoogleMapsBlue,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = "Google Maps",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = GoogleMapsInk,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }

                            // Compact Google Maps Zoom + GPS Controls on right edge of preview map
                            Column(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                MapMiniControlButton(
                                    onClick = { mapZoom = (mapZoom + 1f).coerceIn(4f, 20f) },
                                    testTag = "preview_zoom_in"
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Add,
                                        contentDescription = "Zoom in",
                                        tint = GoogleMapsInk,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                MapMiniControlButton(
                                    onClick = { mapZoom = (mapZoom - 1f).coerceIn(4f, 20f) },
                                    testTag = "preview_zoom_out"
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Remove,
                                        contentDescription = "Zoom out",
                                        tint = GoogleMapsInk,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                MapMiniControlButton(
                                    onClick = {
                                        scope.launch {
                                            isFetchingGps = true
                                            gpsError = null
                                            onRequestGpsCoordinates()
                                                .onSuccess { (lat, lon) ->
                                                    pinLat = lat
                                                    pinLon = lon
                                                    mapZoom = 16.5f
                                                }
                                                .onFailure { err ->
                                                    gpsError = err.localizedMessage
                                                }
                                            isFetchingGps = false
                                        }
                                    },
                                    testTag = "preview_gps_recenter"
                                ) {
                                    if (isFetchingGps) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp,
                                            color = GoogleMapsBlue
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Filled.MyLocation,
                                            contentDescription = "Use current GPS",
                                            tint = GoogleMapsBlue,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }

                        if (gpsError != null) {
                            Text(
                                text = gpsError.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }

                        // Pinned Locality Row + "Change" Outlined Button
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top
                        ) {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 10.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.LocationOn,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier
                                        .padding(top = 2.dp)
                                        .size(20.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Column {
                                    if (isResolvingAddress || isDraggingMap) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(14.dp),
                                                strokeWidth = 2.dp
                                            )
                                            Spacer(Modifier.width(8.dp))
                                            Text(
                                                text = if (isDraggingMap) "Moving pin..." else "Updating address...",
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    } else {
                                        Text(
                                            text = resolvedLocation.area.ifBlank { resolvedLocation.city },
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Spacer(Modifier.height(2.dp))
                                        Text(
                                            text = "${resolvedLocation.shortLabel}, ${resolvedLocation.pincode}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }

                            OutlinedButton(
                                onClick = { showFullMapChangePicker = true },
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.2.dp, accentRose),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("change_location_map_button")
                            ) {
                                Text(
                                    text = "Change",
                                    color = accentRose,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        // Dashed Divider matching reference screenshot
                        val dividerColor = MaterialTheme.colorScheme.outlineVariant
                        Canvas(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(1.dp)
                        ) {
                            drawLine(
                                color = dividerColor,
                                start = Offset(0f, 0f),
                                end = Offset(size.width, 0f),
                                strokeWidth = 1.2.dp.toPx(),
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 10f), 0f)
                            )
                        }

                        // "Add address" Form Section
                        Text(
                            text = "Add address",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )

                        val fieldShape = RoundedCornerShape(14.dp)
                        val fieldColors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = accentRose,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
                        )

                        OutlinedTextField(
                            value = houseNoAndFloor,
                            onValueChange = { houseNoAndFloor = it },
                            label = { Text("House No. & Floor *") },
                            placeholder = { Text("e.g. Flat 302, 3rd Floor, Near Main Market") },
                            singleLine = true,
                            shape = fieldShape,
                            colors = fieldColors,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("address_house_input")
                        )

                        OutlinedTextField(
                            value = buildingAndBlock,
                            onValueChange = { buildingAndBlock = it },
                            label = { Text("Building & Block No. (Optional)") },
                            singleLine = true,
                            shape = fieldShape,
                            colors = fieldColors,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("address_building_input")
                        )

                        OutlinedTextField(
                            value = landmarkAndArea,
                            onValueChange = { landmarkAndArea = it },
                            label = { Text("Landmark & Area Name (Optional)") },
                            singleLine = true,
                            shape = fieldShape,
                            colors = fieldColors,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("address_landmark_input")
                        )

                        // "Add address label" Section
                        Text(
                            text = "Add address label",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf("Home", "Work", "Other").forEach { label ->
                                val selected = selectedLabel == label
                                FilterChip(
                                    selected = selected,
                                    onClick = { selectedLabel = label },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = when (label) {
                                                "Home" -> Icons.Filled.Home
                                                "Work" -> Icons.Filled.Work
                                                else -> Icons.Filled.LocationOn
                                            },
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    },
                                    label = { Text(label) },
                                    shape = RoundedCornerShape(12.dp),
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = accentRose.copy(alpha = 0.14f),
                                        selectedLabelColor = accentRose,
                                        selectedLeadingIconColor = accentRose
                                    ),
                                    border = FilterChipDefaults.filterChipBorder(
                                        enabled = true,
                                        selected = selected,
                                        selectedBorderColor = accentRose
                                    )
                                )
                            }
                        }

                        if (selectedLabel == "Other") {
                            OutlinedTextField(
                                value = customLabel,
                                onValueChange = { customLabel = it.take(24) },
                                label = { Text("Custom label (e.g. Parents, Hostel)") },
                                singleLine = true,
                                shape = fieldShape,
                                colors = fieldColors,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        // Compact Live Sync & Alert Settings Card
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = "Live Price Polling Cadence (Max 5 min)",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    listOf(1, 2, 3, 5).forEach { mins ->
                                        FilterChip(
                                            selected = selectedInterval == mins,
                                            onClick = {
                                                selectedInterval = mins
                                                onUpdateRefreshSettings(mins, alertsEnabled)
                                            },
                                            label = { Text("${mins}m") },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Price-drop push notifications",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Switch(
                                        checked = alertsEnabled,
                                        onCheckedChange = { enabled ->
                                            alertsEnabled = enabled
                                            onUpdateRefreshSettings(selectedInterval, enabled)
                                        }
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(10.dp))
                    }

                    // Sticky Bottom "Save Address" Button matching reference screenshot
                    Surface(
                        shadowElevation = 8.dp,
                        color = MaterialTheme.colorScheme.surface
                    ) {
                        Button(
                            onClick = {
                                val effectiveLabel = if (selectedLabel == "Other" && customLabel.isNotBlank()) {
                                    customLabel.trim()
                                } else {
                                    selectedLabel
                                }
                                val detailParts = listOf(
                                    houseNoAndFloor.trim(),
                                    buildingAndBlock.trim(),
                                    landmarkAndArea.trim()
                                ).filter { it.isNotBlank() }

                                val composedArea = when {
                                    detailParts.isNotEmpty() -> {
                                        val prefix = "[$effectiveLabel] ${detailParts.joinToString(", ")}"
                                        val baseArea = resolvedLocation.area.trim()
                                        if (baseArea.isNotBlank() && !prefix.contains(baseArea, ignoreCase = true)) {
                                            "$prefix, $baseArea"
                                        } else {
                                            prefix
                                        }
                                    }
                                    else -> resolvedLocation.area.ifBlank { resolvedLocation.city }
                                }.take(120)

                                onSaveLocation(
                                    resolvedLocation.copy(
                                        area = composedArea,
                                        latitude = pinLat,
                                        longitude = pinLon
                                    )
                                )
                                onDismiss()
                            },
                            enabled = !isDraggingMap && !isResolvingAddress,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = accentRose,
                                contentColor = Color.White
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp)
                                .height(54.dp)
                                .testTag("save_address_button")
                        ) {
                            Text(
                                text = "Save Address",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MapMiniControlButton(
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Surface(
        shape = CircleShape,
        color = Color(0xF5FFFFFF),
        shadowElevation = 4.dp,
        border = BorderStroke(0.5.dp, Color(0x1F000000)),
        modifier = modifier.size(36.dp)
    ) {
        IconButton(
            onClick = onClick,
            modifier = Modifier.testTag(testTag)
        ) {
            content()
        }
    }
}
