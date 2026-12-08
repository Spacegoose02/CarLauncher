package com.spacegoose.carlauncher.ui

import android.annotation.SuppressLint
import android.content.pm.ApplicationInfo
import android.content.Intent
import android.location.Location
import android.net.Uri
import android.os.SystemClock
import android.view.View
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.webkit.UserAgentMetadata
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.spacegoose.carlauncher.maps.MapApp
import com.spacegoose.carlauncher.settings.LiveMapSource
import com.spacegoose.carlauncher.vehicle.GeoPoint
import java.util.Locale

private const val ZOOM = 15
private const val RECENTER_METERS = 700f
private const val MIN_RELOAD_MS = 20_000L

/**
 * Waze's official embeddable Live Map (developers.google.com/waze/iframe), or the full waze.com Live Map
 * site, which locates you itself through the WebView's geolocation.
 */
private fun liveMapUrl(p: GeoPoint, source: LiveMapSource) = when (source) {
    LiveMapSource.IFRAME_PAGE, LiveMapSource.EMBED ->
        String.format(Locale.US, "https://embed.waze.com/iframe?zoom=%d&lat=%.5f&lon=%.5f&pin=1", ZOOM, p.lat, p.lon)
    LiveMapSource.FULL_SITE -> "https://www.waze.com/live-map"
}

private const val WEBGL_CHECK =
    "(function(){var c=document.createElement('canvas');" +
        "return (c.getContext('webgl2')||c.getContext('webgl'))?'yes':'no';})()"

// The same approach as a plain web page that embeds the Live Map: our own page with the embed in an
// iframe, served as if from waze.com, instead of opening the embed address directly.
private fun iframePage(embedUrl: String) = """
    <!DOCTYPE html><html><head><meta name="viewport" content="width=device-width, initial-scale=1">
    <style>html,body{margin:0;padding:0;height:100%;background:#000}iframe{width:100%;height:100%;border:0;display:block}</style>
    </head><body><iframe src="$embedUrl" allow="geolocation" allowfullscreen></iframe></body></html>
""".trimIndent()

private fun WebView.loadLiveMap(url: String, source: LiveMapSource) {
    if (source == LiveMapSource.IFRAME_PAGE) {
        loadDataWithBaseURL("https://www.waze.com/", iframePage(url), "text/html", "utf-8", null)
    } else {
        loadUrl(url)
    }
}

/**
 * The Live Map asks for the browser's Storage Access API, which Chrome grants but an app's WebView refuses
 * ("requestStorageAccess: Permission denied"), and the map then never draws. Cookies are already allowed for
 * this WebView, so answer those calls with "granted". Runs in every frame before the page's own scripts.
 */
private const val STORAGE_ACCESS_SHIM = """
(function(){
  try {
    var ok = function(){ return Promise.resolve(); };
    var yes = function(){ return Promise.resolve(true); };
    Object.defineProperty(Document.prototype, 'requestStorageAccess', {value: ok, configurable: true, writable: true});
    Object.defineProperty(Document.prototype, 'hasStorageAccess', {value: yes, configurable: true, writable: true});
    if ('requestStorageAccessFor' in Document.prototype)
      Object.defineProperty(Document.prototype, 'requestStorageAccessFor', {value: ok, configurable: true, writable: true});
  } catch (e) {}
})();
"""

private val WAZE_HOSTS = setOf("embed.waze.com", "www.waze.com", "waze.com")

/** Make the WebView look like Chrome: Google's bot checks (reCAPTCHA) on the Live Map score WebViews low. */
private fun configure(web: WebView, onDiagnostic: (String) -> Unit) {
    // The Live Map draws with WebGL. Give the WebView its own hardware layer so its GPU output is composited
    // in place (it rendered blank, with a stray translucent rectangle elsewhere on screen, without it).
    web.setLayerType(View.LAYER_TYPE_HARDWARE, null)
    // Inspecting the page from a computer is for debug builds only.
    WebView.setWebContentsDebuggingEnabled((web.context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0)
    with(web.settings) {
        javaScriptEnabled = true
        domStorageEnabled = true
        @Suppress("DEPRECATION")
        databaseEnabled = true
        setGeolocationEnabled(true)
        loadWithOverviewMode = true
        useWideViewPort = true
        mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
        userAgentString = userAgentString.replace("; wv", "").replace(Regex("Version/\\S+ "), "")
    }
    // Present the WebView like Chrome (the user's choice): no X-Requested-With app tag, and Chrome in the
    // client hints, since Waze's Live Map data refuses requests that identify as an Android WebView.
    if (WebViewFeature.isFeatureSupported(WebViewFeature.REQUESTED_WITH_HEADER_ALLOW_LIST)) {
        WebSettingsCompat.setRequestedWithHeaderOriginAllowList(web.settings, emptySet())
    }
    if (WebViewFeature.isFeatureSupported(WebViewFeature.USER_AGENT_METADATA)) {
        try {
            val current = WebSettingsCompat.getUserAgentMetadata(web.settings)
            val brands = current.brandVersionList.map { b ->
                if (b.brand.contains("WebView")) {
                    UserAgentMetadata.BrandVersion.Builder()
                        .setBrand("Google Chrome").setMajorVersion(b.majorVersion).setFullVersion(b.fullVersion).build()
                } else b
            }
            WebSettingsCompat.setUserAgentMetadata(
                web.settings,
                UserAgentMetadata.Builder(current).setBrandVersionList(brands).build(),
            )
        } catch (e: Exception) {
            // keep the defaults
        }
    }
    if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
        WebViewCompat.addDocumentStartJavaScript(web, STORAGE_ACCESS_SHIM, setOf("*"))
    } else {
        onDiagnostic("This web view is too old for the storage fix. Updating Android System WebView may help.")
    }
    CookieManager.getInstance().apply {
        setAcceptCookie(true)
        setAcceptThirdPartyCookies(web, true)
    }
    val errors = ArrayDeque<String>()
    web.webChromeClient = object : WebChromeClient() {
        override fun onConsoleMessage(message: ConsoleMessage): Boolean {
            if (message.messageLevel() == ConsoleMessage.MessageLevel.ERROR) {
                val text = message.message().take(100)
                if (text !in errors) {
                    errors.addLast(text)
                    while (errors.size > 3) errors.removeFirst()
                    onDiagnostic(errors.joinToString("\n") { "Error: $it" })
                }
            }
            return false
        }

        override fun onGeolocationPermissionsShowPrompt(origin: String?, callback: GeolocationPermissions.Callback?) {
            // Only Waze's own pages get the location, and only in this map box.
            val host = origin?.let { Uri.parse(it).host }
            callback?.invoke(origin, host != null && host in WAZE_HOSTS, false)
        }
    }
}

