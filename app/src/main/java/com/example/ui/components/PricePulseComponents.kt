package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.TrendingDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.DeliveryLocation
import com.example.core.LocationHelper
import com.example.data.model.PlatformOffer
import com.example.data.model.PriceTrendPoint
import com.example.data.model.ProductCategories
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

fun formatInr(amount: Double): String {
    return if (abs(amount - amount.roundToInt()) < 0.05) {
        "₹${amount.roundToInt()}"
    } else {
        String.format(Locale.US, "₹%.2f", amount)
    }
}

fun formatCountdown(seconds: Int): String {
    val safe = seconds.coerceAtLeast(0)
    val mins = safe / 60
    val secs = safe % 60
    return String.format(Locale.US, "%02d:%02d", mins, secs)
}

@Composable
fun PlatformOfferCard(
    offer: PlatformOffer,
    isBestOverall: Boolean,
    onOpenPlatform: (PlatformOffer) -> Unit,
    onSetAlertForOffer: (PlatformOffer) -> Unit
) {
    val platformColor = Color(offer.platform.accentHex)
    val isLive = offer.priceVerifiedLive && offer.effectiveTotal > 0.0
    val borderColor = if (isBestOverall && isLive) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outlineVariant
    }

    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isBestOverall && isLive) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)
            } else {
                MaterialTheme.colorScheme.surface
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = if (isBestOverall && isLive) 1.5.dp else 1.dp,
                color = borderColor,
                shape = RoundedCornerShape(20.dp)
            )
            .testTag("offer_card_${offer.platform.name.lowercase()}")
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        color = platformColor.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.size(44.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = offer.platform.shortCode,
                                style = MaterialTheme.typography.titleMedium,
                                color = platformColor,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = offer.platform.displayName,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            if (isBestOverall && isLive) {
                                Spacer(Modifier.width(8.dp))
                                Surface(
                                    color = MaterialTheme.colorScheme.primary,
                                    shape = CircleShape
                                ) {
                                    Text(
                                        text = "BEST LIVE",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }
                            } else if (isLive) {
                                Spacer(Modifier.width(8.dp))
                                Surface(
                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                                    shape = CircleShape
                                ) {
                                    Text(
                                        text = "LIVE",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                        Text(
                            text = "${offer.sourceDomain} • ${offer.platform.deliveryTier}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Column(horizontalAlignment = Alignment.End) {
                    if (isLive) {
                        Text(
                            text = formatInr(offer.effectiveTotal),
                            style = MaterialTheme.typography.headlineSmall,
                            color = if (isBestOverall) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            fontWeight = FontWeight.Bold
                        )
                        if (offer.mrp > offer.listedPrice) {
                            Text(
                                text = "MRP ${formatInr(offer.mrp)} (${offer.discountPercent}% off)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textDecoration = TextDecoration.LineThrough
                            )
                        }
                    } else {
                        Surface(
                            color = platformColor.copy(alpha = 0.12f),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(
                                text = "Live Web",
                                style = MaterialTheme.typography.labelMedium,
                                color = platformColor,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
            }

            if (offer.matchedProductTitle.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = offer.matchedProductTitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(Modifier.height(10.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = Icons.Filled.Storefront,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = offer.nearestStoreName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }

            if (isLive) {
                Spacer(Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MetricPill(
                        icon = Icons.Filled.Schedule,
                        text = if (offer.deliveryEtaMinutes >= 60) {
                            "${offer.deliveryEtaMinutes / 60}h ${offer.deliveryEtaMinutes % 60}m"
                        } else {
                            "${offer.deliveryEtaMinutes} min"
                        },
                        tint = MaterialTheme.colorScheme.tertiary
                    )
                    MetricPill(
                        icon = Icons.Filled.Bolt,
                        text = if (offer.deliveryFee == 0.0) "Free Delivery" else "+${formatInr(offer.deliveryFee)} fee",
                        tint = if (offer.deliveryFee == 0.0) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.secondary
                        }
                    )
                    val deltaText = when {
                        offer.priceDeltaFromAvgPercent < -1.0 -> "${abs(offer.priceDeltaFromAvgPercent).roundToInt()}% below avg"
                        offer.priceDeltaFromAvgPercent > 1.0 -> "${offer.priceDeltaFromAvgPercent.roundToInt()}% above avg"
                        else -> "At market avg"
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = CircleShape
                    ) {
                        Text(
                            text = deltaText,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = offer.stockNote,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isLive) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (isLive) {
                        TextButton(
                            onClick = { onSetAlertForOffer(offer) },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(
                                imageVector = Icons.Filled.NotificationsActive,
                                contentDescription = "Set threshold alert",
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text("Alert")
                        }
                        OutlinedButton(
                            onClick = { onOpenPlatform(offer) },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Text("Live Site")
                            Spacer(Modifier.width(4.dp))
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                contentDescription = "Open ${offer.platform.displayName} live site",
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    } else {
                        Button(
                            onClick = { onOpenPlatform(offer) },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Text("Load Live Price")
                            Spacer(Modifier.width(4.dp))
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                contentDescription = "Load live price on ${offer.platform.displayName}",
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String,
    tint: Color
) {
    Surface(
        color = tint.copy(alpha = 0.12f),
        shape = CircleShape
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(13.dp)
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                color = tint,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
fun LivePriceTrendChart(
    points: List<PriceTrendPoint>,
    modifier: Modifier = Modifier
) {
    if (points.size < 2) return
    val primaryColor = MaterialTheme.colorScheme.primary
    val avgColor = MaterialTheme.colorScheme.secondary
    val gridColor = MaterialTheme.colorScheme.outlineVariant

    val allValues = points.flatMap { listOf(it.lowestPrice, it.marketAverage) }
    val minVal = (allValues.minOrNull() ?: 0.0) * 0.96
    val maxVal = ((allValues.maxOrNull() ?: 100.0) * 1.04).coerceAtLeast(minVal + 5.0)

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.TrendingDown,
                    contentDescription = null,
                    tint = primaryColor,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "30-Min Live Price Pulse (5m intervals)",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                LegendDot(color = primaryColor, label = "Lowest")
                LegendDot(color = avgColor, label = "Avg")
            }
        }

        Spacer(Modifier.height(10.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(148.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                .padding(horizontal = 14.dp, vertical = 14.dp)
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val width = size.width
                val height = size.height
                val stepX = width / (points.size - 1).coerceAtLeast(1)

                // Horizontal reference grid lines
                for (i in 0..2) {
                    val y = height * (i / 2f)
                    drawLine(
                        color = gridColor.copy(alpha = 0.55f),
                        start = Offset(0f, y),
                        end = Offset(width, y),
                        strokeWidth = 1.dp.toPx()
                    )
                }

                fun yFor(value: Double): Float {
                    val ratio = ((value - minVal) / (maxVal - minVal)).toFloat().coerceIn(0f, 1f)
                    return height - (ratio * height)
                }

                val avgPath = Path()
                val lowPath = Path()
                val fillPath = Path()

                points.forEachIndexed { index, pt ->
                    val x = index * stepX
                    val yAvg = yFor(pt.marketAverage)
                    val yLow = yFor(pt.lowestPrice)
                    if (index == 0) {
                        avgPath.moveTo(x, yAvg)
                        lowPath.moveTo(x, yLow)
                        fillPath.moveTo(x, height)
                        fillPath.lineTo(x, yLow)
                    } else {
                        avgPath.lineTo(x, yAvg)
                        lowPath.lineTo(x, yLow)
                        fillPath.lineTo(x, yLow)
                    }
                }
                fillPath.lineTo((points.size - 1) * stepX, height)
                fillPath.close()

                drawPath(
                    path = fillPath,
                    brush = Brush.verticalGradient(
                        listOf(primaryColor.copy(alpha = 0.25f), Color.Transparent)
                    )
                )

                drawPath(
                    path = avgPath,
                    color = avgColor.copy(alpha = 0.78f),
                    style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
                )

                drawPath(
                    path = lowPath,
                    color = primaryColor,
                    style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                )

                points.forEachIndexed { index, pt ->
                    val x = index * stepX
                    val yLow = yFor(pt.lowestPrice)
                    drawCircle(
                        color = Color.White,
                        radius = 4.5.dp.toPx(),
                        center = Offset(x, yLow)
                    )
                    drawCircle(
                        color = primaryColor,
                        radius = 3.dp.toPx(),
                        center = Offset(x, yLow)
                    )
                }
            }
        }

        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            points.forEach { pt ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = formatInr(pt.lowestPrice),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = pt.timeLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun LocationSettingsSheet(
    currentLocation: DeliveryLocation,
    refreshIntervalMinutes: Int,
    notificationsEnabled: Boolean,
    isDetectingGps: Boolean,
    onOpenPinPicker: () -> Unit,
    onDetectGpsClick: () -> Unit,
    onSelectLocation: (DeliveryLocation) -> Unit,
    onUpdateRefreshSettings: (Int, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var cityInput by remember(currentLocation) { mutableStateOf(currentLocation.city) }
    var areaInput by remember(currentLocation) { mutableStateOf(currentLocation.area) }
    var pincodeInput by remember(currentLocation) { mutableStateOf(currentLocation.pincode) }
    var selectedInterval by remember(refreshIntervalMinutes) { mutableStateOf(refreshIntervalMinutes.coerceIn(1, 5)) }
    var alertsEnabled by remember(notificationsEnabled) { mutableStateOf(notificationsEnabled) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            Text(
                text = "Nearest Store Location & Live Sync",
                style = MaterialTheme.typography.headlineSmall
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Prices, delivery fees, and nearest dark-stores adapt to your selected pincode (${String.format(Locale.US, "%.4f, %.4f", currentLocation.latitude, currentLocation.longitude)}).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(Modifier.height(14.dp))

            Button(
                onClick = onOpenPinPicker,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("open_pin_picker_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.Map,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text("Pin Exact Location on Map")
            }

            Spacer(Modifier.height(8.dp))

            OutlinedButton(
                onClick = onDetectGpsClick,
                enabled = !isDetectingGps,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("detect_gps_location_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.MyLocation,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(if (isDetectingGps) "Detecting GPS..." else "Use Current GPS Location")
            }

            Spacer(Modifier.height(16.dp))
            Text(
                text = "Quick Metro Hubs",
                style = MaterialTheme.typography.titleSmall
            )
            Spacer(Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LocationHelper.presetLocations.forEach { preset ->
                    val isSelected = preset.pincode == currentLocation.pincode &&
                        preset.area.equals(currentLocation.area, ignoreCase = true)
                    FilterChip(
                        selected = isSelected,
                        onClick = {
                            onSelectLocation(preset)
                            onDismiss()
                        },
                        leadingIcon = if (isSelected) {
                            {
                                Icon(
                                    imageVector = Icons.Filled.CheckCircle,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        } else null,
                        label = { Text("${preset.area} (${preset.pincode})") }
                    )
                }
            }

            Spacer(Modifier.height(16.dp))
            Text(
                text = "Custom Area & Pincode",
                style = MaterialTheme.typography.titleSmall
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = areaInput,
                    onValueChange = { areaInput = it },
                    label = { Text("Area / Locality") },
                    singleLine = true,
                    modifier = Modifier.weight(1.2f)
                )
                OutlinedTextField(
                    value = pincodeInput,
                    onValueChange = { pincodeInput = it.filter { ch -> ch.isLetterOrDigit() }.take(10) },
                    label = { Text("Pincode") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(0.8f)
                )
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = cityInput,
                onValueChange = { cityInput = it },
                label = { Text("City") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))
            OutlinedButton(
                onClick = {
                    if (cityInput.isNotBlank() && pincodeInput.length >= 4) {
                        onSelectLocation(
                            DeliveryLocation(
                                city = cityInput.trim(),
                                area = areaInput.trim().ifBlank { cityInput.trim() },
                                pincode = pincodeInput.trim(),
                                latitude = currentLocation.latitude,
                                longitude = currentLocation.longitude
                            )
                        )
                        onDismiss()
                    }
                },
                enabled = cityInput.isNotBlank() && pincodeInput.length >= 4,
                modifier = Modifier.fillMaxWidth().height(48.dp)
            ) {
                Icon(Icons.Filled.LocationOn, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Apply Custom Location")
            }

            Spacer(Modifier.height(20.dp))
            Text(
                text = "Live Price Polling Cadence (Max 5 min)",
                style = MaterialTheme.typography.titleSmall
            )
            Spacer(Modifier.height(8.dp))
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

            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Price-Drop Push Notifications",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Text(
                        text = "Notify when live price falls at or below your threshold",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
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
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CreateAlertDialog(
    initialProductName: String,
    initialCategory: String,
    initialUnitLabel: String,
    initialTargetPrice: Double,
    currentBestPrice: Double,
    currentBestPlatform: String,
    currentBestStore: String,
    onConfirm: (productName: String, category: String, unitLabel: String, targetPrice: Double) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf(initialProductName) }
    var category by remember { mutableStateOf(ProductCategories.normalize(initialCategory)) }
    var unitLabel by remember { mutableStateOf(initialUnitLabel.ifBlank { "1 unit" }) }
    var targetPriceText by remember {
        mutableStateOf(
            if (initialTargetPrice > 0.0) initialTargetPrice.roundToInt().toString() else ""
        )
    }
    var validationError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Set Price-Drop Alert") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; validationError = null },
                    label = { Text("Product / Grocery Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("alert_product_input")
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = targetPriceText,
                        onValueChange = {
                            targetPriceText = it.filter { ch -> ch.isDigit() || ch == '.' }
                            validationError = null
                        },
                        label = { Text("Target Price (₹)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f).testTag("alert_target_price_input")
                    )
                    OutlinedTextField(
                        value = unitLabel,
                        onValueChange = { unitLabel = it },
                        label = { Text("Pack / Unit") },
                        singleLine = true,
                        modifier = Modifier.weight(0.9f)
                    )
                }
                if (currentBestPrice > 0.0) {
                    Text(
                        text = "Current best: ${formatInr(currentBestPrice)} on $currentBestPlatform ($currentBestStore)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Text(
                    text = "Category",
                    style = MaterialTheme.typography.labelLarge
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ProductCategories.all.forEach { cat ->
                        FilterChip(
                            selected = category == cat,
                            onClick = { category = cat },
                            label = { Text(cat) }
                        )
                    }
                }
                if (validationError != null) {
                    Text(
                        text = validationError.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val parsedPrice = targetPriceText.toDoubleOrNull()
                    if (name.isBlank()) {
                        validationError = "Please enter a product name."
                    } else if (parsedPrice == null || parsedPrice <= 0.0) {
                        validationError = "Enter a valid target price in ₹."
                    } else {
                        onConfirm(name.trim(), category, unitLabel.trim().ifBlank { "1 unit" }, parsedPrice)
                        onDismiss()
                    }
                },
                modifier = Modifier.testTag("confirm_create_alert_button")
            ) {
                Text("Arm Alert")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
