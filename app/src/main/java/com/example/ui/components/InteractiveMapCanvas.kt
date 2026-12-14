package com.example.ui.components

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.util.Collections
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

internal object MapTileCache {
    private val cache = object : LruCache<String, ImageBitmap>(140) {}
    private val inFlight: MutableSet<String> = Collections.synchronizedSet(mutableSetOf())

    fun get(key: String): ImageBitmap? = cache.get(key)

    suspend fun fetchIfNeeded(z: Int, x: Int, y: Int, satellite: Boolean = false): Boolean {
        val prefix = if (satellite) "sat" else "map"
        val key = "$prefix/$z/$x/$y"
        if (cache.get(key) != null || !inFlight.add(key)) return false
        return try {
            val bitmap = withContext(Dispatchers.IO) {
                if (satellite) {
                    downloadTile("https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/$z/$y/$x")
                        ?: downloadTile("https://a.basemaps.cartocdn.com/rastertiles/voyager/$z/$x/$y.png")
                } else {
                    downloadTile("https://a.basemaps.cartocdn.com/rastertiles/voyager/$z/$x/$y.png")
                        ?: downloadTile("https://tile.openstreetmap.org/$z/$x/$y.png")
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

    private fun downloadTile(urlString: String): ImageBitmap? {
        return try {
            val url = URL(urlString)
            val conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 5_500
                readTimeout = 5_500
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
        } catch (_: Exception) {
            null
        }
    }
}

internal fun latLonToTileCoords(lat: Double, lon: Double, zoom: Int): Pair<Double, Double> {
    val n = (1 shl zoom).toDouble()
    val clampedLat = lat.coerceIn(-85.0511, 85.0511)
    val latRad = Math.toRadians(clampedLat)
    val x = ((lon + 180.0) / 360.0) * n
    val y = ((1.0 - ln(tan(latRad) + 1.0 / cos(latRad)) / PI) / 2.0) * n
    return x to y
}

internal fun tileCoordsToLatLon(tileX: Double, tileY: Double, zoom: Int): Pair<Double, Double> {
    val n = (1 shl zoom).toDouble()
    val lon = (((tileX / n) * 360.0 - 180.0 + 540.0) % 360.0) - 180.0
    val latRad = atan(sinh(PI * (1.0 - 2.0 * (tileY / n))))
    val lat = Math.toDegrees(latRad).coerceIn(-85.0, 85.0)
    return lat to lon
}

@Composable
fun InteractiveMovablePinMap(
    pinLat: Double,
    pinLon: Double,
    mapZoom: Float,
    isDragging: Boolean,
    showDragTooltip: Boolean,
    useSatelliteLayer: Boolean = false,
    onCoordinatesChange: (Double, Double) -> Unit,
    onZoomChange: (Float) -> Unit,
    onDraggingChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val baseTilePx = with(density) { 256.dp.toPx() }

    var mapWidthPx by remember { mutableIntStateOf(0) }
    var mapHeightPx by remember { mutableIntStateOf(0) }
    var tileRevision by remember { mutableIntStateOf(0) }

    val tileZ = mapZoom.roundToInt().coerceIn(4, 18)
    val scale = 2.0.pow((mapZoom - tileZ).toDouble()).toFloat()
    val scaledTilePx = (baseTilePx * scale).coerceAtLeast(32f)
    val (centerTileX, centerTileY) = latLonToTileCoords(pinLat, pinLon, tileZ)
    val layerPrefix = if (useSatelliteLayer) "sat" else "map"

    fun applyPanDelta(panDxPx: Float, panDyPx: Float, invertMapPan: Boolean) {
        val sign = if (invertMapPan) -1f else 1f
        val nextX = centerTileX + (sign * panDxPx) / scaledTilePx
        val nextY = centerTileY + (sign * panDyPx) / scaledTilePx
        val (nextLat, nextLon) = tileCoordsToLatLon(nextX, nextY, tileZ)
        onCoordinatesChange(nextLat, nextLon)
    }

    LaunchedEffect(centerTileX.roundToInt(), centerTileY.roundToInt(), tileZ, mapWidthPx, mapHeightPx, useSatelliteLayer) {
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
                val key = "$layerPrefix/$tileZ/$wrappedTx/$ty"
                if (MapTileCache.get(key) == null) {
                    launch {
                        if (MapTileCache.fetchIfNeeded(tileZ, wrappedTx, ty, satellite = useSatelliteLayer)) {
                            tileRevision++
                        }
                    }
                }
            }
        }
    }

    val lightMapBg = Color(0xFFEDF1F5)
    val lightGridColor = Color(0xFFDDE4EC)
    val pinAccent = Color(0xFFE91E63)
    val pinHalo = Color(0x389C27B0)

    Box(modifier = modifier.background(lightMapBg)) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { sz ->
                    mapWidthPx = sz.width
                    mapHeightPx = sz.height
                }
                .pointerInput(pinLat, pinLon, mapZoom, mapWidthPx, mapHeightPx) {
                    detectTapGestures { offset ->
                        if (mapWidthPx > 0 && mapHeightPx > 0) {
                            val dx = offset.x - (mapWidthPx / 2f)
                            val dy = offset.y - (mapHeightPx / 2f)
                            applyPanDelta(dx, dy, invertMapPan = false)
                        }
                    }
                }
                .pointerInput(pinLat, pinLon, mapZoom) {
                    detectTransformGestures { _, pan, zoomChange, _ ->
                        onDraggingChange(true)
                        if (zoomChange != 1f) {
                            val deltaZoom = (ln(zoomChange.toDouble()) / ln(2.0)).toFloat()
                            onZoomChange((mapZoom + deltaZoom).coerceIn(4f, 18f))
                        }
                        if (pan != Offset.Zero) {
                            applyPanDelta(pan.x, pan.y, invertMapPan = true)
                        }
                    }
                }
                .pointerInput(isDragging) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Final)
                            val anyPressed = event.changes.any { it.pressed }
                            if (!anyPressed && isDragging) {
                                onDraggingChange(false)
                            }
                        }
                    }
                }
                .testTag("interactive_pin_map")
        ) {
            val rev = tileRevision
            if (rev < 0) return@Canvas

            drawRect(color = lightMapBg)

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
                    val key = "$layerPrefix/$tileZ/$wrappedTx/$ty"
                    val cached = MapTileCache.get(key)
                    if (cached != null) {
                        drawImage(
                            image = cached,
                            dstOffset = IntOffset(left.roundToInt(), top.roundToInt()),
                            dstSize = IntSize(tileDrawSize, tileDrawSize)
                        )
                    } else {
                        drawRect(
                            color = lightGridColor,
                            topLeft = Offset(left, top),
                            size = Size(tileDrawSize.toFloat(), tileDrawSize.toFloat()),
                            style = Stroke(width = 1.dp.toPx())
                        )
                    }
                }
            }
        }

        MovableDeliveryPinOverlay(
            isDragging = isDragging,
            showDragTooltip = showDragTooltip,
            modifier = Modifier
                .align(Alignment.Center)
                .pointerInput(pinLat, pinLon, mapZoom) {
                    detectDragGestures(
                        onDragStart = { onDraggingChange(true) },
                        onDragEnd = { onDraggingChange(false) },
                        onDragCancel = { onDraggingChange(false) },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            applyPanDelta(dragAmount.x, dragAmount.y, invertMapPan = false)
                        }
                    )
                }
                .testTag("movable_location_pin")
        )
    }
}

