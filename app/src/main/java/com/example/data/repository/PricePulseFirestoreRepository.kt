package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.core.DeliveryLocation
import com.example.core.LocationHelper
import com.example.core.OperationType
import com.example.core.handleFirestoreError
import com.example.data.model.LiveComparisonResult
import com.example.data.model.PriceAlert
import com.example.data.model.PriceDropNotification
import com.example.data.model.ProductCategories
import com.example.data.model.SavedComparison
import com.example.data.model.UserProfile
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class PricePulseFirestoreRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireAuthenticatedUser(expectedUserId: String): String {
        val uid = auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
        check(uid == expectedUserId) { "Signed-in user mismatch; refusing cross-user operation." }
        return uid
    }

    fun observeUserProfile(userId: String): Flow<UserProfile?> = flow {
        require(userId.isNotBlank()) { "User ID must not be blank." }
        val path = "users/$userId"
        emitAll(
            db.collection("users").document(userId)
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(
                            UserProfile::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    } else {
                        null
                    }
                }
                .catch { error ->
                    handleFlowError(error, OperationType.GET, path, userId)
                    throw error
                }
        )
    }

    suspend fun ensureUserProfile(userId: String, displayName: String): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireAuthenticatedUser(userId)
            val docRef = db.collection("users").document(uid)
            val existing = docRef.get().await()
            if (!existing.exists()) {
                val defaultLoc = LocationHelper.defaultLocation
                val safeName = displayName.trim().ifBlank { "PricePulse Shopper" }.take(80)
                val payload = mapOf(
                    "userId" to uid,
                    "displayName" to safeName,
                    "city" to defaultLoc.city,
                    "area" to defaultLoc.area,
                    "pincode" to defaultLoc.pincode,
                    "latitude" to defaultLoc.latitude,
                    "longitude" to defaultLoc.longitude,
                    "refreshIntervalMinutes" to 3L,
                    "notificationsEnabled" to true,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateLocation(userId: String, location: DeliveryLocation): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireAuthenticatedUser(userId)
            val safeCity = location.city.trim().ifBlank { "Bengaluru" }.take(80)
            val safeArea = location.area.trim().take(120)
            val rawPin = location.pincode.trim().filter { it.isLetterOrDigit() }.take(12)
            val safePin = if (rawPin.length >= 4) rawPin else "560038"
            val docRef = db.collection("users").document(uid)
            val snapshot = docRef.get().await()
            if (!snapshot.exists()) {
                val safeName = auth.currentUser?.displayName?.trim().orEmpty()
                    .ifBlank { "PricePulse Shopper" }.take(80)
                docRef.set(
                    mapOf(
                        "userId" to uid,
                        "displayName" to safeName,
                        "city" to safeCity,
                        "area" to safeArea,
                        "pincode" to safePin,
                        "latitude" to location.latitude.coerceIn(-90.0, 90.0),
                        "longitude" to location.longitude.coerceIn(-180.0, 180.0),
                        "refreshIntervalMinutes" to 3L,
                        "notificationsEnabled" to true,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                docRef.update(
                    mapOf(
                        "city" to safeCity,
                        "area" to safeArea,
                        "pincode" to safePin,
                        "latitude" to location.latitude.coerceIn(-90.0, 90.0),
                        "longitude" to location.longitude.coerceIn(-180.0, 180.0),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateRefreshSettings(
        userId: String,
        intervalMinutes: Int,
        notificationsEnabled: Boolean
    ): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireAuthenticatedUser(userId)
            val clampedInterval = intervalMinutes.coerceIn(1, 5).toLong()
            val docRef = db.collection("users").document(uid)
            docRef.update(
                mapOf(
                    "refreshIntervalMinutes" to clampedInterval,
                    "notificationsEnabled" to notificationsEnabled,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    fun observePriceAlerts(userId: String): Flow<List<PriceAlert>> = flow {
        require(userId.isNotBlank()) { "User ID must not be blank." }
        val path = "users/$userId/priceAlerts"
        emitAll(
            db.collection("users").document(userId).collection("priceAlerts")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        PriceAlert::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    handleFlowError(error, OperationType.LIST, path, userId)
                    throw error
                }
        )
    }

    suspend fun createPriceAlert(
        userId: String,
        productName: String,
        category: String,
        unitLabel: String,
        targetPrice: Double,
        currentBestPrice: Double,
        currentBestPlatform: String,
        currentBestStore: String,
        locationLabel: String
    ): Result<String> {
        var docPath = "users/$userId/priceAlerts"
        return try {
            val uid = requireAuthenticatedUser(userId)
            val safeName = productName.trim().take(120)
            require(safeName.isNotBlank()) { "Product name is required." }
            require(targetPrice > 0.0 && targetPrice <= 1_000_000.0) {
                "Target price must be between ₹1 and ₹10,00,000."
            }
            val safeBest = currentBestPrice.coerceIn(0.0, 1_000_000.0)
            val triggered = safeBest > 0.0 && safeBest <= targetPrice
            val docRef = db.collection("users").document(uid)
                .collection("priceAlerts").document()
            docPath = docRef.path
            val payload = mapOf(
                "userId" to uid,
                "productName" to safeName,
                "category" to ProductCategories.normalize(category),
                "unitLabel" to unitLabel.trim().ifBlank { "1 unit" }.take(40),
                "targetPrice" to targetPrice,
                "currentBestPrice" to safeBest,
                "currentBestPlatform" to currentBestPlatform.trim().take(40),
                "currentBestStore" to currentBestStore.trim().take(120),
                "locationLabel" to locationLabel.trim().ifBlank { "Bengaluru 560038" }.take(120),
                "active" to true,
                "triggered" to triggered,
                "lastCheckedAt" to FieldValue.serverTimestamp(),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateAlertThreshold(
        userId: String,
        alertId: String,
        targetPrice: Double,
        active: Boolean,
        currentBestPrice: Double
    ): Result<Unit> {
        val docPath = "users/$userId/priceAlerts/$alertId"
        return try {
            val uid = requireAuthenticatedUser(userId)
            require(alertId.isNotBlank()) { "Alert ID is required." }
            require(targetPrice > 0.0 && targetPrice <= 1_000_000.0) {
                "Target price must be positive."
            }
            val triggered = active && currentBestPrice > 0.0 && currentBestPrice <= targetPrice
            db.collection("users").document(uid)
                .collection("priceAlerts").document(alertId)
                .update(
                    mapOf(
                        "targetPrice" to targetPrice,
                        "active" to active,
                        "triggered" to triggered,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateAlertLivePrice(
        userId: String,
        alertId: String,
        bestPrice: Double,
        bestPlatform: String,
        bestStore: String,
        locationLabel: String,
        targetPrice: Double
    ): Result<Boolean> {
        val docPath = "users/$userId/priceAlerts/$alertId"
        return try {
            val uid = requireAuthenticatedUser(userId)
            require(alertId.isNotBlank()) { "Alert ID is required." }
            val safePrice = bestPrice.coerceIn(0.0, 1_000_000.0)
            val isDropTriggered = safePrice > 0.0 && safePrice <= targetPrice
            db.collection("users").document(uid)
                .collection("priceAlerts").document(alertId)
                .update(
                    mapOf(
                        "currentBestPrice" to safePrice,
                        "currentBestPlatform" to bestPlatform.trim().take(40),
                        "currentBestStore" to bestStore.trim().take(120),
                        "locationLabel" to locationLabel.trim().ifBlank { "Bengaluru 560038" }.take(120),
                        "triggered" to isDropTriggered,
                        "lastCheckedAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(isDropTriggered)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deletePriceAlert(userId: String, alertId: String): Result<Unit> {
        val docPath = "users/$userId/priceAlerts/$alertId"
        return try {
            val uid = requireAuthenticatedUser(userId)
            require(alertId.isNotBlank()) { "Alert ID is required." }
            db.collection("users").document(uid)
                .collection("priceAlerts").document(alertId)
                .delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    fun observeComparisons(userId: String): Flow<List<SavedComparison>> = flow {
        require(userId.isNotBlank()) { "User ID must not be blank." }
        val path = "users/$userId/comparisons"
        emitAll(
            db.collection("users").document(userId).collection("comparisons")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        SavedComparison::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    handleFlowError(error, OperationType.LIST, path, userId)
                    throw error
                }
        )
    }

    suspend fun saveComparison(userId: String, result: LiveComparisonResult): Result<Unit> {
        var docPath = "users/$userId/comparisons"
        return try {
            val uid = requireAuthenticatedUser(userId)
            val best = result.lowestOffer ?: return Result.failure(IllegalStateException("No offers to save."))
            val high = result.highestOffer ?: best
            val docRef = db.collection("users").document(uid)
                .collection("comparisons").document()
            docPath = docRef.path
            val safePin = result.pincode.trim().filter { it.isLetterOrDigit() }.take(12)
                .let { if (it.length >= 4) it else "560038" }
            val payload = mapOf(
                "userId" to uid,
                "query" to result.normalizedProductName.trim().ifBlank { result.query }.take(120),
                "category" to ProductCategories.normalize(result.category),
                "unitLabel" to result.unitLabel.trim().ifBlank { "1 unit" }.take(40),
                "locationLabel" to result.locationLabel.trim().ifBlank { "Bengaluru" }.take(120),
                "pincode" to safePin,
                "bestPlatform" to best.platform.displayName.take(40),
                "bestPrice" to best.effectiveTotal.coerceIn(1.0, 1_000_000.0),
                "highestPrice" to high.effectiveTotal.coerceIn(1.0, 1_000_000.0),
                "savingsAmount" to result.savingsAmount.coerceIn(0.0, 1_000_000.0),
                "savingsPercent" to result.savingsPercent.coerceIn(0.0, 100.0),
                "nearestStoreSummary" to "${best.nearestStoreName} (${best.storeDistanceKm} km, ${best.deliveryEtaMinutes} min)".take(200),
                "analysisSummary" to result.analysisSummary.trim().take(500),
                "platformCount" to result.offers.size.coerceIn(1, 20).toLong(),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteComparison(userId: String, comparisonId: String): Result<Unit> {
        val docPath = "users/$userId/comparisons/$comparisonId"
        return try {
            val uid = requireAuthenticatedUser(userId)
            require(comparisonId.isNotBlank()) { "Comparison ID is required." }
            db.collection("users").document(uid)
                .collection("comparisons").document(comparisonId)
                .delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    fun observeNotifications(userId: String): Flow<List<PriceDropNotification>> = flow {
        require(userId.isNotBlank()) { "User ID must not be blank." }
        val path = "users/$userId/notifications"
        emitAll(
            db.collection("users").document(userId).collection("notifications")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        PriceDropNotification::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    handleFlowError(error, OperationType.LIST, path, userId)
                    throw error
                }
        )
    }

    suspend fun createPriceDropNotification(
        userId: String,
        alertId: String,
        productName: String,
        platform: String,
        nearestStore: String,
        droppedPrice: Double,
        targetPrice: Double,
        locationLabel: String
    ): Result<Unit> {
        var docPath = "users/$userId/notifications"
        return try {
            val uid = requireAuthenticatedUser(userId)
            require(alertId.isNotBlank()) { "Alert ID is required." }
            val docRef = db.collection("users").document(uid)
                .collection("notifications").document()
            docPath = docRef.path
            val payload = mapOf(
                "userId" to uid,
                "alertId" to alertId.take(128),
                "productName" to productName.trim().ifBlank { "Tracked Product" }.take(120),
                "platform" to platform.trim().ifBlank { "Quick Commerce" }.take(40),
                "nearestStore" to nearestStore.trim().take(120),
                "droppedPrice" to droppedPrice.coerceIn(1.0, 1_000_000.0),
                "targetPrice" to targetPrice.coerceIn(1.0, 1_000_000.0),
                "locationLabel" to locationLabel.trim().ifBlank { "Bengaluru 560038" }.take(120),
                "read" to false,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun markNotificationRead(
        userId: String,
        notificationId: String,
        read: Boolean
    ): Result<Unit> {
        val docPath = "users/$userId/notifications/$notificationId"
        return try {
            val uid = requireAuthenticatedUser(userId)
            require(notificationId.isNotBlank()) { "Notification ID is required." }
            db.collection("users").document(uid)
                .collection("notifications").document(notificationId)
                .update(
                    mapOf(
                        "read" to read,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteNotification(userId: String, notificationId: String): Result<Unit> {
        val docPath = "users/$userId/notifications/$notificationId"
        return try {
            val uid = requireAuthenticatedUser(userId)
            require(notificationId.isNotBlank()) { "Notification ID is required." }
            db.collection("users").document(uid)
                .collection("notifications").document(notificationId)
                .delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    private fun handleFlowError(
        error: Throwable,
        operationType: OperationType,
        path: String,
        uid: String
    ) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == uid) {
            handleFirestoreError(exceptionToLog, operationType, path)
        }
    }
}
