package com.example.ui.components

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.core.DeliveryLocation
import com.example.core.LocationHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.util.Collections
import java.util.Locale
import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sinh
import kotlin.math.tan

private object MapTileCache {
    private val cache = object : LruCache<String, ImageBitmap>(110) {}
    private val inFlight: MutableSet<String> = Collections.synchronizedSet(mutableSetOf())

    fun get(key: String): ImageBitmap? = cache.get(key)

    suspend fun fetchIfNeeded(z: Int, x: Int, y: Int): Boolean {
        val key = "$z/$x/$y"
        if (cache.get(key) != null || !inFlight.add(key)) return false
        return try {
            val bitmap = withContext(Dispatchers.IO) {
                val url = URL("https://tile.openstreetmap.org/$z/$x/$y.png")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    connectTimeout = 6_000
                    readTimeout = 6_000
                    setRequestProperty("User-Agent", "PricePulse/1.0 (Android; hyperlocal price tracker)")
                }
                try {
                    if (conn.responseCode == HttpURLConnection.HTTP_OK) {
                        conn.inputStream.use { stream ->
                            BitmapFactory.decodeStream(stream)?.asImageBitmap()
                        }
                    } else {
                        null
                    }
                } finally {
                    conn.disconnect()
                }
            }
            if (bitmap != null) {
                cache.put(key, bitmap)
                true
            } else {
                false
            }
        } catch (_: Exception) {
            false
        } finally {
            inFlight.remove(key)
        }
    }
}

private fun latLonToTileCoords(lat: Double, lon: Double, zoom: Int): Pair<Double, Double> {
    val n = (1 shl zoom).toDouble()
    val clampedLat = lat.coerceIn(-85.0511, 85.0511)
    val latRad = Math.toRadians(clampedLat)
    val x = ((lon + 180.0) / 360.0) * n
    val y = ((1.0 - ln(tan(latRad) + 1.0 / cos(latRad)) / PI) / 2.0) * n
    return x to y
}

private fun tileCoordsToLatLon(tileX: Double, tileY: Double, zoom: Int): Pair<Double, Double> {
    val n = (1 shl zoom).toDouble()
    val lon = (((tileX / n) * 360.0 - 180.0 + 540.0) % 360.0) - 180.0
    val latRad = atan(sinh(PI * (1.0 - 2.0 * (tileY / n))))
    val lat = Math.toDegrees(latRad).coerceIn(-85.0, 85.0)
    return lat to lon
}

