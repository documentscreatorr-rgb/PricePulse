package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.NorthWest
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.core.DeliveryLocation
import com.example.core.clearManualAppCheckDebugToken
import com.example.core.saveManualAppCheckDebugToken
import com.example.data.model.BuyVerdict
import com.example.data.model.CommercePlatform
import com.example.data.model.LiveComparisonResult
import com.example.data.model.PlatformOffer
import com.example.data.model.ProductSuggestionCatalog
import com.example.data.model.SavedComparison
import com.example.data.model.UiState
import com.example.ui.components.CreateAlertDialog
import com.example.ui.components.LivePriceTrendChart
import com.example.ui.components.PlatformOfferCard
import com.example.ui.components.formatCountdown
import com.example.ui.components.formatInr
import com.example.ui.theme.DeepForestHero
import com.example.viewmodel.OfferSortMode
import kotlin.math.roundToInt

private val quickSearchSuggestions = listOf(
    "Amul Taaza Toned Milk 1L",
    "Aashirvaad Chakki Atta 5kg",
    "Fortune Sunlite Refined Oil 1L",
    "Tata Sampann Toor Dal 1kg",
    "Maggi 2-Minute Noodles 12 Pack",
    "Surf Excel Matic Liquid 2L",
    "boAt Airdopes 141"
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CompareScreen(
    searchQuery: String,
    activeLocation: DeliveryLocation,
    refreshIntervalMinutes: Int,
    secondsUntilNextSync: Int,
    sortMode: OfferSortMode,
    comparisonState: UiState<LiveComparisonResult>,
    savedComparisonsState: UiState<List<SavedComparison>>,
    onSearchQueryChange: (String) -> Unit,
    onCompareClick: (String?) -> Unit,
    onSortModeChange: (OfferSortMode) -> Unit,
    onOpenLocationPicker: () -> Unit,
    onOpenPinPicker: () -> Unit,
    onManualSyncClick: () -> Unit,
    onCreateAlert: (name: String, category: String, unit: String, targetPrice: Double, bestPrice: Double, bestPlatform: String, bestStore: String) -> Unit,
    onDeleteSavedComparison: (String) -> Unit
) {
    val context = LocalContext.current
    val keyboardController = LocalSoftwareKeyboardController.current

    var pendingAlertSeed by remember { mutableStateOf<AlertSeed?>(null) }
    var showSearchSuggestions by remember { mutableStateOf(false) }

    val savedHistoryList = (savedComparisonsState as? UiState.Success)?.data.orEmpty()
    val liveSuggestions = remember(searchQuery, savedHistoryList) {
        ProductSuggestionCatalog.suggest(
            rawQuery = searchQuery,
            recentHistory = savedHistoryList,
            maxResults = 7
        )
    }

    pendingAlertSeed?.let { seed ->
        CreateAlertDialog(
            initialProductName = seed.productName,
            initialCategory = seed.category,
            initialUnitLabel = seed.unitLabel,
            initialTargetPrice = seed.suggestedTarget,
            currentBestPrice = seed.bestPrice,
            currentBestPlatform = seed.bestPlatform,
            currentBestStore = seed.bestStore,
            onConfirm = { name, cat, unit, target ->
                onCreateAlert(name, cat, unit, target, seed.bestPrice, seed.bestPlatform, seed.bestStore)
            },
            onDismiss = { pendingAlertSeed = null }
        )
    }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 760.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Location & Live Sync Top Card
            item {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = DeepForestHero),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable(onClick = onOpenLocationPicker)
                                    .padding(vertical = 4.dp, horizontal = 4.dp)
                                    .testTag("location_selector_chip")
                            ) {
                                Surface(
                                    color = Color(0x334ADE80),
                                    shape = CircleShape,
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Filled.LocationOn,
                                            contentDescription = "Select location",
                                            tint = Color(0xFF6EE7B7),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                Spacer(Modifier.width(10.dp))
                                Column {
                                    Text(
                                        text = "NEAREST STORES AROUND",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color(0xFF9ED5BC)
                                    )
                                    Text(
                                        text = activeLocation.fullLabel,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    color = Color(0x334ADE80),
                                    shape = CircleShape,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .clickable(onClick = onOpenPinPicker)
                                        .testTag("quick_pin_map_chip")
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Map,
                                            contentDescription = "Pin location on map",
                                            tint = Color(0xFF6EE7B7),
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text(
                                            text = "Pin",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White
                                        )
                                    }
                                }

                                Surface(
                                    color = Color(0x29FFFFFF),
                                    shape = CircleShape,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .clickable(onClick = onManualSyncClick)
                                        .testTag("manual_sync_chip")
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Refresh,
                                            contentDescription = "Sync now",
                                            tint = Color(0xFFFBBF24),
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text(
                                            text = "${refreshIntervalMinutes}m • ${formatCountdown(secondsUntilNextSync)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(Modifier.height(14.dp))

                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { updated ->
                                onSearchQueryChange(updated)
                                showSearchSuggestions = updated.trim().isNotEmpty()
                            },
                            placeholder = {
                                Text(
                                    text = stringResource(R.string.search_placeholder),
                                    color = Color(0xFF9EB5AA)
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Filled.Search,
                                    contentDescription = null,
                                    tint = Color(0xFF6EE7B7)
                                )
                            },
                            trailingIcon = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (searchQuery.isNotEmpty()) {
                                        IconButton(
                                            onClick = {
                                                onSearchQueryChange("")
                                                showSearchSuggestions = false
                                            },
                                            modifier = Modifier
                                                .size(36.dp)
                                                .testTag("clear_search_button")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Close,
                                                contentDescription = "Clear search",
                                                tint = Color(0xFF9EB5AA),
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                    Button(
                                        onClick = {
                                            showSearchSuggestions = false
                                            keyboardController?.hide()
                                            onCompareClick(null)
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                        modifier = Modifier
                                            .padding(end = 6.dp)
                                            .testTag("compare_now_button")
                                    ) {
                                        Text("Compare", style = MaterialTheme.typography.labelLarge)
                                    }
                                }
                            },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(
                                onSearch = {
                                    showSearchSuggestions = false
                                    keyboardController?.hide()
                                    onCompareClick(null)
                                }
                            ),
                            shape = RoundedCornerShape(16.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White,
                                focusedBorderColor = Color(0xFF34D399),
                                unfocusedBorderColor = Color(0xFF284D3E),
                                focusedContainerColor = Color(0xFF102A22),
                                unfocusedContainerColor = Color(0xFF102A22)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("product_search_input")
                        )

                        val trimmedQuery = searchQuery.trim()
                        AnimatedVisibility(visible = showSearchSuggestions && trimmedQuery.isNotEmpty()) {
                            Surface(
                                color = Color(0xFF123026),
                                shape = RoundedCornerShape(16.dp),
                                shadowElevation = 4.dp,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 8.dp)
                                    .testTag("search_suggestions_dropdown")
                            ) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    liveSuggestions.forEachIndexed { idx, suggestion ->
                                        val highlightedLabel = buildAnnotatedString {
                                            val text = suggestion.name
                                            val matchIdx = text.indexOf(trimmedQuery, ignoreCase = true)
                                            if (matchIdx >= 0) {
                                                append(text.substring(0, matchIdx))
                                                withStyle(
                                                    SpanStyle(
                                                        color = Color(0xFF6EE7B7),
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                ) {
                                                    append(text.substring(matchIdx, matchIdx + trimmedQuery.length))
                                                }
                                                append(text.substring(matchIdx + trimmedQuery.length))
                                            } else {
                                                append(text)
                                            }
                                        }
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable {
                                                    showSearchSuggestions = false
                                                    keyboardController?.hide()
                                                    onCompareClick(suggestion.name)
                                                }
                                                .padding(horizontal = 14.dp, vertical = 11.dp)
                                                .testTag("search_suggestion_item_$idx"),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = if (suggestion.isFromHistory) {
                                                    Icons.Filled.History
                                                } else {
                                                    Icons.Filled.Search
                                                },
                                                contentDescription = null,
                                                tint = Color(0xFF6EE7B7),
                                                modifier = Modifier.size(17.dp)
                                            )
                                            Spacer(Modifier.width(10.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = highlightedLabel,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = Color.White,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = if (suggestion.isFromHistory) {
                                                        "Recent • ${suggestion.category}"
                                                    } else {
                                                        suggestion.category
                                                    },
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = Color(0xFF9ED5BC)
                                                )
                                            }
                                            IconButton(
                                                onClick = {
                                                    onSearchQueryChange(suggestion.name)
                                                },
                                                modifier = Modifier.size(32.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.NorthWest,
                                                    contentDescription = "Fill search",
                                                    tint = Color(0xFF9ED5BC),
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                        if (idx < liveSuggestions.lastIndex) {
                                            HorizontalDivider(
                                                color = Color(0xFF1F4B3C),
                                                modifier = Modifier.padding(horizontal = 14.dp)
                                            )
                                        }
                                    }

                                    val exactMatchPresent = liveSuggestions.any {
                                        it.name.equals(trimmedQuery, ignoreCase = true)
                                    }
                                    if (!exactMatchPresent) {
                                        if (liveSuggestions.isNotEmpty()) {
                                            HorizontalDivider(color = Color(0xFF1F4B3C))
                                        }
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable {
                                                    showSearchSuggestions = false
                                                    keyboardController?.hide()
                                                    onCompareClick(trimmedQuery)
                                                }
                                                .padding(horizontal = 14.dp, vertical = 11.dp)
                                                .testTag("search_suggestion_custom_query"),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Bolt,
                                                contentDescription = null,
                                                tint = Color(0xFFFBBF24),
                                                modifier = Modifier.size(17.dp)
                                            )
                                            Spacer(Modifier.width(10.dp))
                                            Text(
                                                text = "Compare \"$trimmedQuery\" live across 8 stores",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = Color(0xFFFDE68A),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Quick Essentials Strip
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Instant Live Basket Checks",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(quickSearchSuggestions) { item ->
                            FilterChip(
                                selected = searchQuery.equals(item, ignoreCase = true),
                                onClick = {
                                    keyboardController?.hide()
                                    onCompareClick(item)
                                },
                                label = { Text(item) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Filled.Bolt,
                                        contentDescription = null,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            )
                        }
                    }
                }
            }

            // Live Comparison Output Area
            when (comparisonState) {
                is UiState.Idle -> {
                    item {
                        EmptyCompareHeroCard(
                            onPickSample = { sample -> onCompareClick(sample) },
                            onOpenLocationPicker = onOpenLocationPicker
                        )
                    }
                }

                is UiState.Loading -> {
                    item {
                        Card(
                            shape = RoundedCornerShape(22.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(28.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.height(14.dp))
                                Text(
                                    text = "Scanning 8 platforms near ${activeLocation.pincode}...",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = "Checking Amazon, Flipkart, Zepto, Blinkit, Instamart, BigBasket, CityMall & Meesho",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                is UiState.Error -> {
                    item {
                        var showDebugTokenDialog by remember { mutableStateOf(false) }
                        var debugTokenInput by remember { mutableStateOf("") }
                        var debugTokenHint by remember { mutableStateOf<String?>(null) }
                        val isAppCheckErr = remember(comparisonState.message) {
                            val m = comparisonState.message.lowercase()
                            "app check" in m || "appcheck" in m || "recaptcha" in m || "too many attempts" in m
                        }

                        if (showDebugTokenDialog && BuildConfig.DEBUG) {
                            AlertDialog(
                                onDismissRequest = { showDebugTokenDialog = false },
                                title = { Text("App Check Debug Token") },
                                text = {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(
                                            text = "Sideloaded debug APKs can be rejected by reCAPTCHA Enterprise. Paste a debug token from Firebase Console -> App Check -> Apps -> PricePulse -> Manage debug tokens.",
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                        OutlinedTextField(
                                            value = debugTokenInput,
                                            onValueChange = {
                                                debugTokenInput = it
                                                debugTokenHint = null
                                            },
                                            label = { Text("Firebase Debug Token (UUID)") },
                                            singleLine = true,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("appcheck_debug_token_input")
                                        )
                                        if (debugTokenHint != null) {
                                            Text(
                                                text = debugTokenHint.orEmpty(),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.error
                                            )
                                        }
                                    }
                                },
                                confirmButton = {
                                    Button(
                                        onClick = {
                                            val saved = saveManualAppCheckDebugToken(context, debugTokenInput)
                                            if (saved) {
                                                showDebugTokenDialog = false
                                                onCompareClick(null)
                                            } else {
                                                debugTokenHint = "Enter a valid Firebase App Check debug token."
                                            }
                                        },
                                        modifier = Modifier.testTag("save_appcheck_debug_token_button")
                                    ) {
                                        Text("Save & Retry")
                                    }
                                },
                                dismissButton = {
                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        TextButton(
                                            onClick = {
                                                clearManualAppCheckDebugToken(context)
                                                showDebugTokenDialog = false
                                                onCompareClick(null)
                                            }
                                        ) {
                                            Text("Use reCAPTCHA")
                                        }
                                        TextButton(onClick = { showDebugTokenDialog = false }) {
                                            Text("Cancel")
                                        }
                                    }
                                }
                            )
                        }

                        Card(
                            shape = RoundedCornerShape(20.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(18.dp)) {
                                Text(
                                    text = "Live Comparison Unavailable",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = comparisonState.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                                Spacer(Modifier.height(10.dp))
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Button(onClick = { onCompareClick(null) }) {
                                        Text("Retry Live Check")
                                    }
                                    if (BuildConfig.DEBUG && isAppCheckErr) {
                                        OutlinedButton(
                                            onClick = { showDebugTokenDialog = true },
                                            modifier = Modifier.testTag("open_debug_token_dialog_button")
                                        ) {
                                            Text("Use Debug Token")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                is UiState.Success -> {
                    val result = comparisonState.data
                    val lowest = result.lowestOffer

                    // Summary & Live Analysis Card
                    item {
                        LiveAnalysisSummaryCard(
                            result = result,
                            onSetAlertClick = {
                                if (lowest != null) {
                                    pendingAlertSeed = AlertSeed(
                                        productName = result.normalizedProductName,
                                        category = result.category,
                                        unitLabel = result.unitLabel,
                                        suggestedTarget = (lowest.effectiveTotal * 0.95).roundToInt().toDouble().coerceAtLeast(1.0),
                                        bestPrice = lowest.effectiveTotal,
                                        bestPlatform = lowest.platform.displayName,
                                        bestStore = "${lowest.nearestStoreName} (${lowest.storeDistanceKm} km)"
                                    )
                                }
                            }
                        )
                    }

                    // 30-Min Trend Canvas Chart
                    if (result.priceTrendPoints.size >= 2) {
                        item {
                            Card(
                                shape = RoundedCornerShape(20.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                LivePriceTrendChart(
                                    points = result.priceTrendPoints,
                                    modifier = Modifier.padding(16.dp)
                                )
                            }
                        }
                    }

                    // Sort Bar
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${result.offers.size} Platforms Compared",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OfferSortMode.entries.forEach { mode ->
                                    FilterChip(
                                        selected = sortMode == mode,
                                        onClick = { onSortModeChange(mode) },
                                        label = { Text(mode.label, style = MaterialTheme.typography.labelSmall) }
                                    )
                                }
                            }
                        }
                    }

                    val sortedOffers = when (sortMode) {
                        OfferSortMode.LOWEST_PRICE -> result.offers
                        OfferSortMode.FASTEST_DELIVERY -> result.offers.sortedWith(
                            compareByDescending<PlatformOffer> { it.inStock }.thenBy { it.deliveryEtaMinutes }
                        )
                        OfferSortMode.NEAREST_STORE -> result.offers.sortedWith(
                            compareByDescending<PlatformOffer> { it.inStock }.thenBy { it.storeDistanceKm }
                        )
                    }

                    items(sortedOffers, key = { it.platform.name }) { offer ->
                        PlatformOfferCard(
                            offer = offer,
                            isBestOverall = offer.platform == lowest?.platform,
                            onOpenPlatform = { selected ->
                                val intent = Intent(
                                    Intent.ACTION_VIEW,
                                    Uri.parse(selected.platform.buildSearchUrl(result.normalizedProductName))
                                )
                                context.startActivity(intent)
                            },
                            onSetAlertForOffer = { selected ->
                                pendingAlertSeed = AlertSeed(
                                    productName = result.normalizedProductName,
                                    category = result.category,
                                    unitLabel = result.unitLabel,
                                    suggestedTarget = (selected.effectiveTotal * 0.94).roundToInt().toDouble().coerceAtLeast(1.0),
                                    bestPrice = lowest?.effectiveTotal ?: selected.effectiveTotal,
                                    bestPlatform = lowest?.platform?.displayName ?: selected.platform.displayName,
                                    bestStore = "${selected.nearestStoreName} (${selected.storeDistanceKm} km)"
                                )
                            }
                        )
                    }
                }
            }

            // Recent Saved Comparisons
            if (savedComparisonsState is UiState.Success && savedComparisonsState.data.isNotEmpty()) {
                item {
                    Spacer(Modifier.height(4.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = Icons.Filled.History,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Recent Saved Comparisons",
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                }

                items(savedComparisonsState.data.take(6), key = { it.id }) { saved ->
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onCompareClick(saved.query) }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = saved.query,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${saved.bestPlatform} ${formatInr(saved.bestPrice)} • Saved ${formatInr(saved.savingsAmount)} (${saved.locationLabel})",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(
                                onClick = { onDeleteSavedComparison(saved.id) },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.DeleteOutline,
                                    contentDescription = "Delete history item",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun LiveAnalysisSummaryCard(
    result: LiveComparisonResult,
    onSetAlertClick: () -> Unit
) {
    val lowest = result.lowestOffer
    val verdictColor = when (result.buyVerdict) {
        BuyVerdict.BUY_NOW -> MaterialTheme.colorScheme.primary
        BuyVerdict.FAIR_PRICE -> MaterialTheme.colorScheme.tertiary
        BuyVerdict.WAIT_FOR_DROP -> MaterialTheme.colorScheme.secondary
    }

    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("live_analysis_summary_card")
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Surface(
                        color = verdictColor.copy(alpha = 0.14f),
                        shape = CircleShape
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.AutoAwesome,
                                contentDescription = null,
                                tint = verdictColor,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = result.buyVerdict.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = verdictColor,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = result.normalizedProductName,
                        style = MaterialTheme.typography.headlineSmall
                    )
                    Text(
                        text = "${result.category} • ${result.unitLabel} • ${result.locationLabel} (${result.pincode})",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (lowest != null) {
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = "BEST LIVE",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = formatInr(lowest.effectiveTotal),
                            style = MaterialTheme.typography.displaySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "on ${lowest.platform.displayName}",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SummaryStatTile(
                    label = "Max Savings",
                    value = "${formatInr(result.savingsAmount)} (${result.savingsPercent.roundToInt()}%)",
                    modifier = Modifier.weight(1f)
                )
                SummaryStatTile(
                    label = "Market Avg",
                    value = formatInr(result.marketAveragePrice),
                    modifier = Modifier.weight(1f)
                )
                SummaryStatTile(
                    label = "Fastest ETA",
                    value = lowest?.let { "${it.deliveryEtaMinutes} min" } ?: "--",
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(Modifier.height(12.dp))

            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                        text = result.analysisSummary,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Filled.Storefront,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = result.nearestStoreInsight,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            Button(
                onClick = onSetAlertClick,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("set_threshold_alert_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.NotificationsActive,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text("Notify Me When Price Drops Below Threshold")
            }
        }
    }
}

@Composable
private fun SummaryStatTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EmptyCompareHeroCard(
    onPickSample: (String) -> Unit,
    onOpenLocationPicker: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(170.dp)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_hero_market_1796228792156),
                    contentDescription = stringResource(R.string.hero_banner_desc),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color(0xD9071511))
                            )
                        )
                )
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(16.dp)
                ) {
                    Text(
                        text = "Live Hyperlocal Price Radar",
                        style = MaterialTheme.typography.headlineSmall,
                        color = Color.White
                    )
                    Text(
                        text = "Search any grocery, electronics, or daily essential to compare 8 platforms in real time.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFD1FAE5)
                    )
                }
            }

            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Covered Platforms",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    CommercePlatform.entries.forEach { platform ->
                        Surface(
                            color = Color(platform.accentHex).copy(alpha = 0.12f),
                            shape = CircleShape
                        ) {
                            Text(
                                text = platform.displayName,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(platform.accentHex),
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = { onPickSample("Amul Taaza Toned Milk 1L") },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Text("Try Milk 1L")
                    }
                    OutlinedButton(
                        onClick = onOpenLocationPicker,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Text("Change Location")
                    }
                }
            }
        }
    }
}

private data class AlertSeed(
    val productName: String,
    val category: String,
    val unitLabel: String,
    val suggestedTarget: Double,
    val bestPrice: Double,
    val bestPlatform: String,
    val bestStore: String
)
