package com.example.data.model

import android.net.Uri
import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

object ProductCategories {
    val all: List<String> = listOf(
        "Groceries",
        "Dairy & Fresh",
        "Staples",
        "Snacks & Drinks",
        "Electronics",
        "Home & Care",
        "Fashion",
        "Other"
    )

    fun normalize(raw: String?): String {
        val trimmed = raw?.trim().orEmpty()
        return all.firstOrNull { it.equals(trimmed, ignoreCase = true) } ?: "Groceries"
    }
}

enum class CommercePlatform(
    val displayName: String,
    val shortCode: String,
    val deliveryTier: String,
    val accentHex: Long,
    val searchBaseUrl: String
) {
    ZEPTO("Zepto", "ZP", "10-Min Quick", 0xFF7B2CBF, "https://www.zeptonow.com/search?query="),
    BLINKIT("Blinkit", "BK", "10-Min Quick", 0xFFD97706, "https://blinkit.com/s/?q="),
    INSTAMART("Instamart", "IM", "15-Min Quick", 0xFFEA580C, "https://www.swiggy.com/instamart/search?query="),
    BIGBASKET("BigBasket", "BB", "Express / Slot", 0xFF15803D, "https://www.bigbasket.com/ps/?q="),
    AMAZON("Amazon", "AZ", "Fresh / Same-Day", 0xFF0F766E, "https://www.amazon.in/s?k="),
    FLIPKART("Flipkart", "FK", "Minutes / Next-Day", 0xFF1D4ED8, "https://www.flipkart.com/search?q="),
    CITYMALL("CityMall", "CM", "Value Local", 0xFFBE185D, "https://www.citymall.live/"),
    MEESHO("Meesho", "MS", "Value Direct", 0xFF9333EA, "https://www.meesho.com/search?q=");

    fun buildSearchUrl(query: String): String {
        return if (this == CITYMALL) {
            searchBaseUrl
        } else {
            searchBaseUrl + Uri.encode(query)
        }
    }

    companion object {
        fun fromNameOrNull(raw: String): CommercePlatform? {
            val cleaned = raw.trim().lowercase()
            return entries.firstOrNull { platform ->
                platform.displayName.lowercase() == cleaned ||
                    platform.name.lowercase() == cleaned ||
                    cleaned.contains(platform.displayName.lowercase()) ||
                    (cleaned.contains("swiggy") && platform == INSTAMART) ||
                    (cleaned.contains("city mall") && platform == CITYMALL)
            }
        }
    }
}

enum class BuyVerdict(val label: String) {
    BUY_NOW("Great Price — Buy Now"),
    FAIR_PRICE("Fair Local Price"),
    WAIT_FOR_DROP("Above Avg — Set Alert");

    companion object {
        fun safeValueOf(raw: String?): BuyVerdict {
            return entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) }
                ?: FAIR_PRICE
        }
    }
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val city: String = "Bengaluru",
    val area: String = "Indiranagar",
    val pincode: String = "560038",
    val latitude: Double = 12.9784,
    val longitude: Double = 77.6408,
    val refreshIntervalMinutes: Long = 3L,
    val notificationsEnabled: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class PriceAlert(
    @DocumentId val id: String = "",
    val userId: String = "",
    val productName: String = "",
    val category: String = "Groceries",
    val unitLabel: String = "1 unit",
    val targetPrice: Double = 0.0,
    val currentBestPrice: Double = 0.0,
    val currentBestPlatform: String = "",
    val currentBestStore: String = "",
    val locationLabel: String = "",
    val active: Boolean = true,
    val triggered: Boolean = false,
    @ServerTimestamp val lastCheckedAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SavedComparison(
    @DocumentId val id: String = "",
    val userId: String = "",
    val query: String = "",
    val category: String = "Groceries",
    val unitLabel: String = "1 unit",
    val locationLabel: String = "",
    val pincode: String = "",
    val bestPlatform: String = "",
    val bestPrice: Double = 0.0,
    val highestPrice: Double = 0.0,
    val savingsAmount: Double = 0.0,
    val savingsPercent: Double = 0.0,
    val nearestStoreSummary: String = "",
    val analysisSummary: String = "",
    val platformCount: Long = 8L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class PriceDropNotification(
    @DocumentId val id: String = "",
    val userId: String = "",
    val alertId: String = "",
    val productName: String = "",
    val platform: String = "",
    val nearestStore: String = "",
    val droppedPrice: Double = 0.0,
    val targetPrice: Double = 0.0,
    val locationLabel: String = "",
    val read: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

data class PlatformOffer(
    val platform: CommercePlatform,
    val nearestStoreName: String,
    val storeDistanceKm: Double,
    val deliveryEtaMinutes: Int,
    val listedPrice: Double,
    val deliveryFee: Double,
    val effectiveTotal: Double,
    val mrp: Double,
    val discountPercent: Int,
    val inStock: Boolean,
    val stockNote: String,
    val priceDeltaFromAvgPercent: Double
)

data class PriceTrendPoint(
    val timeLabel: String,
    val lowestPrice: Double,
    val marketAverage: Double
)

data class LiveComparisonResult(
    val query: String,
    val normalizedProductName: String,
    val category: String,
    val unitLabel: String,
    val locationLabel: String,
    val pincode: String,
    val offers: List<PlatformOffer>,
    val lowestOffer: PlatformOffer?,
    val highestOffer: PlatformOffer?,
    val savingsAmount: Double,
    val savingsPercent: Double,
    val marketAveragePrice: Double,
    val buyVerdict: BuyVerdict,
    val analysisSummary: String,
    val nearestStoreInsight: String,
    val priceTrendPoints: List<PriceTrendPoint>,
    val fetchedAtMillis: Long
)

data class AlertLiveCheckResult(
    val alertId: String,
    val bestPrice: Double,
    val bestPlatform: String,
    val bestStore: String,
    val deliveryEtaMinutes: Int
)

sealed interface UiState<out T> {
    data object Idle : UiState<Nothing>
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}
