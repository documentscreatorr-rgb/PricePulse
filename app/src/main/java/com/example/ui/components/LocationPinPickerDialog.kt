package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.draw.clip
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
    var mapZoom by remember { mutableFloatStateOf(16.5f) }
    var isDraggingMap by remember { mutableStateOf(false) }

    var selectedLayer by remember { mutableStateOf(GoogleMapLayerStyle.DEFAULT) }
    var showLayerMenu by remember { mutableStateOf(false) }
    var showGoogleMapsWebSync by remember { mutableStateOf(false) }

    var resolvedLocation by remember { mutableStateOf(initialLocation) }
    var isResolvingAddress by remember { mutableStateOf(false) }
    var searchInput by remember { mutableStateOf("") }
    var searchSuggestions by remember { mutableStateOf<List<DeliveryLocation>>(emptyList()) }
    var searchError by remember { mutableStateOf<String?>(null) }
    var isSearching by remember { mutableStateOf(false) }
    var isFetchingGps by remember { mutableStateOf(false) }

    val usingNativeGoogleMaps = remember { isGoogleMapsKeyConfigured() }

    // Live search-as-you-type location suggestions
    LaunchedEffect(searchInput) {
        val q = searchInput.trim()
        if (q.length < 2) {
            searchSuggestions = emptyList()
            isSearching = false
            return@LaunchedEffect
        }
        isSearching = true
        delay(240L)
        searchSuggestions = LocationHelper.searchLocationSuggestions(context, q, maxResults = 5)
        isSearching = false
    }

    // Debounced reverse geocoding when pin settles
    LaunchedEffect(pinLat, pinLon, isDraggingMap) {
        if (isDraggingMap) return@LaunchedEffect
        isResolvingAddress = true
        delay(320L)
        resolvedLocation = LocationHelper.reverseGeocode(context, pinLat, pinLon)
        isResolvingAddress = false
    }

    fun selectSearchLocation(found: DeliveryLocation) {
        keyboardController?.hide()
        pinLat = found.latitude
        pinLon = found.longitude
        mapZoom = 16.5f
        resolvedLocation = found
        searchInput = ""
        searchSuggestions = emptyList()
        searchError = null
        showLayerMenu = false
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

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = false
        )
    ) {
        BackHandler {
            if (showLayerMenu) {
                showLayerMenu = false
            } else {
                onDismiss()
            }
        }

        Box(modifier = Modifier.fillMaxSize()) {
            DeliveryGoogleMapCanvas(
                pinLat = pinLat,
                pinLon = pinLon,
                mapZoom = mapZoom,
                isDragging = isDraggingMap,
                showDragTooltip = true,
                layerStyle = selectedLayer,
                onCoordinatesChange = { lat, lon ->
                    pinLat = lat
                    pinLon = lon
                },
                onZoomChange = { z -> mapZoom = z },
                onDraggingChange = { dragging ->
                    isDraggingMap = dragging
                    if (dragging) showLayerMenu = false
                },
                modifier = Modifier.fillMaxSize()
            )

            // Google Maps Floating Pill Search Bar + Quick Category/Hub Chips
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .widthIn(max = 640.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(if (searchSuggestions.isNotEmpty()) 22.dp else 28.dp),
                    color = Color.White,
                    shadowElevation = 6.dp,
                    border = BorderStroke(0.5.dp, Color(0x1F000000)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = onDismiss,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("close_pin_picker_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = "Back",
                                    tint = GoogleMapsInk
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
                                        text = "Search here",
                                        color = GoogleMapsMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(onSearch = { triggerSearch() }),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedTextColor = GoogleMapsInk,
                                    unfocusedTextColor = GoogleMapsInk,
                                    unfocusedBorderColor = Color.Transparent,
                                    focusedBorderColor = Color.Transparent,
                                    focusedContainerColor = Color.Transparent,
                                    unfocusedContainerColor = Color.Transparent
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
                                    Icon(
                                        imageVector = Icons.Filled.Close,
                                        contentDescription = "Clear search",
                                        tint = GoogleMapsMuted
                                    )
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
                                        strokeWidth = 2.dp,
                                        color = GoogleMapsBlue
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Filled.Search,
                                        contentDescription = "Search location",
                                        tint = if (searchInput.isNotBlank()) GoogleMapsBlue else GoogleMapsMuted
                                    )
                                }
                            }
                        }

                        AnimatedVisibility(visible = searchSuggestions.isNotEmpty()) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                HorizontalDivider(color = Color(0x1A000000))
                                searchSuggestions.forEachIndexed { idx, suggestion ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { selectSearchLocation(suggestion) }
                                            .padding(horizontal = 16.dp, vertical = 12.dp)
                                            .testTag("map_suggestion_$idx"),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Surface(
                                            shape = CircleShape,
                                            color = Color(0xFFF1F3F4),
                                            modifier = Modifier.size(32.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = Icons.Filled.LocationOn,
                                                    contentDescription = null,
                                                    tint = GoogleMapsMuted,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                        Spacer(Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = suggestion.area,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.Medium,
                                                color = GoogleMapsInk,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "${suggestion.city} • ${suggestion.pincode}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = GoogleMapsMuted,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    if (idx < searchSuggestions.lastIndex) {
                                        HorizontalDivider(
                                            color = Color(0x14000000),
                                            modifier = Modifier.padding(horizontal = 16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Google Maps style floating pill chips
                if (searchSuggestions.isEmpty()) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(horizontal = 2.dp)
                    ) {
                        if (!usingNativeGoogleMaps) {
                            item {
                                Surface(
                                    onClick = { showGoogleMapsWebSync = true },
                                    shape = RoundedCornerShape(20.dp),
                                    color = GoogleMapsBlue,
                                    shadowElevation = 4.dp,
                                    modifier = Modifier.testTag("open_google_maps_web_chip")
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.LocationOn,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text(
                                            text = "Live Google Maps",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = Color.White,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                        }
                        items(LocationHelper.presetLocations) { preset ->
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = Color.White,
                                shadowElevation = 3.dp,
                                border = BorderStroke(0.5.dp, Color(0x1A000000)),
                                modifier = Modifier.clickable { selectSearchLocation(preset) }
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.LocationOn,
                                        contentDescription = null,
                                        tint = GoogleMapsPinRed,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = "${preset.area}, ${preset.city}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = GoogleMapsInk
                                    )
                                }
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

            // Google Maps Floating Right-Side Controls (Layers, Zoom +/-, My Location)
            Column(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 14.dp),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                GoogleMapsFloatingActionCircle(
                    onClick = { showLayerMenu = !showLayerMenu },
                    testTag = "map_layers_button",
                    containerColor = if (showLayerMenu) Color(0xFFE8F0FE) else Color.White
                ) {
                    Icon(
                        imageVector = Icons.Filled.Layers,
                        contentDescription = "Map layers",
                        tint = if (showLayerMenu || selectedLayer != GoogleMapLayerStyle.DEFAULT) {
                            GoogleMapsBlue
                        } else {
                            GoogleMapsInk
                        },
                        modifier = Modifier.size(22.dp)
                    )
                }

                GoogleMapsLayerMenuCard(
                    visible = showLayerMenu,
                    selectedLayer = selectedLayer,
                    onSelectLayer = { style ->
                        selectedLayer = style
                        showLayerMenu = false
                    }
                )

                GoogleMapsZoomControlPill(
                    onZoomIn = { mapZoom = (mapZoom + 1f).coerceIn(4f, 20f) },
                    onZoomOut = { mapZoom = (mapZoom - 1f).coerceIn(4f, 20f) }
                )

                GoogleMapsFloatingActionCircle(
                    onClick = {
                        scope.launch {
                            isFetchingGps = true
                            searchError = null
                            onRequestGpsCoordinates()
                                .onSuccess { (lat, lon) ->
                                    pinLat = lat
                                    pinLon = lon
                                    mapZoom = 17.0f
                                }
                                .onFailure { err ->
                                    searchError = err.localizedMessage ?: "Unable to fetch GPS."
                                }
                            isFetchingGps = false
                        }
                    },
                    enabled = !isFetchingGps,
                    testTag = "map_recenter_gps_button"
                ) {
                    if (isFetchingGps) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            color = GoogleMapsBlue
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Filled.MyLocation,
                            contentDescription = "My location",
                            tint = GoogleMapsBlue,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }

            // Google Maps Bottom Dropped-Pin Sheet
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .widthIn(max = 640.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Card(
                    shape = RoundedCornerShape(24.dp),
                    elevation = CardDefaults.cardElevation(defaultElevation = 10.dp),
                    colors = CardDefaults.cardColors(containerColor = Color.White)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 12.dp)
                    ) {
                        // Google Maps style sheet drag handle
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterHorizontally)
                                .size(width = 36.dp, height = 4.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFDADCE0))
                        )

                        Spacer(Modifier.height(12.dp))

                        Row(
                            verticalAlignment = Alignment.Top,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = GoogleMapsPinRed.copy(alpha = 0.12f),
                                modifier = Modifier.size(38.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Filled.LocationOn,
                                        contentDescription = null,
                                        tint = GoogleMapsPinRed,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                if (isResolvingAddress || isDraggingMap) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp,
                                            color = GoogleMapsBlue
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            text = if (isDraggingMap) "Move map to place pin..." else "Finding address...",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = GoogleMapsInk,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                } else {
                                    Text(
                                        text = resolvedLocation.area.ifBlank { resolvedLocation.city },
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = GoogleMapsInk,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = "${resolvedLocation.shortLabel}, ${resolvedLocation.pincode}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = GoogleMapsMuted,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = String.format(Locale.US, "%.5f, %.5f", pinLat, pinLon),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = GoogleMapsBlue
                                )
                            }
                        }

                        Spacer(Modifier.height(14.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = {
                                    if (!usingNativeGoogleMaps) {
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
                                shape = RoundedCornerShape(24.dp),
                                border = BorderStroke(1.dp, Color(0xFFDADCE0)),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("picker_open_google_maps")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.OpenInNew,
                                    contentDescription = "Google Maps",
                                    tint = GoogleMapsBlue,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "Google Maps",
                                    color = GoogleMapsBlue,
                                    fontWeight = FontWeight.SemiBold,
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }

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
                                shape = RoundedCornerShape(24.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = GoogleMapsBlue,
                                    contentColor = Color.White
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("confirm_pinned_location_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Check,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("Confirm Pin", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }
}