@Composable
fun LocationPinPickerDialog(
    initialLocation: DeliveryLocation,
    onConfirmLocation: (DeliveryLocation) -> Unit,
    onRequestGpsCoordinates: suspend () -> Result<Pair<Double, Double>>,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val keyboardController = LocalSoftwareKeyboardController.current

    var pinLat by remember { mutableDoubleStateOf(initialLocation.latitude) }
    var pinLon by remember { mutableDoubleStateOf(initialLocation.longitude) }
    var mapZoom by remember { mutableFloatStateOf(15.2f) }
    var isDraggingMap by remember { mutableStateOf(false) }

    var resolvedLocation by remember { mutableStateOf(initialLocation) }
    var isResolvingAddress by remember { mutableStateOf(false) }
    var searchInput by remember { mutableStateOf("") }
    var searchError by remember { mutableStateOf<String?>(null) }
    var isSearching by remember { mutableStateOf(false) }
    var isFetchingGps by remember { mutableStateOf(false) }

    var mapWidthPx by remember { mutableIntStateOf(0) }
    var mapHeightPx by remember { mutableIntStateOf(0) }
    var tileRevision by remember { mutableIntStateOf(0) }

    val baseTilePx = with(density) { 256.dp.toPx() }

    // Debounced reverse geocoding when pin settles
    LaunchedEffect(pinLat, pinLon, isDraggingMap) {
        if (isDraggingMap) return@LaunchedEffect
        isResolvingAddress = true
        delay(380L)
        val geocoded = LocationHelper.reverseGeocode(context, pinLat, pinLon)
        resolvedLocation = geocoded
        isResolvingAddress = false
    }

    fun applyPanDelta(panDxPx: Float, panDyPx: Float, invertMapPan: Boolean) {
        val tileZ = mapZoom.roundToInt().coerceIn(4, 18)
        val scale = 2.0.pow((mapZoom - tileZ).toDouble()).toFloat()
        val scaledTilePx = (baseTilePx * scale).coerceAtLeast(32f)
        val (cx, cy) = latLonToTileCoords(pinLat, pinLon, tileZ)
        val sign = if (invertMapPan) -1f else 1f
        val nextX = cx + (sign * panDxPx) / scaledTilePx
        val nextY = cy + (sign * panDyPx) / scaledTilePx
        val (nextLat, nextLon) = tileCoordsToLatLon(nextX, nextY, tileZ)
        pinLat = nextLat
        pinLon = nextLon
    }

    fun movePinToTap(tapOffset: Offset) {
        if (mapWidthPx <= 0 || mapHeightPx <= 0) return
        val dx = tapOffset.x - (mapWidthPx / 2f)
        val dy = tapOffset.y - (mapHeightPx / 2f)
        applyPanDelta(dx, dy, invertMapPan = false)
    }

    fun triggerSearch() {
        val q = searchInput.trim()
        if (q.isBlank()) return
        keyboardController?.hide()
        searchError = null
        scope.launch {
            isSearching = true
            LocationHelper.forwardGeocode(context, q)
                .onSuccess { found ->
                    pinLat = found.latitude
                    pinLon = found.longitude
                    mapZoom = 15.5f
                    resolvedLocation = found
                }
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

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
        ) {
            // Interactive Slippy Map Canvas
            val tileZ = mapZoom.roundToInt().coerceIn(4, 18)
            val scale = 2.0.pow((mapZoom - tileZ).toDouble()).toFloat()
            val scaledTilePx = baseTilePx * scale
            val (centerTileX, centerTileY) = latLonToTileCoords(pinLat, pinLon, tileZ)

            LaunchedEffect(centerTileX.roundToInt(), centerTileY.roundToInt(), tileZ, mapWidthPx, mapHeightPx) {
                if (mapWidthPx <= 0 || mapHeightPx <= 0) return@LaunchedEffect
                val centerX = mapWidthPx / 2f
                val centerY = mapHeightPx / 2f
                val maxTiles = 1 shl tileZ
                val minTx = floor(centerTileX - centerX / scaledTilePx).toInt()
                val maxTx = ceil(centerTileX + centerX / scaledTilePx).toInt()
                val minTy = floor(centerTileY - centerY / scaledTilePx).toInt()
                val maxTy = ceil(centerTileY + centerY / scaledTilePx).toInt()
                for (tx in minTx..maxTx) {
                    val wrappedTx = ((tx % maxTiles) + maxTiles) % maxTiles
                    for (ty in minTy..maxTy) {
                        if (ty < 0 || ty >= maxTiles) continue
                        val key = "$tileZ/$wrappedTx/$ty"
                        if (MapTileCache.get(key) == null) {
                            launch {
                                if (MapTileCache.fetchIfNeeded(tileZ, wrappedTx, ty)) {
                                    tileRevision++
                                }
                            }
                        }
                    }
                }
            }

            val mapBgColor = Color(0xFF10241D)
            val gridLineColor = Color(0xFF1D3E32)

            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .onSizeChanged { sz ->
                        mapWidthPx = sz.width
                        mapHeightPx = sz.height
                    }
                    .pointerInput(Unit) {
                        detectTapGestures { offset ->
                            movePinToTap(offset)
                        }
                    }
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoomChange, _ ->
                            isDraggingMap = true
                            if (zoomChange != 1f) {
                                val deltaZoom = (ln(zoomChange.toDouble()) / ln(2.0)).toFloat()
                                mapZoom = (mapZoom + deltaZoom).coerceIn(4f, 18f)
                            }
                            if (pan != Offset.Zero) {
                                applyPanDelta(pan.x, pan.y, invertMapPan = true)
                            }
                        }
                    }
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Final)
                                val anyPressed = event.changes.any { it.pressed }
                                if (!anyPressed && isDraggingMap) {
                                    isDraggingMap = false
                                }
                            }
                        }
                    }
                    .testTag("interactive_pin_map")
            ) {
                val rev = tileRevision
                if (rev < 0) return@Canvas

                drawRect(color = mapBgColor)

                val centerX = size.width / 2f
                val centerY = size.height / 2f
                val maxTiles = 1 shl tileZ

                val minTx = floor(centerTileX - centerX / scaledTilePx).toInt()
                val maxTx = ceil(centerTileX + centerX / scaledTilePx).toInt()
                val minTy = floor(centerTileY - centerY / scaledTilePx).toInt()
                val maxTy = ceil(centerTileY + centerY / scaledTilePx).toInt()
                val tileDrawSize = ceil(scaledTilePx).toInt() + 1

                for (tx in minTx..maxTx) {
                    val wrappedTx = ((tx % maxTiles) + maxTiles) % maxTiles
                    val left = centerX + ((tx - centerTileX) * scaledTilePx).toFloat()
                    for (ty in minTy..maxTy) {
                        if (ty < 0 || ty >= maxTiles) continue
                        val top = centerY + ((ty - centerTileY) * scaledTilePx).toFloat()
                        val key = "$tileZ/$wrappedTx/$ty"
                        val cached = MapTileCache.get(key)
                        if (cached != null) {
                            drawImage(
                                image = cached,
                                dstOffset = IntOffset(left.roundToInt(), top.roundToInt()),
                                dstSize = IntSize(tileDrawSize, tileDrawSize)
                            )
                        } else {
                            drawRect(
                                color = gridLineColor,
                                topLeft = Offset(left, top),
                                size = androidx.compose.ui.geometry.Size(
                                    tileDrawSize.toFloat(),
                                    tileDrawSize.toFloat()
                                ),
                                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.dp.toPx())
                            )
                        }
                    }
                }
            }

            // Movable Center Pin (also supports dragging the pin directly!)
            val pinLift by animateDpAsState(
                targetValue = if (isDraggingMap) 14.dp else 0.dp,
                animationSpec = spring(stiffness = 500f),
                label = "pinLift"
            )
            val shadowSize by animateDpAsState(
                targetValue = if (isDraggingMap) 10.dp else 16.dp,
                animationSpec = spring(stiffness = 500f),
                label = "pinShadow"
            )

            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .pointerInput(Unit) {
                        detectDragGestures(
                            onDragStart = { isDraggingMap = true },
                            onDragEnd = { isDraggingMap = false },
                            onDragCancel = { isDraggingMap = false },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                applyPanDelta(dragAmount.x, dragAmount.y, invertMapPan = false)
                            }
                        )
                    }
                    .testTag("movable_location_pin"),
                contentAlignment = Alignment.Center
            ) {
                // Ground target ring & shadow
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(shadowSize)
                            .clip(CircleShape)
                            .background(Color(0x88000000))
                    )
                }

                // Floating pin marker above target point
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.offset(y = (-24).dp - pinLift)
                ) {
                    Surface(
                        color = Color(0xEE0B1F1A),
                        shape = RoundedCornerShape(10.dp),
                        shadowElevation = 6.dp
                    ) {
                        Text(
                            text = if (isDraggingMap) "Release to pin" else "Drag map or pin",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Icon(
                        imageVector = Icons.Filled.LocationOn,
                        contentDescription = "Movable delivery location pin",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(44.dp)
                    )
                }
            }

            // Top Search & Close Overlay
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
                                .testTag("close_pin_picker_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = "Close map picker"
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
                        IconButton(
                            onClick = { triggerSearch() },
                            enabled = !isSearching && searchInput.isNotBlank(),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("map_search_submit_button")
                        ) {
                            if (isSearching) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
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
                                    mapZoom = 15.8f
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
                        Icon(Icons.Filled.MyLocation, contentDescription = "Center on current GPS")
                    }
                }
            }

            // Bottom Address Card + Confirm Button
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .widthIn(max = 640.dp)
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Surface(
                    color = Color(0xB3000000),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.align(Alignment.End)
                ) {
                    Text(
                        text = "© OpenStreetMap contributors",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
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
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = String.format(Locale.US, "%.4f, %.4f", pinLat, pinLon),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Spacer(Modifier.height(8.dp))

                        if (isResolvingAddress || isDraggingMap) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp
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
                                text = resolvedLocation.shortLabel,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = "Pincode: ${resolvedLocation.pincode} • Used for nearest dark-store pricing",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Spacer(Modifier.height(14.dp))

                        Button(
                            onClick = {
                                val finalLoc = resolvedLocation.copy(
                                    latitude = pinLat,
                                    longitude = pinLon
                                )
                                onConfirmLocation(finalLoc)
                            },
                            enabled = !isDraggingMap && !isResolvingAddress,
                            shape = RoundedCornerShape(14.dp),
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
                            Text("Confirm Pinned Location")
                        }
                    }
                }
            }
        }
    }
}
