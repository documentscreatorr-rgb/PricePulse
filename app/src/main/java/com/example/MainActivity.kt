package com.example

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PriceCheck
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.PriceCheck
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.core.LocationHelper
import com.example.core.PriceNotificationHelper
import com.example.core.configureAppCheck
import com.example.data.model.UiState
import com.example.data.repository.LivePriceAnalysisRepository
import com.example.data.repository.PricePulseFirestoreRepository
import com.example.ui.auth.AuthScreen
import com.example.ui.auth.signOutUser
import com.example.ui.components.AddAddressDetailsDialog
import com.example.ui.components.LocationPinPickerDialog
import com.example.ui.screens.AlertsScreen
import com.example.ui.screens.CompareScreen
import com.example.ui.screens.NotificationsScreen
import com.example.ui.theme.PricePulseTheme
import com.example.viewmodel.PricePulseViewModel
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch

private enum class AppTab(val label: String) {
    COMPARE("Compare"),
    ALERTS("Alerts"),
    DROPS("Drops")
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure App Check with launch intent before any UI or Firebase operations
        configureAppCheck(this, intent)
        PriceNotificationHelper.ensureChannel(this)

        enableEdgeToEdge()
        setContent {
            PricePulseTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    AppContent()
                }
            }
        }
    }
}

