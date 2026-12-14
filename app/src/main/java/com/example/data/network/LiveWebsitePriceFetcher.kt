package com.example.data.network

import android.net.Uri
import android.util.Log
import com.example.core.DeliveryLocation
import com.example.data.model.CommercePlatform
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.roundToInt

private const val TAG = "LiveWebsiteFetcher"
private const val MAX_RESPONSE_BYTES = 1_500_000
private const val MOBILE_USER_AGENT =
    "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

data class LiveWebsiteProductQuote(
    val platform: CommercePlatform,
    val verifiedLive: Boolean,
    val productTitle: String,
    val sellingPrice: Double,
    val mrp: Double,
    val productUrl: String,
    val statusNote: String,
    val fetchedAtMillis: Long = System.currentTimeMillis()
)

class LiveWebsitePriceFetcher {

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .callTimeout(12, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .addInterceptor { chain ->
            val request = chain.request()
            val urlStr = request.url.toString()
            if (!CommercePlatform.isAnyAllowedShoppingUrl(urlStr)) {
                throw IOException("Blocked non-allowlisted outbound URL host: ${request.url.host}")
            }
            val response = chain.proceed(request)
            val finalUrl = response.request.url.toString()
            if (!CommercePlatform.isAnyAllowedShoppingUrl(finalUrl)) {
                response.close()
                throw IOException("Blocked redirect to non-allowlisted host: ${response.request.url.host}")
            }
            response
        }
        .build()

    suspend fun fetchAllPlatformsLive(
        query: String,
        location: DeliveryLocation
    ): List<LiveWebsiteProductQuote> = coroutineScope {
        CommercePlatform.entries.map { platform ->
            async(Dispatchers.IO) {
                fetchPlatformLive(platform, query, location)
            }
        }.awaitAll()
    }

    suspend fun fetchPlatformLive(
        platform: CommercePlatform,
        query: String,
        location: DeliveryLocation
    ): LiveWebsiteProductQuote = withContext(Dispatchers.IO) {
        val searchUrl = platform.buildSearchUrl(query)
        val queryTokens = tokenizeQuery(query)

        try {
            // BigBasket exposes a structured web listing endpoint used by its own site
            if (platform == CommercePlatform.BIGBASKET) {
                val bbQuote = fetchBigBasketStructuredApi(query, queryTokens, searchUrl)
                if (bbQuote != null) return@withContext bbQuote
            }

            val html = downloadHtmlSafely(platform, searchUrl, location)
            if (html.isNullOrBlank()) {
                return@withContext unavailableQuote(
                    platform = platform,
                    searchUrl = searchUrl,
                    note = "Open Live Site to view real-time ${platform.displayName} price"
                )
            }

            val parsed = when (platform) {
                CommercePlatform.AMAZON -> parseAmazonHtml(html, queryTokens, searchUrl)
                CommercePlatform.FLIPKART -> parseFlipkartHtml(html, queryTokens, searchUrl)
                CommercePlatform.BIGBASKET -> parseEmbeddedJsonOrHtml(platform, html, queryTokens, searchUrl)
                CommercePlatform.ZEPTO -> parseEmbeddedJsonOrHtml(platform, html, queryTokens, searchUrl)
                CommercePlatform.BLINKIT -> parseEmbeddedJsonOrHtml(platform, html, queryTokens, searchUrl)
                CommercePlatform.INSTAMART -> parseEmbeddedJsonOrHtml(platform, html, queryTokens, searchUrl)
                CommercePlatform.MEESHO -> parseEmbeddedJsonOrHtml(platform, html, queryTokens, searchUrl)
                CommercePlatform.CITYMALL -> parseEmbeddedJsonOrHtml(platform, html, queryTokens, searchUrl)
            }

            parsed ?: unavailableQuote(
                platform = platform,
                searchUrl = searchUrl,
                note = "Tap Live Site to load dynamic ${platform.displayName} price"
            )
        } catch (e: Exception) {
            Log.w(TAG, "Live fetch skipped for ${platform.displayName}: ${e.localizedMessage}")
            unavailableQuote(
                platform = platform,
                searchUrl = searchUrl,
                note = "Tap Live Site to check ${platform.displayName}"
            )
        }
    }

    private fun downloadHtmlSafely(
        platform: CommercePlatform,
        url: String,
        location: DeliveryLocation
    ): String? {
        if (!platform.isAllowedUrl(url)) return null
        val requestBuilder = Request.Builder()
            .url(url)
            .header("User-Agent", MOBILE_USER_AGENT)
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .header("Accept-Language", "en-IN,en;q=0.9")
            .header("Cache-Control", "no-cache")
            .header("Pragma", "no-cache")
            .header("Upgrade-Insecure-Requests", "1")

        // Pass pincode/coordinates as standard web headers where quick-commerce web apps inspect them
        if (location.pincode.isNotBlank()) {
            requestBuilder.header("X-Pincode", location.pincode)
        }
        if (platform == CommercePlatform.BLINKIT || platform == CommercePlatform.ZEPTO || platform == CommercePlatform.INSTAMART) {
            requestBuilder.header("lat", location.latitude.toString())
            requestBuilder.header("lon", location.longitude.toString())
        }

        client.newCall(requestBuilder.build()).execute().use { response ->
            if (!response.isSuccessful) {
                Log.d(TAG, "${platform.displayName} returned HTTP ${response.code}")
                return null
            }
            val body = response.body ?: return null
            val input = body.byteStream()
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            var total = 0
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                val allowed = (MAX_RESPONSE_BYTES - total).coerceAtMost(read)
                if (allowed > 0) {
                    out.write(buffer, 0, allowed)
                    total += allowed
                }
                if (total >= MAX_RESPONSE_BYTES) break
            }
            return out.toString(Charsets.UTF_8.name())
        }
    }

