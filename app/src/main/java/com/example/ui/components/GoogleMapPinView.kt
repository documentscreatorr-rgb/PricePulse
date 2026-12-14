package com.example.ui.components

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.util.Log
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.SatelliteAlt
import androidx.compose.material.icons.filled.Terrain
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.BuildConfig
import com.example.core.LocationHelper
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
import org.json.JSONObject
import kotlin.math.abs

private const val MAPS_TAG = "DeliveryGoogleMap"

val GoogleMapsBlue = Color(0xFF1A73E8)
val GoogleMapsPinRed = Color(0xFFEA4335)
val GoogleMapsInk = Color(0xFF202124)
val GoogleMapsMuted = Color(0xFF5F6368)

enum class GoogleMapLayerStyle(
    val label: String,
    val icon: ImageVector,
    val sdkMapType: MapType
) {
    DEFAULT("Default", Icons.Filled.Map, MapType.NORMAL),
    SATELLITE("Satellite", Icons.Filled.SatelliteAlt, MapType.HYBRID),
    TERRAIN("Terrain", Icons.Filled.Terrain, MapType.TERRAIN)
}

fun isGoogleMapsKeyConfigured(): Boolean {
    val key = BuildConfig.MAPS_API_KEY.trim()
    return key.isNotBlank() &&
        !key.equals("YOUR_GOOGLE_MAPS_API_KEY", ignoreCase = true) &&
        !key.startsWith("\${")
}

private fun isAllowedGoogleMapsWebUrl(url: String?): Boolean {
    if (url.isNullOrBlank()) return false
    val parsed = runCatching { Uri.parse(url.trim()) }.getOrNull() ?: return false
    if (!parsed.scheme.equals("https", ignoreCase = true)) return false
    val host = parsed.host?.lowercase()?.trimEnd('.') ?: return false
    return host == "google.com" ||
        host.endsWith(".google.com") ||
        host == "google.co.in" ||
        host.endsWith(".google.co.in") ||
        host == "maps.app.goo.gl"
}

private val GOOGLE_MAPS_AT_COORDS_REGEX = Regex("""@(-?\d+(?:\.\d+)?),(-?\d+(?:\.\d+)?)""")
private val GOOGLE_MAPS_DATA_COORDS_REGEX = Regex("""!3d(-?\d+(?:\.\d+)?)!4d(-?\d+(?:\.\d+)?)""")