@Composable
fun AppContent() {
    val context = LocalContext.current
    val isFirebaseInitialized = remember(context) {
        FirebaseApp.getApps(context).isNotEmpty()
    }
    if (!isFirebaseInitialized) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.errorContainer
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Text(
                        text = "Firebase config missing",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.size(8.dp))
                    Text(
                        text = "This APK was built without app/google-services.json. Add GOOGLE_SERVICES_JSON to GitHub Secrets (or build directly from AI Studio) and rebuild.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                }
            }
        }
        return
    }

    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(onAuthSuccess = { currentUser = Firebase.auth.currentUser })
    } else {
        key(user.uid) {
            PricePulseAppShell(
                currentUserId = user.uid,
                userDisplayName = user.displayName.orEmpty().ifBlank { "PricePulse Shopper" }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PricePulseAppShell(
    currentUserId: String,
    userDisplayName: String
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: PricePulseViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                PricePulseViewModel(
                    firestoreRepo = PricePulseFirestoreRepository(db),
                    livePriceRepo = LivePriceAnalysisRepository(),
                    currentUserId = currentUserId,
                    displayName = userDisplayName,
                    appContext = app.applicationContext
                )
            }
        }
    )

    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val activeLocation by viewModel.activeLocation.collectAsStateWithLifecycle()
    val refreshIntervalMinutes by viewModel.refreshIntervalMinutes.collectAsStateWithLifecycle()
    val notificationsEnabled by viewModel.notificationsEnabled.collectAsStateWithLifecycle()
    val secondsUntilNextSync by viewModel.secondsUntilNextSync.collectAsStateWithLifecycle()
    val sortMode by viewModel.sortMode.collectAsStateWithLifecycle()
    val comparisonState by viewModel.comparisonState.collectAsStateWithLifecycle()
    val savedComparisonsState by viewModel.comparisonsState.collectAsStateWithLifecycle()
    val alertsState by viewModel.alertsState.collectAsStateWithLifecycle()
    val notificationsState by viewModel.notificationsState.collectAsStateWithLifecycle()
    val isSyncingAlerts by viewModel.isSyncingAlerts.collectAsStateWithLifecycle()
    val isDetectingLocation by viewModel.isDetectingLocation.collectAsStateWithLifecycle()
    val statusBanner by viewModel.statusBanner.collectAsStateWithLifecycle()

    var currentTab by remember { mutableStateOf(AppTab.COMPARE) }
    var showLocationSheet by remember { mutableStateOf(false) }
    var showPinPickerDialog by remember { mutableStateOf(false) }

    val snackbarHostState = remember { SnackbarHostState() }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.detectGpsLocation()
            showLocationSheet = false
        } else {
            scope.launchSnackbar(
                snackbarHostState,
                "Location permission denied. Pick a hub or enter your pincode manually."
            )
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted) {
            scope.launchSnackbar(
                snackbarHostState,
                "Notification permission denied. Price-drop alerts will still appear in the Drops tab."
            )
        }
    }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !PriceNotificationHelper.hasNotificationPermission(context)
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    LaunchedEffect(statusBanner) {
        val message = statusBanner
        if (!message.isNullOrBlank()) {
            snackbarHostState.showSnackbar(message)
            viewModel.dismissBanner()
        }
    }

    if (currentTab != AppTab.COMPARE) {
        BackHandler {
            currentTab = AppTab.COMPARE
        }
    }

    if (showLocationSheet) {
        AddAddressDetailsDialog(
            currentLocation = activeLocation,
            refreshIntervalMinutes = refreshIntervalMinutes,
            notificationsEnabled = notificationsEnabled,
            onRequestGpsCoordinates = {
                if (!LocationHelper.hasLocationPermission(context)) {
                    locationPermissionLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                    Result.failure(SecurityException("Please grant location permission, then tap GPS again."))
                } else {
                    LocationHelper.getCurrentCoordinates(context)
                }
            },
            onSaveLocation = { loc -> viewModel.selectLocation(loc) },
            onUpdateRefreshSettings = { mins, enabled ->
                if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    !PriceNotificationHelper.hasNotificationPermission(context)
                ) {
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
                viewModel.updateRefreshInterval(mins, enabled)
            },
            onDismiss = { showLocationSheet = false }
        )
    }

    if (showPinPickerDialog) {
        LocationPinPickerDialog(
            initialLocation = activeLocation,
            onConfirmLocation = { pinned ->
                viewModel.selectLocation(pinned)
                showPinPickerDialog = false
            },
            onRequestGpsCoordinates = {
                if (!LocationHelper.hasLocationPermission(context)) {
                    locationPermissionLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                    Result.failure(SecurityException("Please grant location permission, then tap GPS again."))
                } else {
                    LocationHelper.getCurrentCoordinates(context)
                }
            },
            onDismiss = { showPinPickerDialog = false }
        )
    }

    val unreadDropCount = (notificationsState as? UiState.Success)?.data?.count { !it.read } ?: 0
    val activeAlertCount = (alertsState as? UiState.Success)?.data?.count { it.active } ?: 0

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavigationRail = maxWidth >= 600.dp

        Scaffold(
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            topBar = {
                TopAppBar(
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Filled.Bolt,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = stringResource(R.string.app_name),
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = { showLocationSheet = true },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("top_location_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.LocationOn,
                                contentDescription = "Delivery location and sync settings"
                            )
                        }
                        IconButton(
                            onClick = { signOutUser(credentialManager, scope) },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("sign_out_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Logout,
                                contentDescription = stringResource(R.string.sign_out)
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background
                    )
                )
            },
            bottomBar = {
                if (!useNavigationRail) {
                    NavigationBar(
                        windowInsets = WindowInsets.navigationBars
                    ) {
                        AppTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    TabIconWithBadge(
                                        tab = tab,
                                        selected = selected,
                                        unreadDropCount = unreadDropCount,
                                        activeAlertCount = activeAlertCount
                                    )
                                },
                                label = { Text(tab.label) },
                                modifier = Modifier.testTag("nav_tab_${tab.name.lowercase()}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavigationRail) {
                    NavigationRail(modifier = Modifier.fillMaxHeight()) {
                        AppTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    TabIconWithBadge(
                                        tab = tab,
                                        selected = selected,
                                        unreadDropCount = unreadDropCount,
                                        activeAlertCount = activeAlertCount
                                    )
                                },
                                label = { Text(tab.label) },
                                modifier = Modifier.testTag("rail_tab_${tab.name.lowercase()}")
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    when (currentTab) {
                        AppTab.COMPARE -> CompareScreen(
                            searchQuery = searchQuery,
                            activeLocation = activeLocation,
                            refreshIntervalMinutes = refreshIntervalMinutes,
                            secondsUntilNextSync = secondsUntilNextSync,
                            sortMode = sortMode,
                            comparisonState = comparisonState,
                            savedComparisonsState = savedComparisonsState,
                            onSearchQueryChange = viewModel::onSearchQueryChanged,
                            onCompareClick = { override -> viewModel.compareProduct(override) },
                            onSortModeChange = viewModel::onSortModeSelected,
                            onOpenLocationPicker = { showLocationSheet = true },
                            onOpenPinPicker = { showPinPickerDialog = true },
                            onManualSyncClick = viewModel::triggerManualLiveSync,
                            onLiveWebQuoteCaptured = viewModel::updateOfferFromLiveWebsite,
                            onCreateAlert = { name, cat, unit, target, bestPrice, bestPlatform, bestStore ->
                                viewModel.createPriceAlert(
                                    productName = name,
                                    category = cat,
                                    unitLabel = unit,
                                    targetPrice = target,
                                    currentBestPrice = bestPrice,
                                    currentBestPlatform = bestPlatform,
                                    currentBestStore = bestStore
                                )
                            },
                            onDeleteSavedComparison = viewModel::deleteComparison
                        )

                        AppTab.ALERTS -> AlertsScreen(
                            alertsState = alertsState,
                            activeLocation = activeLocation,
                            refreshIntervalMinutes = refreshIntervalMinutes,
                            secondsUntilNextSync = secondsUntilNextSync,
                            isSyncingAlerts = isSyncingAlerts,
                            onManualSyncClick = viewModel::triggerManualLiveSync,
                            onCreateAlert = { name, cat, unit, target ->
                                viewModel.createPriceAlert(
                                    productName = name,
                                    category = cat,
                                    unitLabel = unit,
                                    targetPrice = target,
                                    currentBestPrice = 0.0,
                                    currentBestPlatform = "",
                                    currentBestStore = ""
                                )
                            },
                            onUpdateAlert = viewModel::updateAlertThreshold,
                            onDeleteAlert = viewModel::deleteAlert,
                            onCompareAlertProduct = { productName ->
                                currentTab = AppTab.COMPARE
                                viewModel.compareProduct(productName)
                            }
                        )

                        AppTab.DROPS -> NotificationsScreen(
                            notificationsState = notificationsState,
                            onMarkRead = viewModel::markNotificationRead,
                            onDeleteNotification = viewModel::deleteNotification,
                            onInspectProduct = { productName ->
                                currentTab = AppTab.COMPARE
                                viewModel.compareProduct(productName)
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TabIconWithBadge(
    tab: AppTab,
    selected: Boolean,
    unreadDropCount: Int,
    activeAlertCount: Int
) {
    val icon = when (tab) {
        AppTab.COMPARE -> if (selected) Icons.Filled.Search else Icons.Outlined.Search
        AppTab.ALERTS -> if (selected) Icons.Filled.PriceCheck else Icons.Outlined.PriceCheck
        AppTab.DROPS -> if (selected) Icons.Filled.Notifications else Icons.Outlined.Notifications
    }
    val badgeCount = when (tab) {
        AppTab.DROPS -> unreadDropCount
        AppTab.ALERTS -> activeAlertCount
        AppTab.COMPARE -> 0
    }
    if (badgeCount > 0) {
        BadgedBox(
            badge = {
                Badge {
                    Text(badgeCount.coerceAtMost(99).toString())
                }
            }
        ) {
            Icon(imageVector = icon, contentDescription = tab.label)
        }
    } else {
        Icon(imageVector = icon, contentDescription = tab.label)
    }
}

private fun kotlinx.coroutines.CoroutineScope.launchSnackbar(
    hostState: SnackbarHostState,
    message: String
) {
    this.launch {
        hostState.showSnackbar(message)
    }
}