    private fun fetchBigBasketStructuredApi(
        query: String,
        queryTokens: List<String>,
        fallbackUrl: String
    ): LiveWebsiteProductQuote? {
        val apiUrl = "https://www.bigbasket.com/listing-svc/v2/products?type=ps&slug=${Uri.encode(query.trim())}&page=1"
        if (!CommercePlatform.BIGBASKET.isAllowedUrl(apiUrl)) return null
        return try {
            val request = Request.Builder()
                .url(apiUrl)
                .header("User-Agent", MOBILE_USER_AGENT)
                .header("Accept", "application/json, text/plain, */*")
                .header("Accept-Language", "en-IN,en;q=0.9")
                .header("Referer", fallbackUrl)
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                val raw = response.body?.string()?.take(MAX_RESPONSE_BYTES) ?: return null
                val root = JSONObject(raw)
                val tabs = root.optJSONArray("tabs") ?: return null
                var bestCandidate: CandidateProduct? = null
                for (t in 0 until tabs.length()) {
                    val products = tabs.optJSONObject(t)
                        ?.optJSONObject("product_info")
                        ?.optJSONArray("products") ?: continue
                    for (i in 0 until products.length().coerceAtMost(15)) {
                        val p = products.optJSONObject(i) ?: continue
                        val brand = p.optJSONObject("brand")?.optString("name").orEmpty()
                        val desc = p.optString("desc").orEmpty()
                        val weight = p.optString("w").orEmpty()
                        val title = listOf(brand, desc, weight).filter { it.isNotBlank() }.joinToString(" ").trim()
                        val pricing = p.optJSONObject("pricing")?.optJSONObject("discount")
                        val sp = pricing?.optJSONObject("prim_price")?.optString("sp")?.toDoubleOrNull()
                            ?: pricing?.optDouble("sp", 0.0)
                            ?: 0.0
                        val mrp = pricing?.optString("mrp")?.toDoubleOrNull()
                            ?: pricing?.optDouble("mrp", sp)
                            ?: sp
                        val relUrl = p.optString("absolute_url").orEmpty()
                        val productUrl = resolvePlatformUrl(CommercePlatform.BIGBASKET, relUrl, fallbackUrl)
                        if (isValidInrPrice(sp)) {
                            val score = scoreCandidate(title, queryTokens)
                            val candidate = CandidateProduct(
                                title = sanitizeTitle(title, query),
                                sellingPrice = sp,
                                mrp = if (isValidInrPrice(mrp) && mrp >= sp) mrp else sp,
                                url = productUrl,
                                score = score
                            )
                            if (bestCandidate == null || candidate.score > bestCandidate.score) {
                                bestCandidate = candidate
                            }
                        }
                    }
                }
                bestCandidate?.toQuote(CommercePlatform.BIGBASKET, "Live on bigbasket.com")
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun parseAmazonHtml(
        html: String,
        queryTokens: List<String>,
        searchUrl: String
    ): LiveWebsiteProductQuote? {
        // Parse Amazon search result cards first
        val resultSplit = html.split("data-component-type=\"s-search-result\"")
        var best: CandidateProduct? = null
        if (resultSplit.size > 1) {
            for (segment in resultSplit.drop(1).take(14)) {
                val chunk = segment.take(18_000)
                val priceWholeMatch = AMAZON_PRICE_WHOLE_REGEX.find(chunk)
                val priceOffscreenMatch = AMAZON_PRICE_OFFSCREEN_REGEX.find(chunk)
                val sp = parseInrNumber(priceWholeMatch?.groupValues?.getOrNull(1))
                    ?: parseInrNumber(priceOffscreenMatch?.groupValues?.getOrNull(1))
                    ?: continue
                if (!isValidInrPrice(sp)) continue

                val mrpMatch = AMAZON_MRP_REGEX.find(chunk)
                val mrp = parseInrNumber(mrpMatch?.groupValues?.getOrNull(1))
                    ?.takeIf { isValidInrPrice(it) && it >= sp }
                    ?: sp

                val titleRaw = AMAZON_TITLE_REGEX.find(chunk)?.groupValues?.getOrNull(1)
                    ?: AMAZON_ALT_TITLE_REGEX.find(chunk)?.groupValues?.getOrNull(1)
                    ?: ""
                val title = sanitizeTitle(titleRaw, "")
                val dpPath = AMAZON_DP_LINK_REGEX.find(chunk)?.groupValues?.getOrNull(1).orEmpty()
                val productUrl = resolvePlatformUrl(CommercePlatform.AMAZON, dpPath, searchUrl)
                val score = scoreCandidate(title, queryTokens) + if (dpPath.isNotBlank()) 2 else 0
                val candidate = CandidateProduct(
                    title = title,
                    sellingPrice = sp,
                    mrp = mrp,
                    url = productUrl,
                    score = score
                )
                if (best == null || candidate.score > best.score) {
                    best = candidate
                }
            }
        }
        if (best != null) {
            return best.toQuote(CommercePlatform.AMAZON, "Live on amazon.in")
        }
        return parseEmbeddedJsonOrHtml(CommercePlatform.AMAZON, html, queryTokens, searchUrl)
    }

    private fun parseFlipkartHtml(
        html: String,
        queryTokens: List<String>,
        searchUrl: String
    ): LiveWebsiteProductQuote? {
        // 1. Try JSON-LD first (Flipkart frequently embeds clean Product / ItemList JSON-LD)
        parseJsonLd(CommercePlatform.FLIPKART, html, queryTokens, searchUrl)?.let { return it }

        // 2. Try Flipkart HTML product anchors with ₹ prices
        val cards = html.split("data-id=\"")
        var best: CandidateProduct? = null
        if (cards.size > 1) {
            for (segment in cards.drop(1).take(14)) {
                val chunk = segment.take(10_000)
                val prices = RUPEE_PRICE_REGEX.findAll(chunk)
                    .mapNotNull { parseInrNumber(it.groupValues.getOrNull(1)) }
                    .filter { isValidInrPrice(it) }
                    .distinct()
                    .toList()
                if (prices.isEmpty()) continue

                val sp = prices.first()
                val mrp = prices.drop(1).firstOrNull { it >= sp && it <= sp * 3.0 } ?: sp
                val titleRaw = FLIPKART_TITLE_ATTR_REGEX.find(chunk)?.groupValues?.getOrNull(1)
                    ?: ALT_ATTR_REGEX.find(chunk)?.groupValues?.getOrNull(1)
                    ?: ""
                val title = sanitizeTitle(titleRaw, "")
                val href = FLIPKART_HREF_REGEX.find(chunk)?.groupValues?.getOrNull(1).orEmpty()
                val productUrl = resolvePlatformUrl(CommercePlatform.FLIPKART, href, searchUrl)
                val score = scoreCandidate(title, queryTokens)
                val candidate = CandidateProduct(title, sp, mrp, productUrl, score)
                if (best == null || candidate.score > best.score) {
                    best = candidate
                }
            }
        }
        if (best != null) {
            return best.toQuote(CommercePlatform.FLIPKART, "Live on flipkart.com")
        }

        return parseEmbeddedJsonOrHtml(CommercePlatform.FLIPKART, html, queryTokens, searchUrl)
    }

    private fun parseEmbeddedJsonOrHtml(
        platform: CommercePlatform,
        html: String,
        queryTokens: List<String>,
        searchUrl: String
    ): LiveWebsiteProductQuote? {
        // Strategy A: Structured JSON-LD (<script type="application/ld+json">)
        parseJsonLd(platform, html, queryTokens, searchUrl)?.let { return it }

        // Strategy B: __NEXT_DATA__ or embedded hydration JSON product objects
        parseNextDataJson(platform, html, queryTokens, searchUrl)?.let { return it }

        // Strategy C: Embedded JSON price fields near matching product names
        parseInlineJsonPricePairs(platform, html, queryTokens, searchUrl)?.let { return it }

        // Strategy D: Visible ₹ price tokens in cleaned text near query words
        return parseVisibleRupeeFallback(platform, html, queryTokens, searchUrl)
    }

    private fun parseJsonLd(
        platform: CommercePlatform,
        html: String,
        queryTokens: List<String>,
        searchUrl: String
    ): LiveWebsiteProductQuote? {
        var best: CandidateProduct? = null
        for (match in JSON_LD_REGEX.findAll(html)) {
            val rawJson = match.groupValues.getOrNull(1)?.trim().orEmpty()
            if (rawJson.isBlank()) continue
            val candidates = mutableListOf<CandidateProduct>()
            runCatching {
                if (rawJson.startsWith("[")) {
                    extractProductsFromJsonArray(JSONArray(rawJson), platform, queryTokens, searchUrl, candidates)
                } else {
                    extractProductsFromJsonObject(JSONObject(rawJson), platform, queryTokens, searchUrl, candidates)
                }
            }
            for (c in candidates) {
                if (best == null || c.score > best.score) {
                    best = c
                }
            }
        }
        return best?.toQuote(platform, "Live on ${platform.primaryDomain}")
    }

    private fun extractProductsFromJsonArray(
        array: JSONArray,
        platform: CommercePlatform,
        queryTokens: List<String>,
        fallbackUrl: String,
        out: MutableList<CandidateProduct>,
        depth: Int = 0
    ) {
        if (depth > 6 || out.size >= 30) return
        for (i in 0 until array.length().coerceAtMost(30)) {
            val obj = array.optJSONObject(i)
            if (obj != null) {
                extractProductsFromJsonObject(obj, platform, queryTokens, fallbackUrl, out, depth + 1)
            }
        }
    }

    private fun extractProductsFromJsonObject(
        obj: JSONObject,
        platform: CommercePlatform,
        queryTokens: List<String>,
        fallbackUrl: String,
        out: MutableList<CandidateProduct>,
        depth: Int = 0
    ) {
        if (depth > 8 || out.size >= 30) return

        // Direct schema.org Product or product JSON object
        val name = obj.optString("name")
            .ifBlank { obj.optString("title") }
            .ifBlank { obj.optString("display_name") }
            .ifBlank { obj.optString("desc") }
            .ifBlank { obj.optString("productName") }

        val offersObj = obj.optJSONObject("offers")
        val directSelling = extractDoubleField(
            offersObj ?: obj,
            listOf(
                "discountedSellingPrice",
                "sellingPrice",
                "selling_price",
                "finalPrice",
                "final_price",
                "offer_price",
                "offerPrice",
                "min_catalog_price",
                "min_product_price",
                "lowPrice",
                "sp",
                "price"
            )
        )
        val directMrp = extractDoubleField(
            offersObj ?: obj,
            listOf("mrp", "highPrice", "max_price", "originalPrice", "strike_price")
        )

        if (name.isNotBlank() && directSelling != null) {
            val normalizedSp = normalizePossiblyPaisePrice(platform, directSelling, directMrp)
            val normalizedMrp = directMrp?.let { normalizePossiblyPaisePrice(platform, it, null) } ?: normalizedSp
            if (isValidInrPrice(normalizedSp)) {
                val cleanTitle = sanitizeTitle(name, "")
                val rawUrl = obj.optString("url")
                    .ifBlank { offersObj?.optString("url").orEmpty() }
                    .ifBlank { obj.optString("absolute_url") }
                val safeUrl = resolvePlatformUrl(platform, rawUrl, fallbackUrl)
                val score = scoreCandidate(cleanTitle, queryTokens)
                if (score > 0 || queryTokens.isEmpty()) {
                    out.add(
                        CandidateProduct(
                            title = cleanTitle,
                            sellingPrice = normalizedSp,
                            mrp = if (isValidInrPrice(normalizedMrp) && normalizedMrp >= normalizedSp) normalizedMrp else normalizedSp,
                            url = safeUrl,
                            score = score
                        )
                    )
                }
            }
        }

        // Recurse into child JSON objects/arrays
        val keys = obj.keys()
        while (keys.hasNext() && out.size < 30) {
            val key = keys.next()
            val childObj = obj.optJSONObject(key)
            if (childObj != null) {
                extractProductsFromJsonObject(childObj, platform, queryTokens, fallbackUrl, out, depth + 1)
                continue
            }
            val childArr = obj.optJSONArray(key)
            if (childArr != null) {
                extractProductsFromJsonArray(childArr, platform, queryTokens, fallbackUrl, out, depth + 1)
            }
        }
    }

    private fun parseNextDataJson(
        platform: CommercePlatform,
        html: String,
        queryTokens: List<String>,
        searchUrl: String
    ): LiveWebsiteProductQuote? {
        val nextDataMatch = NEXT_DATA_REGEX.find(html) ?: return null
        val jsonStr = nextDataMatch.groupValues.getOrNull(1)?.trim().orEmpty()
        if (jsonStr.isBlank()) return null
        val candidates = mutableListOf<CandidateProduct>()
        runCatching {
            extractProductsFromJsonObject(JSONObject(jsonStr), platform, queryTokens, searchUrl, candidates)
        }
        val best = candidates.maxByOrNull { it.score } ?: return null
        return best.toQuote(platform, "Live on ${platform.primaryDomain}")
    }

    private fun parseInlineJsonPricePairs(
        platform: CommercePlatform,
        html: String,
        queryTokens: List<String>,
        searchUrl: String
    ): LiveWebsiteProductQuote? {
        var best: CandidateProduct? = null
        for (match in INLINE_JSON_PRICE_REGEX.findAll(html).take(40)) {
            val rawPrice = match.groupValues.getOrNull(2)?.toDoubleOrNull() ?: continue
            val price = normalizePossiblyPaisePrice(platform, rawPrice, null)
            if (!isValidInrPrice(price)) continue
            val windowStart = (match.range.first - 320).coerceAtLeast(0)
            val windowEnd = (match.range.last + 320).coerceAtMost(html.length)
            val snippet = html.substring(windowStart, windowEnd)
            val titleRaw = INLINE_JSON_NAME_REGEX.find(snippet)?.groupValues?.getOrNull(2).orEmpty()
            val title = sanitizeTitle(titleRaw, "")
            val score = scoreCandidate(title, queryTokens)
            if (score >= 2) {
                val mrpRaw = INLINE_JSON_MRP_REGEX.find(snippet)?.groupValues?.getOrNull(1)?.toDoubleOrNull()
                val mrp = mrpRaw?.let { normalizePossiblyPaisePrice(platform, it, null) }
                    ?.takeIf { isValidInrPrice(it) && it >= price }
                    ?: price
                val candidate = CandidateProduct(title, price, mrp, searchUrl, score)
                if (best == null || candidate.score > best.score) {
                    best = candidate
                }
            }
        }
        return best?.toQuote(platform, "Live on ${platform.primaryDomain}")
    }

    private fun parseVisibleRupeeFallback(
        platform: CommercePlatform,
        html: String,
        queryTokens: List<String>,
        searchUrl: String
    ): LiveWebsiteProductQuote? {
        val text = html
            .replace(SCRIPT_STYLE_REGEX, " ")
            .replace(HTML_TAG_REGEX, " ")
            .replace(WHITESPACE_REGEX, " ")
        if (text.length < 100) return null

        var bestPrice: Double? = null
        var bestScore = 0
        for (match in RUPEE_PRICE_REGEX.findAll(text).take(50)) {
            val price = parseInrNumber(match.groupValues.getOrNull(1)) ?: continue
            if (!isValidInrPrice(price)) continue
            val start = (match.range.first - 180).coerceAtLeast(0)
            val end = (match.range.last + 80).coerceAtMost(text.length)
            val contextWindow = text.substring(start, end)
            val score = scoreCandidate(contextWindow, queryTokens)
            if (score > bestScore) {
                bestScore = score
                bestPrice = price
            }
        }
        val foundPrice = bestPrice ?: return null
        if (bestScore < 2) return null
        return LiveWebsiteProductQuote(
            platform = platform,
            verifiedLive = true,
            productTitle = "",
            sellingPrice = foundPrice,
            mrp = foundPrice,
            productUrl = searchUrl,
            statusNote = "Live on ${platform.primaryDomain}"
        )
    }

    private fun normalizePossiblyPaisePrice(
        platform: CommercePlatform,
        rawPrice: Double,
        rawMrp: Double?
    ): Double {
        if (platform == CommercePlatform.ZEPTO && rawPrice >= 5000.0 && rawPrice % 100.0 == 0.0) {
            val asRupees = rawPrice / 100.0
            if (isValidInrPrice(asRupees)) return asRupees
        }
        if (rawMrp != null && rawMrp > rawPrice * 50 && rawPrice > 0) {
            return rawPrice
        }
        return rawPrice
    }

    private fun extractDoubleField(obj: JSONObject, keys: List<String>): Double? {
        for (key in keys) {
            if (!obj.has(key) || obj.isNull(key)) continue
            val value = obj.opt(key)
            val parsed = when (value) {
                is Number -> value.toDouble()
                is String -> parseInrNumber(value)
                else -> null
            }
            if (parsed != null && parsed > 0.0) return parsed
        }
        return null
    }

    private fun resolvePlatformUrl(
        platform: CommercePlatform,
        rawUrl: String,
        fallbackUrl: String
    ): String {
        val cleaned = rawUrl.trim()
        if (cleaned.isBlank()) return fallbackUrl
        val candidate = when {
            cleaned.startsWith("https://", ignoreCase = true) -> cleaned
            cleaned.startsWith("//") -> "https:$cleaned"
            cleaned.startsWith("/") -> "https://www.${platform.primaryDomain}$cleaned"
            else -> return fallbackUrl
        }
        return if (platform.isAllowedUrl(candidate)) candidate else fallbackUrl
    }

    private fun unavailableQuote(
        platform: CommercePlatform,
        searchUrl: String,
        note: String
    ) = LiveWebsiteProductQuote(
        platform = platform,
        verifiedLive = false,
        productTitle = "",
        sellingPrice = 0.0,
        mrp = 0.0,
        productUrl = searchUrl,
        statusNote = note
    )

    private data class CandidateProduct(
        val title: String,
        val sellingPrice: Double,
        val mrp: Double,
        val url: String,
        val score: Int
    ) {
        fun toQuote(platform: CommercePlatform, note: String) = LiveWebsiteProductQuote(
            platform = platform,
            verifiedLive = true,
            productTitle = title,
            sellingPrice = (sellingPrice * 100.0).roundToInt() / 100.0,
            mrp = (mrp * 100.0).roundToInt() / 100.0,
            productUrl = url,
            statusNote = note
        )
    }

    companion object {
        private val AMAZON_PRICE_WHOLE_REGEX = Regex("""class="a-price-whole"[^>]*>([0-9,]+)""")
        private val AMAZON_PRICE_OFFSCREEN_REGEX = Regex("""class="a-offscreen"[^>]*>₹\s*([0-9,]+(?:\.[0-9]{1,2})?)""")
        private val AMAZON_MRP_REGEX = Regex("""a-text-price[\s\S]{0,250}?a-offscreen[^>]*>₹\s*([0-9,]+(?:\.[0-9]{1,2})?)""")
        private val AMAZON_TITLE_REGEX = Regex("""<h2[^>]*>[\s\S]{0,400}?<span[^>]*>([^<]{6,140})</span>""")
        private val AMAZON_ALT_TITLE_REGEX = Regex("""alt="([^"]{6,140})"[^>]*class="s-image"""")
        private val AMAZON_DP_LINK_REGEX = Regex("""href="(/[^"]*?/dp/[A-Z0-9]{10}[^"]*)"""")

        private val FLIPKART_TITLE_ATTR_REGEX = Regex("""title="([^"]{6,140})"""")
        private val ALT_ATTR_REGEX = Regex("""alt="([^"]{6,140})"""")
        private val FLIPKART_HREF_REGEX = Regex("""href="(/[^"]*?/p/itm[^"]*)"""")

        private val JSON_LD_REGEX = Regex(
            """<script[^>]*type=["']application/ld\+json["'][^>]*>([\s\S]*?)</script>""",
            RegexOption.IGNORE_CASE
        )
        private val NEXT_DATA_REGEX = Regex(
            """<script[^>]*id=["']__NEXT_DATA__["'][^>]*>([\s\S]*?)</script>""",
            RegexOption.IGNORE_CASE
        )
        private val INLINE_JSON_PRICE_REGEX = Regex(
            """"(sellingPrice|discountedSellingPrice|finalPrice|offer_price|min_catalog_price|sp|price)"\s*:\s*"?([0-9]+(?:\.[0-9]{1,2})?)"?"""
        )
        private val INLINE_JSON_MRP_REGEX = Regex(
            """"(?:mrp|originalPrice|highPrice)"\s*:\s*"?([0-9]+(?:\.[0-9]{1,2})?)"?"""
        )
        private val INLINE_JSON_NAME_REGEX = Regex(
            """"(name|title|display_name|productName|desc)"\s*:\s*"([^"\\]{5,120})""""
        )
        private val RUPEE_PRICE_REGEX = Regex("""(?:₹|&#8377;|&#x20B9;|Rs\.?)\s*([0-9][0-9,]*(?:\.[0-9]{1,2})?)""")
        private val SCRIPT_STYLE_REGEX = Regex("""<(script|style)[^>]*>[\s\S]*?</\1>""", RegexOption.IGNORE_CASE)
        private val HTML_TAG_REGEX = Regex("""<[^>]+>""")
        private val WHITESPACE_REGEX = Regex("""\s+""")

        fun tokenizeQuery(query: String): List<String> {
            return query.lowercase()
                .split(Regex("""[^a-z0-9]+"""))
                .filter { it.length >= 2 }
                .distinct()
        }

        fun scoreCandidate(text: String, queryTokens: List<String>): Int {
            if (text.isBlank()) return 0
            val lower = text.lowercase()
            var score = 0
            for (token in queryTokens) {
                if (lower.contains(token)) score += 3
            }
            return score
        }

        fun parseInrNumber(raw: String?): Double? {
            if (raw.isNullOrBlank()) return null
            val cleaned = raw.replace(",", "").replace("₹", "").trim()
            return cleaned.toDoubleOrNull()
        }

        fun isValidInrPrice(price: Double): Boolean {
            return price.isFinite() && price in 1.0..500_000.0
        }

        fun sanitizeTitle(raw: String, fallback: String): String {
            val cleaned = raw
                .replace(HTML_TAG_REGEX, " ")
                .replace("&amp;", "&")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .replace("&nbsp;", " ")
                .replace(WHITESPACE_REGEX, " ")
                .trim()
                .take(110)
            return cleaned.ifBlank { fallback }
        }
    }
}
