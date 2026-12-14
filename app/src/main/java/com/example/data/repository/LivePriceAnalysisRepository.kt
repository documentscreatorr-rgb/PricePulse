package com.example.data.repository

import android.util.Log
import com.example.core.DeliveryLocation
import com.example.data.model.AlertLiveCheckResult
import com.example.data.model.BuyVerdict
import com.example.data.model.CommercePlatform
import com.example.data.model.LiveComparisonResult
import com.example.data.model.PlatformOffer
import com.example.data.model.PriceAlert
import com.example.data.model.PriceTrendPoint
import com.example.data.model.ProductCategories
import com.example.data.model.ProductSuggestionCatalog
import com.example.data.network.LiveWebsitePriceFetcher
import com.example.data.network.LiveWebsiteProductQuote
import kotlinx.coroutines.CancellationException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

private const val TAG = "LivePriceAnalysisRepo"

class LivePriceAnalysisRepository(
    private val websiteFetcher: LiveWebsitePriceFetcher = LiveWebsitePriceFetcher()
) {
    private val rollingTrendHistory = ConcurrentHashMap<String, MutableList<PriceTrendPoint>>()

    suspend fun compareProductLive(
        query: String,
        location: DeliveryLocation
    ): Result<LiveComparisonResult> {
        val cleanQuery = query.trim()
        if (cleanQuery.isBlank()) {
            return Result.failure(IllegalArgumentException("Enter a product or grocery item to compare."))
        }
        return try {
            val quotes = websiteFetcher.fetchAllPlatformsLive(cleanQuery, location)
            val result = buildComparisonResult(
                query = cleanQuery,
                location = location,
                quotes = quotes
            )
            Result.success(result)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Direct website comparison failed for $cleanQuery", e)
            Result.failure(
                IllegalStateException(
                    "Could not reach shopping websites right now. Check your internet connection and retry.",
                    e
                )
            )
        }
    }

    fun applyLiveWebViewQuote(
        current: LiveComparisonResult,
        quote: LiveWebsiteProductQuote,
        location: DeliveryLocation
    ): LiveComparisonResult {
        val existingQuotes = current.offers.map { offer ->
            if (offer.platform == quote.platform) {
                quote
            } else {
                LiveWebsiteProductQuote(
                    platform = offer.platform,
                    verifiedLive = offer.priceVerifiedLive,
                    productTitle = offer.matchedProductTitle,
                    sellingPrice = offer.listedPrice,
                    mrp = offer.mrp,
                    productUrl = offer.productUrl.ifBlank { offer.platform.buildSearchUrl(current.query) },
                    statusNote = offer.stockNote
                )
            }
        }
        return buildComparisonResult(
            query = current.query,
            location = location,
            quotes = existingQuotes
        )
    }

    suspend fun refreshActiveAlertsLive(
        alerts: List<PriceAlert>,
        location: DeliveryLocation
    ): Result<List<AlertLiveCheckResult>> {
        if (alerts.isEmpty()) return Result.success(emptyList())
        return try {
            val results = mutableListOf<AlertLiveCheckResult>()
            for (alert in alerts.take(8)) {
                val quotes = websiteFetcher.fetchAllPlatformsLive(alert.productName, location)
                val bestQuote = quotes
                    .filter { it.verifiedLive && it.sellingPrice > 0.0 }
                    .minByOrNull { it.sellingPrice + it.platform.defaultDeliveryFee }
                if (bestQuote != null) {
                    val effective = bestQuote.sellingPrice + bestQuote.platform.defaultDeliveryFee
                    results.add(
                        AlertLiveCheckResult(
                            alertId = alert.id,
                            bestPrice = effective,
                            bestPlatform = bestQuote.platform.displayName,
                            bestStore = "${bestQuote.platform.primaryDomain} (${location.area})",
                            deliveryEtaMinutes = bestQuote.platform.defaultEtaMinutes
                        )
                    )
                }
            }
            Result.success(results)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Live website alert refresh failed", e)
            Result.failure(e)
        }
    }

    private fun buildComparisonResult(
        query: String,
        location: DeliveryLocation,
        quotes: List<LiveWebsiteProductQuote>
    ): LiveComparisonResult {
        val rawOffers = quotes.map { quote ->
            val platform = quote.platform
            val verified = quote.verifiedLive && quote.sellingPrice > 0.0
            val listed = if (verified) quote.sellingPrice else 0.0
            val fee = if (verified) {
                if (listed >= 499.0 && (platform == CommercePlatform.AMAZON || platform == CommercePlatform.FLIPKART)) {
                    0.0
                } else {
                    platform.defaultDeliveryFee
                }
            } else {
                0.0
            }
            val effective = if (verified) listed + fee else 0.0
            val mrp = if (verified) quote.mrp.coerceAtLeast(listed) else 0.0
            val discountPct = if (verified && mrp > listed) {
                (((mrp - listed) / mrp) * 100.0).roundToInt().coerceIn(0, 95)
            } else {
                0
            }
            val safeUrl = if (platform.isAllowedUrl(quote.productUrl)) {
                quote.productUrl
            } else {
                platform.buildSearchUrl(query)
            }

            PlatformOffer(
                platform = platform,
                nearestStoreName = "${platform.displayName} Online • ${location.area}",
                storeDistanceKm = platform.defaultStoreDistanceKm,
                deliveryEtaMinutes = platform.defaultEtaMinutes,
                listedPrice = listed,
                deliveryFee = fee,
                effectiveTotal = effective,
                mrp = mrp,
                discountPercent = discountPct,
                inStock = verified,
                stockNote = quote.statusNote,
                priceDeltaFromAvgPercent = 0.0,
                matchedProductTitle = quote.productTitle,
                productUrl = safeUrl,
                priceVerifiedLive = verified,
                sourceDomain = platform.primaryDomain
            )
        }

        val liveOffers = rawOffers.filter { it.priceVerifiedLive && it.effectiveTotal > 0.0 }
        val avgPrice = if (liveOffers.isNotEmpty()) {
            liveOffers.map { it.effectiveTotal }.average()
        } else {
            0.0
        }

        val sortedOffers = rawOffers
            .map { offer ->
                val deltaPct = if (offer.priceVerifiedLive && avgPrice > 0.0) {
                    (((offer.effectiveTotal - avgPrice) / avgPrice) * 1000.0).roundToInt() / 10.0
                } else {
                    0.0
                }
                offer.copy(priceDeltaFromAvgPercent = deltaPct)
            }
            .sortedWith(
                compareByDescending<PlatformOffer> { it.priceVerifiedLive }
                    .thenBy { if (it.priceVerifiedLive) it.effectiveTotal else Double.MAX_VALUE }
                    .thenBy { it.platform.ordinal }
            )

        val lowest = sortedOffers.firstOrNull { it.priceVerifiedLive }
        val highest = sortedOffers.lastOrNull { it.priceVerifiedLive }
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

        val liveCount = liveOffers.size
        val buyVerdict = when {
            lowest == null -> BuyVerdict.FAIR_PRICE
            savingsPercent >= 8.0 || lowest.discountPercent >= 12 -> BuyVerdict.BUY_NOW
            lowest.priceDeltaFromAvgPercent > 3.0 -> BuyVerdict.WAIT_FOR_DROP
            else -> BuyVerdict.FAIR_PRICE
        }

        val normalizedName = liveOffers
            .firstOrNull { it.matchedProductTitle.length in 6..85 }
            ?.matchedProductTitle
            ?: query

        val catalogMatch = ProductSuggestionCatalog.suggest(query, emptyList(), maxResults = 1).firstOrNull()
        val category = ProductCategories.normalize(catalogMatch?.category ?: inferCategory(query))
        val unitLabel = extractUnitLabel(normalizedName).ifBlank { extractUnitLabel(query) }.ifBlank { "Live pack" }

        val analysisSummary = when {
            liveCount >= 2 && lowest != null && highest != null -> {
                "Fetched live website prices from $liveCount stores right now. ${lowest.platform.displayName} is lowest at ₹${lowest.effectiveTotal.roundToInt()} (saving ₹${savingsAmount.roundToInt()} vs ${highest.platform.displayName}). Tap 'Live Site' on any remaining store to sync JS-rendered prices."
            }
            liveCount == 1 && lowest != null -> {
                "Synced live website price from ${lowest.platform.displayName} (₹${lowest.effectiveTotal.roundToInt()}). Tap 'Live Site' on Zepto, Blinkit, Instamart, or other stores to load their live browser prices directly inside PricePulse."
            }
            else -> {
                "Connected to all 8 shopping websites. These stores render live prices inside a browser session — tap 'Open Live Sites' or 'Live Site' on any store below to view & auto-sync live website prices."
            }
        }

        val nearestStoreInsight = "Direct HTTPS website links active for ${location.area}, ${location.city} (${location.pincode}). Prices refresh automatically every cycle."

        val trendPoints = recordLiveTrendPoint(
            queryKey = "${query.lowercase(Locale.US)}|${location.pincode}",
            lowestPrice = lowest?.effectiveTotal ?: 0.0,
            avgPrice = avgPrice
        )

        return LiveComparisonResult(
            query = query,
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

    private fun recordLiveTrendPoint(
        queryKey: String,
        lowestPrice: Double,
        avgPrice: Double
    ): List<PriceTrendPoint> {
        if (lowestPrice <= 0.0 || avgPrice <= 0.0) {
            return rollingTrendHistory[queryKey]?.toList().orEmpty()
        }
        val label = SimpleDateFormat("HH:mm", Locale.US).format(Date())
        val list = rollingTrendHistory.computeIfAbsent(queryKey) { mutableListOf() }
        synchronized(list) {
            val point = PriceTrendPoint(
                timeLabel = label,
                lowestPrice = lowestPrice,
                marketAverage = avgPrice
            )
            if (list.lastOrNull()?.timeLabel == label) {
                list[list.lastIndex] = point
            } else {
                list.add(point)
                if (list.size > 6) {
                    list.removeAt(0)
                }
            }
            return list.toList()
        }
    }

    private fun inferCategory(query: String): String {
        val q = query.lowercase()
        return when {
            listOf("milk", "curd", "paneer", "butter", "cheese", "bread", "egg", "banana", "tomato", "onion", "potato").any { it in q } -> "Dairy & Fresh"
            listOf("atta", "rice", "dal", "oil", "ghee", "sugar", "salt", "besan", "poha").any { it in q } -> "Staples"
            listOf("chips", "biscuit", "noodles", "maggi", "coke", "pepsi", "juice", "tea", "coffee", "chocolate").any { it in q } -> "Snacks & Drinks"
            listOf("detergent", "surf", "ariel", "vim", "harpic", "soap", "shampoo", "toothpaste", "diaper").any { it in q } -> "Home & Care"
            listOf("earbuds", "airdopes", "phone", "charger", "cable", "power bank", "headphone", "watch", "laptop").any { it in q } -> "Electronics"
            listOf("shirt", "tshirt", "shoes", "kurta", "jeans", "saree").any { it in q } -> "Fashion"
            else -> "Groceries"
        }
    }

    private fun extractUnitLabel(text: String): String {
        val match = UNIT_REGEX.find(text) ?: return ""
        return match.value.trim()
    }

    companion object {
        private val UNIT_REGEX = Regex(
            """\b\d+(?:\.\d+)?\s*(?:kg|g|gm|gms|l|ltr|litre|ml|pcs|pack|units?)\b""",
            RegexOption.IGNORE_CASE
        )
    }
}