@Composable
internal fun MovableDeliveryPinOverlay(
    isDragging: Boolean,
    showDragTooltip: Boolean,
    modifier: Modifier = Modifier
) {
    val pinAccent = Color(0xFFE91E63)
    val pinHalo = Color(0x389C27B0)
    val pinLift by animateDpAsState(
        targetValue = if (isDragging) 12.dp else 0.dp,
        animationSpec = spring(stiffness = 500f),
        label = "pinLift"
    )

    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (showDragTooltip) {
                Surface(
                    color = Color(0xE614191F),
                    shape = RoundedCornerShape(10.dp),
                    shadowElevation = 4.dp,
                    modifier = Modifier.offset(y = (-24).dp - pinLift)
                ) {
                    Text(
                        text = if (isDragging) "Release to pin" else "Move pin to exact spot",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
                Spacer(Modifier.height(2.dp))
            }

            Canvas(
                modifier = Modifier
                    .size(width = 48.dp, height = 56.dp)
                    .offset(y = (-18).dp)
            ) {
                val cx = size.width / 2f
                val groundY = size.height - 8.dp.toPx()
                val liftPx = pinLift.toPx()

                val haloRadiusX = if (isDragging) 10.dp.toPx() else 14.dp.toPx()
                val haloRadiusY = if (isDragging) 4.dp.toPx() else 6.dp.toPx()
                drawOval(
                    color = pinHalo,
                    topLeft = Offset(cx - haloRadiusX, groundY - haloRadiusY),
                    size = Size(haloRadiusX * 2f, haloRadiusY * 2f)
                )
                drawOval(
                    color = pinAccent.copy(alpha = 0.5f),
                    topLeft = Offset(cx - haloRadiusX, groundY - haloRadiusY),
                    size = Size(haloRadiusX * 2f, haloRadiusY * 2f),
                    style = Stroke(width = 1.2.dp.toPx())
                )

                val headCenterY = groundY - 24.dp.toPx() - liftPx
                drawLine(
                    color = Color(0xFF880E4F),
                    start = Offset(cx, headCenterY + 7.dp.toPx()),
                    end = Offset(cx, groundY - liftPx * 0.4f),
                    strokeWidth = 2.6.dp.toPx(),
                    cap = StrokeCap.Round
                )

                val headRadius = 11.dp.toPx()
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0xFFFF5C8D), pinAccent, Color(0xFFC2185B)),
                        center = Offset(cx - 3.dp.toPx(), headCenterY - 3.dp.toPx()),
                        radius = headRadius * 1.4f
                    ),
                    radius = headRadius,
                    center = Offset(cx, headCenterY)
                )
                drawCircle(
                    color = Color.White.copy(alpha = 0.65f),
                    radius = 3.dp.toPx(),
                    center = Offset(cx - 3.5.dp.toPx(), headCenterY - 3.5.dp.toPx())
                )
            }
        }
    }
}