internal fun parseCoordinatesFromGoogleMapsUrl(url: String?): Pair<Double, Double>? {
    if (url.isNullOrBlank()) return null
    val dataMatch = GOOGLE_MAPS_DATA_COORDS_REGEX.findAll(url).lastOrNull()
    val match = dataMatch ?: GOOGLE_MAPS_AT_COORDS_REGEX.find(url) ?: return null
    val lat = match.groupValues.getOrNull(1)?.toDoubleOrNull() ?: return null
    val lon = match.groupValues.getOrNull(2)?.toDoubleOrNull() ?: return null
    if (lat !in -85.0..85.0 || lon !in -180.0..180.0) return null
    return lat to lon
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
        Log.w(MAPS_TAG, "Google Maps app intent failed; falling back to web intent", e)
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
    layerStyle: GoogleMapLayerStyle = GoogleMapLayerStyle.DEFAULT,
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
            useSatelliteLayer = layerStyle == GoogleMapLayerStyle.SATELLITE,
            onCoordinatesChange = onCoordinatesChange,
            onZoomChange = onZoomChange,
            onDraggingChange = onDraggingChange,
            modifier = modifier
        )
        return
    }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val hasLocationPerm = remember(context) { LocationHelper.hasLocationPermission(context) }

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

    val mapProperties = remember(layerStyle, hasLocationPerm) {
        MapProperties(
            mapType = layerStyle.sdkMapType,
            isBuildingEnabled = true,
            isIndoorEnabled = true,
            isMyLocationEnabled = hasLocationPerm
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

@Composable
fun GoogleMapsFloatingActionCircle(
    onClick: () -> Unit,
    testTag: String,
    enabled: Boolean = true,
    containerColor: Color = Color.White,
    content: @Composable () -> Unit
) {
    Surface(
        shape = CircleShape,
        color = containerColor,
        shadowElevation = 5.dp,
        border = BorderStroke(0.5.dp, Color(0x22000000)),
        modifier = Modifier.size(44.dp)
    ) {
        IconButton(
            onClick = onClick,
            enabled = enabled,
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag(testTag)
        ) {
            content()
        }
    }
}

@Composable
fun GoogleMapsZoomControlPill(
    onZoomIn: () -> Unit,
    onZoomOut: () -> Unit,
    zoomInTag: String = "map_zoom_in_button",
    zoomOutTag: String = "map_zoom_out_button"
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = Color.White,
        shadowElevation = 5.dp,
        border = BorderStroke(0.5.dp, Color(0x22000000))
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            IconButton(
                onClick = onZoomIn,
                modifier = Modifier
                    .size(42.dp)
                    .testTag(zoomInTag)
            ) {
                Icon(
                    imageVector = Icons.Filled.Add,
                    contentDescription = "Zoom in",
                    tint = GoogleMapsInk,
                    modifier = Modifier.size(20.dp)
                )
            }
            HorizontalDivider(
                color = Color(0x1F000000),
                modifier = Modifier.width(26.dp)
            )
            IconButton(
                onClick = onZoomOut,
                modifier = Modifier
                    .size(42.dp)
                    .testTag(zoomOutTag)
            ) {
                Icon(
                    imageVector = Icons.Filled.Remove,
                    contentDescription = "Zoom out",
                    tint = GoogleMapsInk,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
fun GoogleMapsLayerMenuCard(
    visible: Boolean,
    selectedLayer: GoogleMapLayerStyle,
    onSelectLayer: (GoogleMapLayerStyle) -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(visible = visible, modifier = modifier) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = Color.White,
            shadowElevation = 8.dp,
            border = BorderStroke(0.5.dp, Color(0x22000000))
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                GoogleMapLayerStyle.entries.forEach { style ->
                    val isSelected = style == selectedLayer
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .clickable { onSelectLayer(style) }
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                            .testTag("map_layer_${style.name.lowercase()}")
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (isSelected) GoogleMapsBlue.copy(alpha = 0.14f) else Color(0xFFF1F3F4),
                            border = BorderStroke(
                                width = if (isSelected) 1.8.dp else 1.dp,
                                color = if (isSelected) GoogleMapsBlue else Color(0x22000000)
                            ),
                            modifier = Modifier.size(44.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = style.icon,
                                    contentDescription = style.label,
                                    tint = if (isSelected) GoogleMapsBlue else GoogleMapsMuted,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = style.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isSelected) GoogleMapsBlue else GoogleMapsInk,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                }
            }
        }
    }
}

/**
 * Interactive Google Maps Web pin picker allowing users to pan/search directly inside
 * Google Maps (maps.google.com) even before a MAPS_API_KEY is configured, and sync
 * the pinned @lat,lon coordinates back into PricePulse.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun GoogleMapsWebPinPickerDialog(
    initialLat: Double,
    initialLon: Double,
    onCoordinatesPicked: (Double, Double) -> Unit,
    onDismiss: () -> Unit
) {
    var isLoading by remember { mutableStateOf(true) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var capturedLat by remember { mutableStateOf(initialLat) }
    var capturedLon by remember { mutableStateOf(initialLon) }
    var isReadingCoords by remember { mutableStateOf(false) }

    val initialGoogleMapsUrl = remember(initialLat, initialLon) {
        "https://www.google.com/maps/@$initialLat,$initialLon,17z"
    }

    fun syncCoordsFromCurrentUrl(view: WebView?, onDone: ((Double, Double) -> Unit)? = null) {
        val wv = view ?: return
        wv.evaluateJavascript("window.location.href") { raw ->
            val currentHref = runCatching {
                if (!raw.isNullOrBlank() && raw != "null") {
                    JSONObject("{\"u\":$raw}").optString("u")
                } else {
                    wv.url
                }
            }.getOrNull() ?: wv.url

            val parsed = parseCoordinatesFromGoogleMapsUrl(currentHref)
            if (parsed != null) {
                capturedLat = parsed.first
                capturedLon = parsed.second
                onDone?.invoke(parsed.first, parsed.second)
            } else {
                onDone?.invoke(capturedLat, capturedLon)
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.stopLoading()
            webViewRef?.destroy()
            webViewRef = null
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

        Surface(
            modifier = Modifier.fillMaxSize(),
            color = Color.White
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("close_google_maps_web_picker")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = GoogleMapsInk
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Google Maps",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = GoogleMapsInk
                        )
                        Text(
                            text = "Pan or search on Google Maps, then tap Pin This Location",
                            style = MaterialTheme.typography.labelSmall,
                            color = GoogleMapsMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (isLoading) {
                    LinearProgressIndicator(
                        color = GoogleMapsBlue,
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    HorizontalDivider(color = Color(0x1F000000))
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    AndroidView(
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("google_maps_web_view"),
                        factory = { ctx ->
                            WebView(ctx).apply {
                                CookieManager.getInstance().setAcceptCookie(true)
                                settings.apply {
                                    javaScriptEnabled = true
                                    domStorageEnabled = true
                                    allowFileAccess = false
                                    allowContentAccess = false
                                    javaScriptCanOpenWindowsAutomatically = false
                                    mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                        safeBrowsingEnabled = true
                                    }
                                    useWideViewPort = true
                                    loadWithOverviewMode = true
                                }
                                webViewClient = object : WebViewClient() {
                                    override fun shouldOverrideUrlLoading(
                                        view: WebView?,
                                        request: WebResourceRequest?
                                    ): Boolean {
                                        val nextUrl = request?.url?.toString()
                                        return !isAllowedGoogleMapsWebUrl(nextUrl)
                                    }

                                    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                        isLoading = true
                                    }

                                    override fun onPageFinished(view: WebView?, url: String?) {
                                        isLoading = false
                                        parseCoordinatesFromGoogleMapsUrl(url)?.let { (lat, lon) ->
                                            capturedLat = lat
                                            capturedLon = lon
                                        }
                                    }
                                }
                                webViewRef = this
                                if (isAllowedGoogleMapsWebUrl(initialGoogleMapsUrl)) {
                                    loadUrl(initialGoogleMapsUrl)
                                }
                            }
                        }
                    )

                    // Center target crosshair overlay so user knows exact pinned spot on Google Maps
                    MovableDeliveryPinOverlay(
                        isDragging = false,
                        showDragTooltip = false,
                        modifier = Modifier.align(Alignment.Center)
                    )
                }

                Surface(
                    color = Color.White,
                    shadowElevation = 8.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Button(
                        onClick = {
                            isReadingCoords = true
                            syncCoordsFromCurrentUrl(webViewRef) { lat, lon ->
                                isReadingCoords = false
                                onCoordinatesPicked(lat, lon)
                            }
                        },
                        enabled = !isReadingCoords,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = GoogleMapsBlue,
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                            .height(52.dp)
                            .testTag("confirm_google_maps_web_pin")
                    ) {
                        if (isReadingCoords) {
                            CircularProgressIndicator(
                                color = Color.White,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(18.dp)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Filled.Check,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Pin This Google Maps Location",
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}
