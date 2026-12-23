package com.example.ui.screens

import android.annotation.SuppressLint
import android.content.Context
import android.os.Message
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.ui.theme.*
import com.example.util.DeviceActions
import com.example.util.UrlRoutingHelper

private fun handleWebViewUrl(
    context: Context,
    rawUrl: String,
    internalHost: String
): Boolean {
    return when (UrlRoutingHelper.classifyUrl(rawUrl, internalHost, keepHttpInWebView = true)) {
        UrlRoutingHelper.UrlDestination.WHATSAPP -> {
            DeviceActions.openWhatsAppUrl(context, rawUrl)
            true
        }
        UrlRoutingHelper.UrlDestination.PHONE -> {
            DeviceActions.dialPhone(context, rawUrl.removePrefix("tel:"))
            true
        }
        UrlRoutingHelper.UrlDestination.EMAIL -> {
            val address = rawUrl.removePrefix("mailto:").substringBefore("?")
            DeviceActions.sendEmail(context, address, "")
            true
        }
        UrlRoutingHelper.UrlDestination.INTERNAL_WEBVIEW -> {
            // Keep internal and standard website navigation inside this Android WebView.
            false
        }
        UrlRoutingHelper.UrlDestination.EXTERNAL_BROWSER -> {
            DeviceActions.openUrl(context, rawUrl)
            true
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun InAppWebViewScreen(
    initialUrl: String,
    screenTitle: String,
    internalHost: String,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val normalizedInitialUrl = remember(initialUrl) {
        UrlRoutingHelper.normalizeWebsiteUrl(initialUrl)
    }

    var currentTitle by remember(screenTitle, normalizedInitialUrl) {
        mutableStateOf(screenTitle.ifBlank { UrlRoutingHelper.extractHost(normalizedInitialUrl) })
    }
    var currentUrl by remember(normalizedInitialUrl) { mutableStateOf(normalizedInitialUrl) }
    var progress by remember { mutableIntStateOf(0) }
    var hasError by remember { mutableStateOf(false) }
    var errorDescription by remember { mutableStateOf<String?>(null) }

    val webView = remember(context) {
        WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.loadWithOverviewMode = true
            settings.useWideViewPort = true
            settings.setSupportZoom(true)
            settings.builtInZoomControls = true
            settings.displayZoomControls = false
            settings.setSupportMultipleWindows(true)
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW

            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?
                ): Boolean {
                    val targetUrl = request?.url?.toString().orEmpty()
                    if (targetUrl.isBlank()) return false
                    return handleWebViewUrl(context, targetUrl, internalHost)
                }

                @Deprecated("Deprecated in Java")
                override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean {
                    if (url.isNullOrBlank()) return false
                    return handleWebViewUrl(context, url, internalHost)
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    if (!url.isNullOrBlank()) currentUrl = url
                    val pageTitle = view?.title?.trim().orEmpty()
                    if (pageTitle.isNotEmpty() && !pageTitle.startsWith("http")) {
                        currentTitle = pageTitle
                    }
                    progress = 100
                }

                override fun onReceivedError(
                    view: WebView?,
                    request: WebResourceRequest?,
                    error: WebResourceError?
                ) {
                    super.onReceivedError(view, request, error)
                    if (request?.isForMainFrame == true) {
                        hasError = true
                        errorDescription = error?.description?.toString()
                            ?: "Unable to load website page."
                    }
                }
            }

            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                    progress = newProgress
                }

                override fun onCreateWindow(
                    view: WebView?,
                    isDialog: Boolean,
                    isUserGesture: Boolean,
                    resultMsg: Message?
                ): Boolean {
                    // Handle links with target="_blank" inside the same WebView (or launch WhatsApp directly).
                    val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
                    val tempWebView = WebView(context).apply {
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(
                                child: WebView?,
                                request: WebResourceRequest?
                            ): Boolean {
                                val nextUrl = request?.url?.toString().orEmpty()
                                if (nextUrl.isNotBlank()) {
                                    val handledExternally = handleWebViewUrl(context, nextUrl, internalHost)
                                    if (!handledExternally) {
                                        view?.loadUrl(nextUrl)
                                    }
                                }
                                destroy()
                                return true
                            }
                        }
                    }
                    transport.webView = tempWebView
                    resultMsg.sendToTarget()
                    return true
                }
            }
        }
    }

    LaunchedEffect(normalizedInitialUrl) {
        if (normalizedInitialUrl.isNotBlank()) {
            hasError = false
            errorDescription = null
            if (UrlRoutingHelper.isWhatsAppUrl(normalizedInitialUrl)) {
                DeviceActions.openWhatsAppUrl(context, normalizedInitialUrl)
                onBack()
            } else {
                webView.loadUrl(normalizedInitialUrl)
            }
        }
    }

    DisposableEffect(webView) {
        onDispose {
            webView.stopLoading()
            webView.destroy()
        }
    }

    BackHandler {
        if (webView.canGoBack()) {
            webView.goBack()
        } else {
            onBack()
        }
    }

    Scaffold(
        containerColor = BackgroundSoft,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = SurfaceWhite),
                navigationIcon = {
                    IconButton(
                        onClick = {
                            if (webView.canGoBack()) webView.goBack() else onBack()
                        },
                        modifier = Modifier.testTag("in_app_webview_back_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                title = {
                    Column {
                        Text(
                            text = currentTitle,
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = UrlRoutingHelper.extractHost(currentUrl),
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            hasError = false
                            errorDescription = null
                            webView.reload()
                        },
                        modifier = Modifier.testTag("in_app_webview_reload_btn")
                    ) {
                        Icon(Icons.Outlined.Refresh, contentDescription = "Reload page")
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (progress in 1..99) {
                LinearProgressIndicator(
                    progress = { progress / 100f },
                    color = MagentaPrimary,
                    trackColor = MagentaLightContainer,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (hasError) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp)
                ) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(20.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Language,
                                contentDescription = null,
                                tint = MagentaPrimary,
                                modifier = Modifier.size(36.dp)
                            )
                            Text(
                                text = "Could not load page",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary
                            )
                            Text(
                                text = errorDescription ?: "Please check your internet connection and try again.",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                            Button(
                                onClick = {
                                    hasError = false
                                    errorDescription = null
                                    webView.loadUrl(currentUrl)
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = MagentaPrimary),
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text("Retry", color = Color.White)
                            }
                        }
                    }
                }
            } else {
                AndroidView(
                    factory = { webView },
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("in_app_webview")
                )
            }
        }
    }
}
