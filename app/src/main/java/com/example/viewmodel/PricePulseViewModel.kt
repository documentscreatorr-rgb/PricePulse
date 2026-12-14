package com.example.viewmodel

import android.content.Context
import android.util.Log
import com.example.core.DeliveryLocation
import com.example.core.LocationHelper
import com.example.core.PriceNotificationHelper
import com.example.data.model.LiveComparisonResult
import com.example.data.model.PriceAlert
import com.example.data.model.PriceDropNotification
import com.example.data.model.SavedComparison
import com.example.data.model.UiState
import com.example.data.model.UserProfile
import com.example.data.network.LiveWebsiteProductQuote
import com.example.data.repository.LivePriceAnalysisRepository
import com.example.data.repository.PricePulseFirestoreRepository
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope

enum class OfferSortMode(val label: String) {
    LOWEST_PRICE("Lowest Total"),
    FASTEST_DELIVERY("Fastest ETA"),
    NEAREST_STORE("Nearest Store")
}

class PricePulseViewModel(
    private val firestoreRepo: PricePulseFirestoreRepository,
    private val livePriceRepo: LivePriceAnalysisRepository,
    private val currentUserId: String,
    private val displayName: String,
    private val appContext: Context
) : ViewModel() {

    val profileState: StateFlow<UiState<UserProfile?>> =
        firestoreRepo.observeUserProfile(currentUserId)
            .map<UserProfile?, UiState<UserProfile?>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing profile", rootError)
                emit(UiState.Error(rootError.message ?: "Failed to load profile"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = UiState.Loading
            )

    val alertsState: StateFlow<UiState<List<PriceAlert>>> =
        firestoreRepo.observePriceAlerts(currentUserId)
            .map<List<PriceAlert>, UiState<List<PriceAlert>>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing price alerts", rootError)
                emit(UiState.Error(rootError.message ?: "Failed to observe alerts"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = UiState.Loading
            )

    val comparisonsState: StateFlow<UiState<List<SavedComparison>>> =
        firestoreRepo.observeComparisons(currentUserId)
            .map<List<SavedComparison>, UiState<List<SavedComparison>>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing comparisons", rootError)
                emit(UiState.Error(rootError.message ?: "Failed to observe comparisons"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = UiState.Loading
            )

    val notificationsState: StateFlow<UiState<List<PriceDropNotification>>> =
        firestoreRepo.observeNotifications(currentUserId)
            .map<List<PriceDropNotification>, UiState<List<PriceDropNotification>>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing notifications", rootError)
                emit(UiState.Error(rootError.message ?: "Failed to observe notifications"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = UiState.Loading
            )

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _comparisonState = MutableStateFlow<UiState<LiveComparisonResult>>(UiState.Idle)
    val comparisonState: StateFlow<UiState<LiveComparisonResult>> = _comparisonState.asStateFlow()

    private val _sortMode = MutableStateFlow(OfferSortMode.LOWEST_PRICE)
    val sortMode: StateFlow<OfferSortMode> = _sortMode.asStateFlow()

    private val _isSyncingAlerts = MutableStateFlow(false)
    val isSyncingAlerts: StateFlow<Boolean> = _isSyncingAlerts.asStateFlow()

    private val _isDetectingLocation = MutableStateFlow(false)
    val isDetectingLocation: StateFlow<Boolean> = _isDetectingLocation.asStateFlow()

    private val _secondsUntilNextSync = MutableStateFlow(180)
    val secondsUntilNextSync: StateFlow<Int> = _secondsUntilNextSync.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private val _activeLocation = MutableStateFlow(LocationHelper.defaultLocation)
    val activeLocation: StateFlow<DeliveryLocation> = _activeLocation.asStateFlow()

    private val _refreshIntervalMinutes = MutableStateFlow(3)
    val refreshIntervalMinutes: StateFlow<Int> = _refreshIntervalMinutes.asStateFlow()

    private val _notificationsEnabled = MutableStateFlow(true)
    val notificationsEnabled: StateFlow<Boolean> = _notificationsEnabled.asStateFlow()

    init {
        viewModelScope.launch {
            firestoreRepo.ensureUserProfile(currentUserId, displayName)
        }
        observeProfileSync()
        startLivePollingLoop()
    }

    private fun observeProfileSync() {
        viewModelScope.launch {
            profileState.collect { state ->
                if (state is UiState.Success && state.data != null) {
                    val p = state.data
                    _activeLocation.value = DeliveryLocation(
                        city = p.city,
                        area = p.area,
                        pincode = p.pincode,
                        latitude = p.latitude,
                        longitude = p.longitude
                    )
                    val clamped = p.refreshIntervalMinutes.toInt().coerceIn(1, 5)
                    if (_refreshIntervalMinutes.value != clamped) {
                        _refreshIntervalMinutes.value = clamped
                        _secondsUntilNextSync.value = clamped * 60
                    }
                    _notificationsEnabled.value = p.notificationsEnabled
                }
            }
        }
    }

    @Volatile
    private var pollingPausedForAppCheck: Boolean = false

    private fun isAppCheckMessage(message: String?): Boolean {
        val m = message.orEmpty().lowercase()
        return "app check" in m || "appcheck" in m || "too many attempts" in m || "recaptcha" in m
    }

    private fun startLivePollingLoop() {
        viewModelScope.launch {
            while (isActive) {
                delay(1_000L)
                if (pollingPausedForAppCheck) continue
                val remaining = _secondsUntilNextSync.value - 1
                if (remaining <= 0) {
                    _secondsUntilNextSync.value = _refreshIntervalMinutes.value.coerceIn(1, 5) * 60
                    performLiveSyncCycle()
                } else {
                    _secondsUntilNextSync.value = remaining
                }
            }
        }
    }

    fun onSearchQueryChanged(value: String) {
        _searchQuery.value = value
    }

    fun onSortModeSelected(mode: OfferSortMode) {
        _sortMode.value = mode
    }

    fun dismissBanner() {
        _statusBanner.value = null
    }

    fun compareProduct(queryOverride: String? = null, saveToHistory: Boolean = true) {
        val targetQuery = (queryOverride ?: _searchQuery.value).trim()
        if (targetQuery.isBlank()) {
            _statusBanner.value = "Enter a product or grocery item to compare."
            return
        }
        if (queryOverride != null) {
            _searchQuery.value = queryOverride
        }
        viewModelScope.launch {
            _comparisonState.value = UiState.Loading
            val location = _activeLocation.value
            val result = livePriceRepo.compareProductLive(targetQuery, location)
            result.fold(
                onSuccess = { comparison ->
                    pollingPausedForAppCheck = false
                    _comparisonState.value = UiState.Success(comparison)
                    _secondsUntilNextSync.value = _refreshIntervalMinutes.value.coerceIn(1, 5) * 60
                    if (saveToHistory && comparison.lowestOffer != null) {
                        firestoreRepo.saveComparison(currentUserId, comparison)
                    }
                    evaluateCurrentAlertsAgainstComparison(comparison)
                },
                onFailure = { error ->
                    if (isAppCheckMessage(error.localizedMessage)) {
                        pollingPausedForAppCheck = true
                    }
                    _comparisonState.value = UiState.Error(
                        error.localizedMessage ?: "Unable to fetch live prices right now."
                    )
                }
            )
        }
    }

    fun updateOfferFromLiveWebsite(quote: LiveWebsiteProductQuote) {
        val current = (_comparisonState.value as? UiState.Success)?.data ?: return
        val updated = livePriceRepo.applyLiveWebViewQuote(current, quote, _activeLocation.value)
        _comparisonState.value = UiState.Success(updated)
        viewModelScope.launch {
            if (updated.lowestOffer != null) {
                firestoreRepo.saveComparison(currentUserId, updated)
                evaluateCurrentAlertsAgainstComparison(updated)
            }
        }
    }

    private suspend fun evaluateCurrentAlertsAgainstComparison(comparison: LiveComparisonResult) {
        val best = comparison.lowestOffer ?: return
        val currentAlerts = (alertsState.value as? UiState.Success)?.data ?: return
        val matchingAlerts = currentAlerts.filter { alert ->
            alert.active && (
                alert.productName.equals(comparison.normalizedProductName, ignoreCase = true) ||
                    alert.productName.equals(comparison.query, ignoreCase = true)
                )
        }
        for (alert in matchingAlerts) {
            val wasTriggered = alert.triggered
            val updateResult = firestoreRepo.updateAlertLivePrice(
                userId = currentUserId,
                alertId = alert.id,
                bestPrice = best.effectiveTotal,
                bestPlatform = best.platform.displayName,
                bestStore = "${best.nearestStoreName} (${best.storeDistanceKm} km)",
                locationLabel = _activeLocation.value.fullLabel,
                targetPrice = alert.targetPrice
            )
            if (updateResult.getOrNull() == true && !wasTriggered) {
                dispatchDropNotification(
                    alertId = alert.id,
                    productName = alert.productName,
                    platform = best.platform.displayName,
                    nearestStore = best.nearestStoreName,
                    droppedPrice = best.effectiveTotal,
                    targetPrice = alert.targetPrice
                )
            }
        }
    }

    fun triggerManualLiveSync() {
        pollingPausedForAppCheck = false
        _secondsUntilNextSync.value = _refreshIntervalMinutes.value.coerceIn(1, 5) * 60
        viewModelScope.launch {
            performLiveSyncCycle()
        }
    }

    private suspend fun performLiveSyncCycle() {
        val currentComparison = (_comparisonState.value as? UiState.Success)?.data
        if (currentComparison != null) {
            livePriceRepo.compareProductLive(currentComparison.query, _activeLocation.value)
                .onSuccess { refreshed ->
                    pollingPausedForAppCheck = false
                    _comparisonState.value = UiState.Success(refreshed)
                }
                .onFailure { err ->
                    if (isAppCheckMessage(err.localizedMessage)) {
                        pollingPausedForAppCheck = true
                        return
                    }
                }
        }

        val currentAlerts = (alertsState.value as? UiState.Success)?.data.orEmpty()
            .filter { it.active }
        if (currentAlerts.isEmpty()) return

        _isSyncingAlerts.value = true
        try {
            val updatesResult = livePriceRepo.refreshActiveAlertsLive(
                alerts = currentAlerts,
                location = _activeLocation.value
            )
            updatesResult.onSuccess { updates ->
                val alertById = currentAlerts.associateBy { it.id }
                for (update in updates) {
                    val alert = alertById[update.alertId] ?: continue
                    val previouslyTriggered = alert.triggered
                    val triggeredRes = firestoreRepo.updateAlertLivePrice(
                        userId = currentUserId,
                        alertId = alert.id,
                        bestPrice = update.bestPrice,
                        bestPlatform = update.bestPlatform,
                        bestStore = update.bestStore,
                        locationLabel = _activeLocation.value.fullLabel,
                        targetPrice = alert.targetPrice
                    )
                    val isNowTriggered = triggeredRes.getOrNull() == true
                    if (isNowTriggered && (!previouslyTriggered || update.bestPrice < alert.currentBestPrice)) {
                        dispatchDropNotification(
                            alertId = alert.id,
                            productName = alert.productName,
                            platform = update.bestPlatform,
                            nearestStore = update.bestStore,
                            droppedPrice = update.bestPrice,
                            targetPrice = alert.targetPrice
                        )
                    }
                }
            }.onFailure { err ->
                if (isAppCheckMessage(err.localizedMessage)) {
                    pollingPausedForAppCheck = true
                }
                Log.w(TAG, "Live alert sync failed: ${err.message}")
            }
        } finally {
            _isSyncingAlerts.value = false
        }
    }

    private suspend fun dispatchDropNotification(
        alertId: String,
        productName: String,
        platform: String,
        nearestStore: String,
        droppedPrice: Double,
        targetPrice: Double
    ) {
        firestoreRepo.createPriceDropNotification(
            userId = currentUserId,
            alertId = alertId,
            productName = productName,
            platform = platform,
            nearestStore = nearestStore,
            droppedPrice = droppedPrice,
            targetPrice = targetPrice,
            locationLabel = _activeLocation.value.fullLabel
        )
        if (_notificationsEnabled.value) {
            PriceNotificationHelper.showPriceDropNotification(
                context = appContext,
                notificationId = alertId.hashCode(),
                productName = productName,
                platform = platform,
                nearestStore = nearestStore,
                droppedPrice = droppedPrice,
                targetPrice = targetPrice
            )
        }
        _statusBanner.value = "Price drop alert: $productName hit ₹${droppedPrice.toInt()} on $platform!"
    }

    fun selectLocation(location: DeliveryLocation) {
        _activeLocation.value = location
        viewModelScope.launch {
            val res = firestoreRepo.updateLocation(currentUserId, location)
            res.onSuccess {
                _statusBanner.value = "Location set to ${location.fullLabel}"
                val activeQuery = _searchQuery.value.trim()
                if (activeQuery.isNotBlank() && _comparisonState.value is UiState.Success) {
                    compareProduct(activeQuery, saveToHistory = false)
                }
            }.onFailure { err ->
                _statusBanner.value = err.localizedMessage ?: "Failed to save location."
            }
        }
    }

    fun detectGpsLocation() {
        viewModelScope.launch {
            _isDetectingLocation.value = true
            val detected = LocationHelper.detectCurrentLocation(appContext)
            _isDetectingLocation.value = false
            detected.onSuccess { loc ->
                selectLocation(loc)
            }.onFailure { err ->
                _statusBanner.value = err.localizedMessage ?: "Could not detect location."
            }
        }
    }

    fun updateRefreshInterval(minutes: Int, notificationsEnabled: Boolean = _notificationsEnabled.value) {
        val clamped = minutes.coerceIn(1, 5)
        _refreshIntervalMinutes.value = clamped
        _notificationsEnabled.value = notificationsEnabled
        _secondsUntilNextSync.value = clamped * 60
        viewModelScope.launch {
            firestoreRepo.updateRefreshSettings(currentUserId, clamped, notificationsEnabled)
                .onFailure { err ->
                    _statusBanner.value = err.localizedMessage ?: "Failed to update refresh interval."
                }
        }
    }

    fun createPriceAlert(
        productName: String,
        category: String,
        unitLabel: String,
        targetPrice: Double,
        currentBestPrice: Double,
        currentBestPlatform: String,
        currentBestStore: String
    ) {
        viewModelScope.launch {
            val res = firestoreRepo.createPriceAlert(
                userId = currentUserId,
                productName = productName,
                category = category,
                unitLabel = unitLabel,
                targetPrice = targetPrice,
                currentBestPrice = currentBestPrice,
                currentBestPlatform = currentBestPlatform,
                currentBestStore = currentBestStore,
                locationLabel = _activeLocation.value.fullLabel
            )
            res.onSuccess { alertId ->
                _statusBanner.value = "Alert armed for $productName below ₹${targetPrice.toInt()}"
                if (currentBestPrice > 0.0 && currentBestPrice <= targetPrice) {
                    dispatchDropNotification(
                        alertId = alertId,
                        productName = productName,
                        platform = currentBestPlatform.ifBlank { "Lowest Store" },
                        nearestStore = currentBestStore.ifBlank { _activeLocation.value.area },
                        droppedPrice = currentBestPrice,
                        targetPrice = targetPrice
                    )
                }
            }.onFailure { err ->
                _statusBanner.value = err.localizedMessage ?: "Could not create alert."
            }
        }
    }

    fun updateAlertThreshold(alert: PriceAlert, newTargetPrice: Double, active: Boolean) {
        viewModelScope.launch {
            firestoreRepo.updateAlertThreshold(
                userId = currentUserId,
                alertId = alert.id,
                targetPrice = newTargetPrice,
                active = active,
                currentBestPrice = alert.currentBestPrice
            ).onSuccess {
                _statusBanner.value = if (active) {
                    "Updated ${alert.productName} threshold to ₹${newTargetPrice.toInt()}"
                } else {
                    "Paused alert for ${alert.productName}"
                }
            }.onFailure { err ->
                _statusBanner.value = err.localizedMessage ?: "Failed to update alert."
            }
        }
    }

    fun deleteAlert(alertId: String) {
        viewModelScope.launch {
            firestoreRepo.deletePriceAlert(currentUserId, alertId)
                .onFailure { err ->
                    _statusBanner.value = err.localizedMessage ?: "Failed to delete alert."
                }
        }
    }

    fun deleteComparison(comparisonId: String) {
        viewModelScope.launch {
            firestoreRepo.deleteComparison(currentUserId, comparisonId)
        }
    }

    fun markNotificationRead(notificationId: String, read: Boolean) {
        viewModelScope.launch {
            firestoreRepo.markNotificationRead(currentUserId, notificationId, read)
        }
    }

    fun deleteNotification(notificationId: String) {
        viewModelScope.launch {
            firestoreRepo.deleteNotification(currentUserId, notificationId)
        }
    }

    private companion object {
        const val TAG = "PricePulseVM"
        const val STOP_TIMEOUT_MS = 5000L
    }
}
