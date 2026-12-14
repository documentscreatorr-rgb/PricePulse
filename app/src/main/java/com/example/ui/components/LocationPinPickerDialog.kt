package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.core.DeliveryLocation
import com.example.core.LocationHelper
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun LocationPinPickerDialog(
    initialLocation: DeliveryLocation,
    onConfirmLocation: (DeliveryLocation) -> Unit,
    onRequestGpsCoordinates: suspend () -> Result<Pair<Double, Double>>,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val keyboardController = LocalSoftwareKeyboardController.current

    var pinLat by remember { mutableDoubleStateOf(initialLocation.latitude) }
    var pinLon by remember { mutableDoubleStateOf(initialLocation.longitude) }
    var mapZoom by remember { mutableFloatStateOf(16.0f) }
    var isDraggingMap by remember { mutableStateOf(false) }

    var resolvedLocation by remember { mutableStateOf(initialLocation) }
    var isResolvingAddress by remember { mutableStateOf(false) }
    var searchInput by remember { mutableStateOf("") }
    var searchSuggestions by remember { mutableStateOf<List<DeliveryLocation>>(emptyList()) }
    var searchError by remember { mutableStateOf<String?>(null) }
    var isSearching by remember { mutableStateOf(false) }
    var isFetchingGps by remember { mutableStateOf(false) }

    val accentRose = Color(0xFFE91E63)

    // Live search-as-you-type location suggestions
    LaunchedEffect(searchInput) {
        val q = searchInput.trim()
        if (q.length < 2) {
            searchSuggestions = emptyList()
            isSearching = false
            return@LaunchedEffect
        }
        isSearching = true
        delay(260L)
        searchSuggestions = LocationHelper.searchLocationSuggestions(context, q, maxResults = 5)
        isSearching = false
    }

    // Debounced reverse geocoding when pin settles
    LaunchedEffect(pinLat, pinLon, isDraggingMap) {
        if (isDraggingMap) return@LaunchedEffect
        isResolvingAddress = true
        delay(350L)
        resolvedLocation = LocationHelper.reverseGeocode(context, pinLat, pinLon)
        isResolvingAddress = false
    }

    fun selectSearchLocation(found: DeliveryLocation) {
        keyboardController?.hide()
        pinLat = found.latitude
        pinLon = found.longitude
        mapZoom = 16.2f
        resolvedLocation = found
        searchInput = ""
        searchSuggestions = emptyList()
        searchError = null
    }

    fun triggerSearch() {
        val q = searchInput.trim()
        if (q.isBlank()) return
        keyboardController?.hide()
        searchError = null
        scope.launch {
            isSearching = true
            LocationHelper.forwardGeocode(context, q)
                .onSuccess { found -> selectSearchLocation(found) }
                .onFailure { err ->
                    searchError = err.localizedMessage ?: "Location not found."
                }
            isSearching = false
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = false
        )
    ) {
        BackHandler(onBack = onDismiss)

        val usingGoogleMaps = remember { isGoogleMapsKeyConfigured() }

        Box(modifier = Modifier.fillMaxSize()) {
            DeliveryGoogleMapCanvas(
                pinLat = pinLat,
                pinLon = pinLon,
                mapZoom = mapZoom,
                isDragging = isDraggingMap,
                showDragTooltip = true,
                onCoordinatesChange = { lat, lon ->
                    pinLat = lat
                    pinLon = lon
                },
                onZoomChange = { z -> mapZoom = z },
                onDraggingChange = { dragging -> isDraggingMap = dragging },
                modifier = Modifier.fillMaxSize()
            )

            // Top Search Bar + Live Suggestions + Quick Hubs Overlay
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .widthIn(max = 640.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    elevation = CardDefaults.cardElevation(defaultElevation = 6.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = onDismiss,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("close_pin_picker_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                    contentDescription = "Back"
                                )
                            }
                            OutlinedTextField(
                                value = searchInput,
                                onValueChange = {
                                    searchInput = it
                                    searchError = null
                                },
                                placeholder = {
                                    Text(
                                        text = "Search area, street or pincode...",
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(onSearch = { triggerSearch() }),
                                colors = OutlinedTextFieldDefaults.colors(
                                    unfocusedBorderColor = Color.Transparent,
                                    focusedBorderColor = Color.Transparent
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("map_search_input")
                            )
                            if (searchInput.isNotEmpty()) {
                                IconButton(
                                    onClick = {
                                        searchInput = ""
                                        searchSuggestions = emptyList()
                                    },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(Icons.Filled.Close, contentDescription = "Clear search")
                                }
                            }
                            IconButton(
                                onClick = { triggerSearch() },
                                enabled = !isSearching && searchInput.isNotBlank(),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("map_search_submit_button")
                            ) {
                                if (isSearching) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Filled.Search,
                                        contentDescription = "Search location"
                                    )
                                }
                            }
                        }

                        AnimatedVisibility(visible = searchSuggestions.isNotEmpty()) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                searchSuggestions.forEachIndexed { idx, suggestion ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { selectSearchLocation(suggestion) }
                                            .padding(horizontal = 16.dp, vertical = 12.dp)
                                            .testTag("map_suggestion_$idx"),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.LocationOn,
                                            contentDescription = null,
                                            tint = accentRose,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(Modifier.width(10.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = suggestion.area,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "${suggestion.city} • ${suggestion.pincode}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    if (idx < searchSuggestions.lastIndex) {
                                        HorizontalDivider(
                                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                                            modifier = Modifier.padding(horizontal = 16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (searchSuggestions.isEmpty()) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(horizontal = 2.dp)
                    ) {
                        items(LocationHelper.presetLocations) { preset ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                                shadowElevation = 3.dp,
                                modifier = Modifier.clickable { selectSearchLocation(preset) }
                            ) {
                                Text(
                                    text = "${preset.area} (${preset.city})",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                )
                            }
                        }
                    }
                }

                if (searchError != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(12.dp),
                        shadowElevation = 4.dp
                    ) {
                        Text(
                            text = searchError.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                        )
                    }
                }
            }

            // Right-side Map Controls (Zoom +, Zoom -, Recenter GPS)
            Column(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalIconButton(
                    onClick = { mapZoom = (mapZoom + 1f).coerceIn(4f, 18f) },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("map_zoom_in_button")
                ) {
                    Icon(Icons.Filled.Add, contentDescription = "Zoom in")
                }
                FilledTonalIconButton(
                    onClick = { mapZoom = (mapZoom - 1f).coerceIn(4f, 18f) },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("map_zoom_out_button")
                ) {
                    Icon(Icons.Filled.Remove, contentDescription = "Zoom out")
                }
                FilledTonalIconButton(
                    onClick = {
                        scope.launch {
                            isFetchingGps = true
                            searchError = null
                            onRequestGpsCoordinates()
                                .onSuccess { (lat, lon) ->
                                    pinLat = lat
                                    pinLon = lon
                                    mapZoom = 16.2f
                                }
                                .onFailure { err ->
                                    searchError = err.localizedMessage ?: "Unable to fetch GPS."
                                }
                            isFetchingGps = false
                        }
                    },
                    enabled = !isFetchingGps,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("map_recenter_gps_button")
                ) {
                    if (isFetchingGps) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(
                            Icons.Filled.MyLocation,
                            contentDescription = "Center on current GPS",
                            tint = accentRose
                        )
                    }
                }
            }

            // Bottom Pinned Address Confirmation Card
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .widthIn(max = 640.dp)
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (!usingGoogleMaps) {
                    Surface(
                        color = Color(0xCCFFFFFF),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.align(Alignment.End)
                    ) {
                        Text(
                            text = "Add MAPS_API_KEY for live Google Maps • © OSM",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFF1F2937),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }

                Card(
                    shape = RoundedCornerShape(22.dp),
                    elevation = CardDefaults.cardElevation(defaultElevation = 8.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "PINNED DELIVERY POINT",
                                style = MaterialTheme.typography.labelSmall,
                                color = accentRose,
                                fontWeight = FontWeight.Bold
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = String.format(Locale.US, "%.4f, %.4f", pinLat, pinLon),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Surface(
                                    onClick = {
                                        openCoordinatesInGoogleMaps(
                                            context = context,
                                            latitude = pinLat,
                                            longitude = pinLon,
                                            label = resolvedLocation.area.ifBlank { resolvedLocation.city }
                                        )
                                    },
                                    shape = RoundedCornerShape(8.dp),
                                    color = Color(0x1A1A73E8),
                                    modifier = Modifier.testTag("picker_open_google_maps")
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.OpenInNew,
                                            contentDescription = "Open in Google Maps",
                                            tint = Color(0xFF1A73E8),
                                            modifier = Modifier.size(13.dp)
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text(
                                            text = "Maps",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color(0xFF1A73E8),
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(Modifier.height(8.dp))

                        if (isResolvingAddress || isDraggingMap) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = accentRose
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = if (isDraggingMap) "Move pin to exact spot..." else "Resolving nearest address & pincode...",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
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
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Spacer(Modifier.height(14.dp))

                        Button(
                            onClick = {
                                onConfirmLocation(
                                    resolvedLocation.copy(
                                        latitude = pinLat,
                                        longitude = pinLon
                                    )
                                )
                            },
                            enabled = !isDraggingMap && !isResolvingAddress,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = accentRose,
                                contentColor = Color.White
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("confirm_pinned_location_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Check,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Confirm Location", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}