private fun distanceMeters(a: GeoPoint, b: GeoPoint): Float {
    val out = FloatArray(1)
    Location.distanceBetween(a.lat, a.lon, b.lat, b.lon, out)
    return out[0]
}

/**
 * The map box showing Waze's Live Map in a WebView, so it really lives inside the box. The embed can't
 * pan by itself, so it is reloaded around the car after it has moved a few hundred metres.
 * Navigation still hands off to the Waze app with the button.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun LiveMapPane(
    position: GeoPoint?,
    locationAllowed: Boolean,
    mapApp: MapApp,
    source: LiveMapSource,
    onOpenMap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var center by remember { mutableStateOf<GeoPoint?>(null) }
    var loadedAt by remember { mutableLongStateOf(0L) }

    LaunchedEffect(position) {
        val p = position ?: return@LaunchedEffect
        val c = center
        val now = SystemClock.elapsedRealtime()
        if (c == null || (distanceMeters(c, p) > RECENTER_METERS && now - loadedAt > MIN_RELOAD_MS)) {
            center = p
            loadedAt = now
        }
    }

    var diagnostic by remember { mutableStateOf<String?>(null) }

    // Stop the map's scripts and WebGL drawing while the dashboard is hidden (it kept running behind a
    // full-screen app). Started/stopped rather than resumed/paused: in split-screen the dashboard is paused
    // whenever Waze has focus, and the map should keep moving then.
    var webView by remember { mutableStateOf<WebView?>(null) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, webView) {
        val web = webView ?: return@DisposableEffect onDispose {}
        if (!lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) web.onPause()
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> web.onResume()
                Lifecycle.Event.ON_STOP -> web.onPause()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    // No clip here: clipping the WebView's layer can stop WebGL content from showing.
    Box(modifier.background(MaterialTheme.colorScheme.surface)) {
        Box(Modifier.fillMaxSize()) {
            val c = center
            if (c == null) {
                Text(
                    if (locationAllowed) "Finding your location for the Waze Live Map…"
                    else "Allow location on the speed card to show the Waze Live Map here.",
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.align(Alignment.Center).padding(32.dp),
                )
            } else {
                val url = liveMapUrl(c, source)
                AndroidView(
                    factory = { ctx ->
                        WebView(ctx).apply {
                            configure(this) { diagnostic = it }
                            webViewClient = object : WebViewClient() {
                                override fun onPageFinished(view: WebView, url: String?) {
                                    view.evaluateJavascript(WEBGL_CHECK) { result ->
                                        if (result?.contains("no") == true) diagnostic = "This web view has no WebGL, which the map needs."
                                    }
                                }

                                // Links out of the embed (search, routing) open in the Waze app or browser.
                                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                                    if (request.url.host in WAZE_HOSTS) return false
                                    try {
                                        ctx.startActivity(Intent(Intent.ACTION_VIEW, request.url).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                    } catch (e: Exception) {
                                        // nothing to open it with
                                    }
                                    return true
                                }
                            }
                            tag = source.name + url
                            loadLiveMap(url, source)
                            webView = this
                        }
                    },
                    update = { view ->
                        if (view.tag != source.name + url) {
                            view.tag = source.name + url
                            view.loadLiveMap(url, source)
                        }
                    },
                    onRelease = {
                        if (webView === it) webView = null
                        it.destroy()
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }
            diagnostic?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 6,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                        .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.85f))
                        .padding(8.dp),
                )
            }
            Row(
                Modifier.align(Alignment.BottomEnd).padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilledTonalIconButton(
                    onClick = {
                        position?.let {
                            center = it
                            loadedAt = SystemClock.elapsedRealtime()
                        }
                    },
                    modifier = Modifier.size(TouchTarget),
                ) { Icon(Icons.Filled.MyLocation, "Centre on my location", Modifier.size(32.dp)) }
                Button(onClick = onOpenMap, modifier = Modifier.heightIn(min = TouchTarget)) {
                    Text("Navigate in ${mapApp.label}", style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
}
