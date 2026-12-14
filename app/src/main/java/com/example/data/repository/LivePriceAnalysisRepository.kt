package com.example.data.repository

import android.util.Log
import com.example.core.AppCheckRuntimeState
import com.example.core.DeliveryLocation
import com.example.data.model.AlertLiveCheckResult
import com.example.data.model.BuyVerdict
import com.example.data.model.CommercePlatform
import com.example.data.model.LiveComparisonResult
import com.example.data.model.PlatformOffer
import com.example.data.model.PriceAlert
import com.example.data.model.PriceTrendPoint
import com.example.data.model.ProductCategories
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import com.google.firebase.appcheck.FirebaseAppCheck
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private const val TAG = "LivePriceAnalysisRepo"
private const val PRIMARY_MODEL_NAME = "gemini-4-hydrogen"
private const val FALLBACK_MODEL_NAME = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

class LivePriceAnalysisRepository {

    private val comparisonSchema = Schema.obj(
        properties = mapOf(
            "normalizedProductName" to Schema.string(description = "Clean product name including brand and quantity"),
            "category" to Schema.enumeration(
                values = ProductCategories.all,
                description = "Exact matching category"
            ),
            "unitLabel" to Schema.string(description = "Standard pack size or unit e.g. 1 kg, 500 ml, 1 unit"),
            "buyVerdict" to Schema.enumeration(
                values = listOf("BUY_NOW", "FAIR_PRICE", "WAIT_FOR_DROP"),
                description = "Buying recommendation based on current hyperlocal pricing vs trend"
            ),
            "analysisSummary" to Schema.string(description = "Concise 2-sentence live price analysis explaining cheapest platform, fees, and savings"),
            "nearestStoreInsight" to Schema.string(description = "1-sentence insight about nearest dark-stores or fulfillment hubs for this pincode"),
            "offers" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "platform" to Schema.enumeration(
                            values = CommercePlatform.entries.map { it.displayName },
                            description = "Platform name"
                        ),
                        "nearestStoreName" to Schema.string(description = "Nearest dark-store, fulfillment center, or local hub near the selected area/pincode"),
                        "storeDistanceKm" to Schema.double(description = "Distance to nearest store in km"),
                        "deliveryEtaMinutes" to Schema.integer(description = "Estimated delivery time in minutes"),
                        "listedPrice" to Schema.double(description = "Current selling price in INR"),
                        "deliveryFee" to Schema.double(description = "Delivery + handling fee in INR"),
                        "mrp" to Schema.double(description = "Maximum Retail Price in INR"),
                        "inStock" to Schema.boolean(description = "Whether currently in stock at the nearest store"),
                        "stockNote" to Schema.string(description = "Short stock or deal note")
                    )
                ),
                description = "Exactly 8 offers covering Amazon, Flipkart, Zepto, Blinkit, Instamart, BigBasket, CityMall, and Meesho"
            ),
            "priceTrend" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "timeLabel" to Schema.string(description = "Short time label such as -25m, -20m, -15m, -10m, -5m, Live"),
                        "lowestPrice" to Schema.double(description = "Lowest price across platforms at this interval in INR"),
                        "marketAverage" to Schema.double(description = "Average price across platforms at this interval in INR")
                    )
                ),
                description = "6 chronological 5-minute interval price trend points ending with Live"
            )
        )
    )

    private val alertBatchSchema = Schema.obj(
        properties = mapOf(
            "updates" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "alertId" to Schema.string(description = "Exact alertId passed in prompt"),
                        "bestPrice" to Schema.double(description = "Current live lowest effective total price in INR"),
                        "bestPlatform" to Schema.enumeration(
                            values = CommercePlatform.entries.map { it.displayName },
                            description = "Platform currently offering the lowest price"
                        ),
                        "bestStore" to Schema.string(description = "Nearest store or dark-store name with distance"),
                        "deliveryEtaMinutes" to Schema.integer(description = "Delivery ETA in minutes")
                    )
                ),
                description = "Live price update for each requested alertId"
            )
        )
    )

    private fun buildJsonConfig(
        schema: Schema,
        level: ThinkingLevel,
        temp: Float
    ) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = schema
        temperature = temp
        maxOutputTokens = 8192
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryComparisonModel by lazy {
        Firebase.ai.generativeModel(
            modelName = PRIMARY_MODEL_NAME,
            generationConfig = buildJsonConfig(comparisonSchema, ThinkingLevel.LOW, 0.35f)
        )
    }

    private val fallbackComparisonModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FALLBACK_MODEL_NAME,
            generationConfig = buildJsonConfig(comparisonSchema, ThinkingLevel.MINIMAL, 0.35f)
        )
    }

    private val primaryAlertBatchModel by lazy {
        Firebase.ai.generativeModel(
            modelName = PRIMARY_MODEL_NAME,
            generationConfig = buildJsonConfig(alertBatchSchema, ThinkingLevel.LOW, 0.4f)
        )
    }

    private val fallbackAlertBatchModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FALLBACK_MODEL_NAME,
            generationConfig = buildJsonConfig(alertBatchSchema, ThinkingLevel.MINIMAL, 0.4f)
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private fun isAppCheckFailure(e: Exception): Boolean {
        val msg = e.message.orEmpty().lowercase()
        return "app check" in msg || "appcheck" in msg
    }

    private suspend fun streamJsonWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        prompt: String,
        allowAppCheckRefresh: Boolean = true
    ): String {
        suspend fun collectStream(model: GenerativeModel): String {
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                }
            }
            return buffer.toString()
        }

        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { collectStream(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (isAppCheckFailure(e)) {
                if (allowAppCheckRefresh) {
                    Log.w(TAG, "App Check error with ${AppCheckRuntimeState.activeProvider}; forcing token refresh and retrying once", e)
                    try {
                        FirebaseAppCheck.getInstance().getAppCheckToken(true).await()
                        return streamJsonWithFallback(primary, fallback, prompt, allowAppCheckRefresh = false)
                    } catch (refreshError: CancellationException) {
                        throw refreshError
                    } catch (refreshError: Exception) {
                        Log.e(TAG, "Forced App Check token refresh failed (${AppCheckRuntimeState.activeProvider})", refreshError)
                        throw IllegalStateException(
                            "Firebase App Check verification failed (${AppCheckRuntimeState.activeProvider}): ${refreshError.localizedMessage ?: e.localizedMessage}",
                            refreshError
                        )
                    }
                }
                throw IllegalStateException(
                    "Firebase App Check token rejected (${AppCheckRuntimeState.activeProvider}). ${e.localizedMessage.orEmpty()}",
                    e
                )
            }
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { collectStream(fallback) }
    }

    suspend fun compareProductLive(
        query: String,
        location: DeliveryLocation
    ): Result<LiveComparisonResult> {
        val cleanQuery = query.trim()
        if (cleanQuery.isBlank()) {
            return Result.failure(IllegalArgumentException("Enter a product or grocery item to compare."))
        }
        val timestampText = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())
        val prompt = buildString {
            appendLine("You are PricePulse, a real-time Indian multi-platform price intelligence engine.")
            appendLine("Compare the product/grocery item: \"$cleanQuery\"")
            appendLine("Selected delivery location: ${location.area}, ${location.city}, Pincode: ${location.pincode} (Lat ${location.latitude}, Lng ${location.longitude}).")
            appendLine("Current live check time: $timestampText.")
            appendLine()
            appendLine("Requirements:")
            appendLine("1. Return realistic Indian retail/quick-commerce INR pricing for ALL 8 platforms: Amazon, Flipkart, Zepto, Blinkit, Instamart, BigBasket, CityMall, and Meesho.")
            appendLine("2. Tailor nearestStoreName, storeDistanceKm, deliveryEtaMinutes, deliveryFee, and local availability specifically to ${location.area}, ${location.city} (${location.pincode}).")
            appendLine("3. Quick-commerce platforms (Zepto, Blinkit, Instamart) should reflect realistic dark-store distances (0.4-3.5 km) and 8-22 min ETAs; BigBasket & Amazon Fresh 45-180 min; Flipkart/CityMall/Meesho realistic hyperlocal or regional hub ETAs.")
            appendLine("4. If a platform rarely carries a niche item (e.g. fresh milk on Meesho), mark inStock=false with a realistic stockNote, while still giving a realistic catalog price or nearest alternative.")
            appendLine("5. Provide 6 chronological 5-minute interval trend points (-25m, -20m, -15m, -10m, -5m, Live) showing realistic micro-fluctuations across dark-stores and surge fees.")
            appendLine("6. Provide a clear buyVerdict, a sharp 2-sentence analysisSummary highlighting total effective cost (listedPrice + deliveryFee), and a 1-sentence nearestStoreInsight.")
        }

        return try {
            val jsonText = streamJsonWithFallback(
                primary = primaryComparisonModel,
                fallback = fallbackComparisonModel,
                prompt = prompt
            )
            if (jsonText.isBlank()) {
                return Result.failure(IllegalStateException("Live price engine returned an empty response."))
            }

            val parsed = parseComparisonJson(jsonText, cleanQuery, location)
            Result.success(parsed)
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Live comparison timed out for $cleanQuery", e)
            Result.failure(
                IllegalStateException("Live price check timed out. Please retry.")
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Live comparison failed for $cleanQuery", e)
            Result.failure(e)
        }
    }

    suspend fun refreshActiveAlertsLive(
        alerts: List<PriceAlert>,
        location: DeliveryLocation
    ): Result<List<AlertLiveCheckResult>> {
        if (alerts.isEmpty()) return Result.success(emptyList())
        val timestampText = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())
        val prompt = buildString {
            appendLine("You are PricePulse's live price-drop monitor running a <=5-minute refresh cycle.")
            appendLine("Location: ${location.area}, ${location.city}, Pincode: ${location.pincode}. Timestamp: $timestampText.")
            appendLine("Evaluate the current lowest effective INR price across Amazon, Flipkart, Zepto, Blinkit, Instamart, BigBasket, CityMall, and Meesho for these tracked items:")
            alerts.take(15).forEach { alert ->
                appendLine("- alertId=${alert.id} | product=\"${alert.productName}\" (${alert.unitLabel}, ${alert.category}) | previousBest=₹${alert.currentBestPrice} | userTargetThreshold=₹${alert.targetPrice}")
            }
            appendLine("Return realistic live hyperlocal INR prices reflecting fresh flash deals, surge changes, or dark-store discounts for each exact alertId.")
        }

        return try {
            val jsonText = streamJsonWithFallback(
                primary = primaryAlertBatchModel,
                fallback = fallbackAlertBatchModel,
                prompt = prompt
            )
            if (jsonText.isBlank()) {
                return Result.failure(IllegalStateException("Live alert monitor returned an empty response."))
            }

            val root = JSONObject(jsonText)
            val updatesArray = root.optJSONArray("updates")
            val results = mutableListOf<AlertLiveCheckResult>()
            if (updatesArray != null) {
                for (i in 0 until updatesArray.length()) {
                    val obj = updatesArray.optJSONObject(i) ?: continue
                    val alertId = obj.optString("alertId").trim()
                    val bestPrice = obj.optDouble("bestPrice", 0.0)
                    if (alertId.isNotBlank() && bestPrice > 0.0) {
                        results.add(
                            AlertLiveCheckResult(
                                alertId = alertId,
                                bestPrice = bestPrice,
                                bestPlatform = obj.optString("bestPlatform", "Zepto"),
                                bestStore = obj.optString("bestStore", "${location.area} Hub"),
                                deliveryEtaMinutes = obj.optInt("deliveryEtaMinutes", 15).coerceAtLeast(5)
                            )
                        )
                    }
                }
            }
            Result.success(results)
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Alert refresh timed out", e)
            Result.failure(IllegalStateException("Live alert check timed out. Please retry."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Alert refresh failed", e)
            Result.failure(e)
        }
    }

    private fun parseComparisonJson(
        jsonText: String,
        originalQuery: String,
        location: DeliveryLocation
    ): LiveComparisonResult {
        val root = JSONObject(jsonText)
        val normalizedName = root.optString("normalizedProductName", originalQuery).ifBlank { originalQuery }
        val category = ProductCategories.normalize(root.optString("category"))
        val unitLabel = root.optString("unitLabel", "1 unit").ifBlank { "1 unit" }
        val buyVerdict = BuyVerdict.safeValueOf(root.optString("buyVerdict"))
        val analysisSummary = root.optString("analysisSummary", "Live multi-platform analysis complete.")
        val nearestStoreInsight = root.optString("nearestStoreInsight", "Checked nearest hubs around ${location.pincode}.")

        val rawOffers = mutableListOf<PlatformOffer>()
        val offersJson = root.optJSONArray("offers")
        val seenPlatforms = mutableSetOf<CommercePlatform>()

        if (offersJson != null) {
            for (i in 0 until offersJson.length()) {
                val obj = offersJson.optJSONObject(i) ?: continue
                val platform = CommercePlatform.fromNameOrNull(obj.optString("platform")) ?: continue
                if (!seenPlatforms.add(platform)) continue

                val listed = obj.optDouble("listedPrice", 0.0).coerceAtLeast(1.0)
                val fee = obj.optDouble("deliveryFee", 0.0).coerceAtLeast(0.0)
                val mrp = obj.optDouble("mrp", listed).coerceAtLeast(listed)
                val total = listed + fee
                val discountPct = if (mrp > listed) {
                    (((mrp - listed) / mrp) * 100.0).roundToInt().coerceIn(0, 95)
                } else {
                    0
                }
                rawOffers.add(
                    PlatformOffer(
                        platform = platform,
                        nearestStoreName = obj.optString("nearestStoreName", "${platform.displayName} ${location.area} Hub"),
                        storeDistanceKm = (obj.optDouble("storeDistanceKm", 1.5) * 10.0).roundToInt() / 10.0,
                        deliveryEtaMinutes = obj.optInt("deliveryEtaMinutes", 15).coerceAtLeast(5),
                        listedPrice = listed,
                        deliveryFee = fee,
                        effectiveTotal = total,
                        mrp = mrp,
                        discountPercent = discountPct,
                        inStock = obj.optBoolean("inStock", true),
                        stockNote = obj.optString("stockNote", "In stock"),
                        priceDeltaFromAvgPercent = 0.0
                    )
                )
            }
        }

        val inStockOffers = rawOffers.filter { it.inStock }
        val activePool = inStockOffers.ifEmpty { rawOffers }
        val avgPrice = if (activePool.isNotEmpty()) {
            activePool.map { it.effectiveTotal }.average()
        } else {
            0.0
        }

        val sortedOffers = rawOffers
            .map { offer ->
                val deltaPct = if (avgPrice > 0.0) {
                    (((offer.effectiveTotal - avgPrice) / avgPrice) * 1000.0).roundToInt() / 10.0
                } else {
                    0.0
                }
                offer.copy(priceDeltaFromAvgPercent = deltaPct)
            }
            .sortedWith(compareByDescending<PlatformOffer> { it.inStock }.thenBy { it.effectiveTotal })

        val lowest = sortedOffers.firstOrNull { it.inStock } ?: sortedOffers.firstOrNull()
        val highest = sortedOffers.lastOrNull { it.inStock } ?: sortedOffers.lastOrNull()
        val savingsAmount = if (lowest != null && highest != null) {
            (highest.effectiveTotal - lowest.effectiveTotal).coerceAtLeast(0.0)
        } else {
            0.0
        }
        val savingsPercent = if (lowest != null && highest != null && highest.effectiveTotal > 0.0) {
            ((savingsAmount / highest.effectiveTotal) * 1000.0).roundToInt() / 10.0
        } else {
            0.0
        }

        val trendPoints = mutableListOf<PriceTrendPoint>()
        val trendJson = root.optJSONArray("priceTrend")
        if (trendJson != null) {
            for (i in 0 until trendJson.length()) {
                val obj = trendJson.optJSONObject(i) ?: continue
                val low = obj.optDouble("lowestPrice", lowest?.effectiveTotal ?: 0.0)
                val avg = obj.optDouble("marketAverage", avgPrice)
                if (low > 0.0 && avg > 0.0) {
                    trendPoints.add(
                        PriceTrendPoint(
                            timeLabel = obj.optString("timeLabel", "-${(5 - i) * 5}m"),
                            lowestPrice = low,
                            marketAverage = avg
                        )
                    )
                }
            }
        }
        if (trendPoints.isEmpty() && lowest != null) {
            val baseLow = lowest.effectiveTotal
            val baseAvg = if (avgPrice > 0.0) avgPrice else baseLow * 1.08
            val offsets = listOf(1.04, 1.03, 1.05, 1.02, 1.01, 1.0)
            val labels = listOf("-25m", "-20m", "-15m", "-10m", "-5m", "Live")
            labels.forEachIndexed { idx, label ->
                trendPoints.add(
                    PriceTrendPoint(
                        timeLabel = label,
                        lowestPrice = (baseLow * offsets[idx]).roundToInt().toDouble(),
                        marketAverage = (baseAvg * (1.0 + abs(offsets[idx] - 1.0) * 0.5)).roundToInt().toDouble()
                    )
                )
            }
        }

        return LiveComparisonResult(
            query = originalQuery,
            normalizedProductName = normalizedName,
            category = category,
            unitLabel = unitLabel,
            locationLabel = location.shortLabel,
            pincode = location.pincode,
            offers = sortedOffers,
            lowestOffer = lowest,
            highestOffer = highest,
            savingsAmount = savingsAmount,
            savingsPercent = savingsPercent,
            marketAveragePrice = avgPrice,
            buyVerdict = buyVerdict,
            analysisSummary = analysisSummary,
            nearestStoreInsight = nearestStoreInsight,
            priceTrendPoints = trendPoints,
            fetchedAtMillis = System.currentTimeMillis()
        )
    }
}
