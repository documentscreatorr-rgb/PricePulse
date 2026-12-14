package com.example.ui.components

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.CommercePlatform
import com.example.data.model.PlatformOffer
import com.example.data.network.LiveWebsitePriceFetcher
import com.example.data.network.LiveWebsiteProductQuote
import org.json.JSONObject

private const val LIVE_DOM_PRICE_EXTRACTOR_JS = """
(function() {
  try {
    var rupeeRegex = /₹\s*([0-9][0-9,]*(?:\.[0-9]{1,2})?)/g;
    var candidates = [];
    var selectors = [
      '[data-component-type="s-search-result"]',
      '[data-id]',
      'article',
      '[class*="product"]',
      '[class*="Product"]',
      '[class*="card"]',
      '[class*="Card"]',
      'a[href*="/dp/"]',
      'a[href*="/p/"]',
      'a[href*="/pn/"]',
      'a[href*="/prn/"]'
    ];
    var seen = new Set();
    for (var s = 0; s < selectors.length && candidates.length < 18; s++) {
      var nodes = document.querySelectorAll(selectors[s]);
      for (var i = 0; i < nodes.length && candidates.length < 18; i++) {
        var el = nodes[i];
        var txt = (el.innerText || '').trim();
        if (txt.length < 6 || txt.length > 600) continue;
        rupeeRegex.lastIndex = 0;
        var matches = [];
        var m;
        while ((m = rupeeRegex.exec(txt)) !== null) {
          var val = parseFloat(m[1].replace(/,/g, ''));
          if (val >= 1 && val <= 500000) matches.push(val);
          if (matches.length >= 4) break;
        }
        if (matches.length === 0) continue;
        var lines = txt.split('\n').map(function(l){ return l.trim(); }).filter(function(l){
          return l.length >= 4 && l.indexOf('₹') === -1 && !/^\d+%/.test(l) && !/^add$/i.test(l);
        });
        var title = lines.length > 0 ? lines[0].slice(0, 110) : '';
        var key = title + '|' + matches[0];
        if (seen.has(key)) continue;
        seen.add(key);
        var sp = matches[0];
        var mrp = matches.length > 1 && matches[1] >= sp && matches[1] <= sp * 3 ? matches[1] : sp;
        var linkEl = el.tagName === 'A' ? el : el.querySelector('a[href]');
        var href = linkEl && linkEl.href ? linkEl.href : '';
        candidates.push({ title: title, price: sp, mrp: mrp, url: href });
      }
    }
    if (candidates.length === 0) {
      var bodyTxt = (document.body && document.body.innerText) ? document.body.innerText.slice(0, 12000) : '';
      rupeeRegex.lastIndex = 0;
      var m2 = rupeeRegex.exec(bodyTxt);
      if (m2) {
        var fallbackPrice = parseFloat(m2[1].replace(/,/g, ''));
        if (fallbackPrice >= 1 && fallbackPrice <= 500000) {
          candidates.push({ title: document.title || '', price: fallbackPrice, mrp: fallbackPrice, url: location.href });
        }
      }
    }
    return JSON.stringify({ candidates: candidates, pageUrl: location.href });
  } catch (e) {
    return JSON.stringify({ candidates: [] });
  }
})();
"""

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun LiveStoreWebViewDialog(
    query: String,
    initialPlatform: CommercePlatform,
    offers: List<PlatformOffer>,
    onLivePriceCaptured: (LiveWebsiteProductQuote) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var activePlatform by remember(initialPlatform) { mutableStateOf(initialPlatform) }
    var isLoading by remember { mutableStateOf(true) }
    var lastSyncedBanner by remember { mutableStateOf<String?>(null) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val queryTokens = remember(query) { LiveWebsitePriceFetcher.tokenizeQuery(query) }

    val offersByPlatform = remember(offers) { offers.associateBy { it.platform } }

    fun targetUrlFor(platform: CommercePlatform): String {
        val offerUrl = offersByPlatform[platform]?.productUrl.orEmpty()
        return if (platform.isAllowedUrl(offerUrl)) offerUrl else platform.buildSearchUrl(query)
    }

    fun extractPriceFromWebView(view: WebView, platform: CommercePlatform) {
        view.evaluateJavascript(LIVE_DOM_PRICE_EXTRACTOR_JS) { rawResult ->
            if (rawResult.isNullOrBlank() || rawResult == "null") return@evaluateJavascript
            runCatching {
                // evaluateJavascript returns a JSON-encoded string literal; unwrap it safely
                val unwrapped = JSONObject("{\"v\":$rawResult}").optString("v")
                if (unwrapped.isBlank()) return@runCatching
                val payload = JSONObject(unwrapped)
                val arr = payload.optJSONArray("candidates") ?: return@runCatching
                val pageUrl = payload.optString("pageUrl").orEmpty()

                var bestTitle = ""
                var bestPrice = 0.0
                var bestMrp = 0.0
                var bestUrl = ""
                var bestScore = -1

                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    val price = item.optDouble("price", 0.0)
                    if (!LiveWebsitePriceFetcher.isValidInrPrice(price)) continue
                    val mrp = item.optDouble("mrp", price).let {
                        if (LiveWebsitePriceFetcher.isValidInrPrice(it) && it >= price) it else price
                    }
                    val title = LiveWebsitePriceFetcher.sanitizeTitle(item.optString("title"), "")
                    val score = LiveWebsitePriceFetcher.scoreCandidate(title, queryTokens) + if (i == 0) 1 else 0
                    if (score > bestScore) {
                        bestScore = score
                        bestTitle = title
                        bestPrice = price
                        bestMrp = mrp
                        bestUrl = item.optString("url").orEmpty()
                    }
                }

                if (bestPrice > 0.0) {
                    val safeUrl = when {
                        platform.isAllowedUrl(bestUrl) -> bestUrl
                        platform.isAllowedUrl(pageUrl) -> pageUrl
                        else -> platform.buildSearchUrl(query)
                    }
                    val quote = LiveWebsiteProductQuote(
                        platform = platform,
                        verifiedLive = true,
                        productTitle = bestTitle,
                        sellingPrice = bestPrice,
                        mrp = bestMrp,
                        productUrl = safeUrl,
                        statusNote = "Synced live from ${platform.primaryDomain}"
                    )
                    onLivePriceCaptured(quote)
                    lastSyncedBanner = "Live price synced from ${platform.displayName}: ${formatInr(bestPrice)}"
                }
            }
        }
    }

    LaunchedEffect(activePlatform, webViewRef) {
        mainHandler.removeCallbacksAndMessages(null)
        val wv = webViewRef ?: return@LaunchedEffect
        val url = targetUrlFor(activePlatform)
        if (activePlatform.isAllowedUrl(url)) {
            isLoading = true
            wv.loadUrl(url)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            mainHandler.removeCallbacksAndMessages(null)
            webViewRef?.stopLoading()
            webViewRef?.destroy()
            webViewRef = null
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = false
        )
    ) {
        BackHandler {
            val wv = webViewRef
            if (wv != null && wv.canGoBack()) {
                wv.goBack()
            } else {
                onDismiss()
            }
        }

        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                // Header Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("close_live_store_browser")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Close live store"
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${activePlatform.displayName} Live Store",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${activePlatform.primaryDomain} • \"$query\"",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = {
                            isLoading = true
                            webViewRef?.reload()
                        },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("refresh_live_store_browser")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = "Refresh live website"
                        )
                    }
                    IconButton(
                        onClick = {
                            val currentUrl = webViewRef?.url
                            val safeUrl = if (CommercePlatform.isAnyAllowedShoppingUrl(currentUrl)) {
                                currentUrl!!
                            } else {
                                targetUrlFor(activePlatform)
                            }
                            if (CommercePlatform.isAnyAllowedShoppingUrl(safeUrl)) {
                                runCatching {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(safeUrl)))
                                }
                            }
                        },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("open_external_store_browser")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                            contentDescription = "Open in external browser"
                        )
                    }
                }

                // 8-Platform Live Switcher Strip
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(CommercePlatform.entries, key = { it.name }) { platform ->
                        val selected = platform == activePlatform
                        val offer = offersByPlatform[platform]
                        val priceLabel = if (offer != null && offer.priceVerifiedLive && offer.effectiveTotal > 0.0) {
                            "${platform.displayName} • ${formatInr(offer.effectiveTotal)}"
                        } else {
                            platform.displayName
                        }
                        val accent = Color(platform.accentHex)
                        FilterChip(
                            selected = selected,
                            onClick = { activePlatform = platform },
                            label = { Text(priceLabel, style = MaterialTheme.typography.labelSmall) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = accent.copy(alpha = 0.16f),
                                selectedLabelColor = accent
                            ),
                            modifier = Modifier.testTag("browser_platform_chip_${platform.name.lowercase()}")
                        )
                    }
                }

                if (isLoading) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                } else {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }

                // Live Sync Status Banner when a price is captured from the rendered website
                val syncedText = lastSyncedBanner
                if (syncedText != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CheckCircle,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = syncedText,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "Done",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clickable { onDismiss() }
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }

                // Embedded Hardened Chromium WebView
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.background)
                ) {
                    AndroidView(
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("live_store_webview"),
                        factory = { ctx ->
                            WebView(ctx).apply {
                                CookieManager.getInstance().setAcceptCookie(true)
                                settings.apply {
                                    javaScriptEnabled = true
                                    domStorageEnabled = true
                                    allowFileAccess = false
                                    allowContentAccess = false
                                    javaScriptCanOpenWindowsAutomatically = false
                                    mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                        safeBrowsingEnabled = true
                                    }
                                    useWideViewPort = true
                                    loadWithOverviewMode = true
                                }
                                webViewClient = object : WebViewClient() {
                                    override fun shouldOverrideUrlLoading(
                                        view: WebView?,
                                        request: WebResourceRequest?
                                    ): Boolean {
                                        val nextUrl = request?.url?.toString()
                                        // Allow only HTTPS URLs on allowlisted shopping domains inside WebView
                                        return !CommercePlatform.isAnyAllowedShoppingUrl(nextUrl)
                                    }

                                    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                        isLoading = true
                                    }

                                    override fun onPageFinished(view: WebView?, url: String?) {
                                        isLoading = false
                                        val currentView = view ?: return
                                        val capturedPlatform = activePlatform
                                        extractPriceFromWebView(currentView, capturedPlatform)
                                        // Re-check once after SPA hydration finishes on React/Next stores
                                        mainHandler.postDelayed({
                                            if (webViewRef != null && activePlatform == capturedPlatform) {
                                                extractPriceFromWebView(currentView, capturedPlatform)
                                            }
                                        }, 2_200L)
                                    }
                                }
                                webViewRef = this
                                val initialUrl = targetUrlFor(activePlatform)
                                if (activePlatform.isAllowedUrl(initialUrl)) {
                                    loadUrl(initialUrl)
                                }
                            }
                        }
                    )
                }
            }
        }
    }
}
