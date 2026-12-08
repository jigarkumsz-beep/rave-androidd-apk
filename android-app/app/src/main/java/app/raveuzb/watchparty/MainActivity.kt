package app.raveuzb.watchparty

import android.Manifest
import android.annotation.SuppressLint
import android.app.Dialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Message
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

class MainActivity : AppCompatActivity() {

    private lateinit var contentHost: FrameLayout
    private lateinit var webView: WebView
    private lateinit var fullscreenContainer: FrameLayout
    private lateinit var splashOverlay: LinearLayout
    private lateinit var offlineOverlay: LinearLayout
    private lateinit var retryButton: Button

    private var customView: View? = null
    private var customViewCallback: WebChromeClient.CustomViewCallback? = null
    private var pendingWebPermissionRequest: PermissionRequest? = null
    private var pendingFilePathCallback: ValueCallback<Array<Uri>>? = null
    private var popupDialog: Dialog? = null
    private var popupWebView: WebView? = null
    private var lastBackPressedAtMs: Long = 0L
    private var splashHidden: Boolean = false
    private var pageHadMainFrameError: Boolean = false

    private val appBaseUrl: String by lazy { BuildConfig.RAVE_SERVER_URL.trimEnd('/') }

    private val audioPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { results ->
            val request = pendingWebPermissionRequest
            pendingWebPermissionRequest = null
            if (request == null) return@registerForActivityResult

            val granted = results[Manifest.permission.RECORD_AUDIO] == true ||
                ContextCompat.checkSelfPermission(
                    this,
                    Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED

            runOnUiThread {
                try {
                    if (granted) {
                        request.grant(request.resources)
                    } else {
                        request.deny()
                        Toast.makeText(
                            this,
                            getString(R.string.mic_permission_denied),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                } catch (_: IllegalStateException) {
                    // Request already handled or WebView detached
                }
            }
        }

    private val fileChooserLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val callback = pendingFilePathCallback
            pendingFilePathCallback = null
            if (callback == null) return@registerForActivityResult

            val uris = WebChromeClient.FileChooserParams.parseResult(
                result.resultCode,
                result.data
            )
            callback.onReceiveValue(uris)
        }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        WindowCompat.setDecorFitsSystemWindows(window, false)
        @Suppress("DEPRECATION")
        window.statusBarColor = Color.parseColor("#0B0D11")
        @Suppress("DEPRECATION")
        window.navigationBarColor = Color.parseColor("#0B0D11")
        val insetsController = WindowCompat.getInsetsController(window, window.decorView)
        insetsController.isAppearanceLightStatusBars = false
        insetsController.isAppearanceLightNavigationBars = false

        setContentView(R.layout.activity_main)

        contentHost = findViewById(R.id.contentHost)
        webView = findViewById(R.id.webView)
        fullscreenContainer = findViewById(R.id.fullscreenContainer)
        splashOverlay = findViewById(R.id.splashOverlay)
        offlineOverlay = findViewById(R.id.offlineOverlay)
        retryButton = findViewById(R.id.retryButton)

        // Apply system bar + IME insets cleanly so the app never collides with notches or keyboard
        ViewCompat.setOnApplyWindowInsetsListener(contentHost) { view, windowInsets ->
            val bars = windowInsets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime()
            )
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            windowInsets
        }

        configureWebView(webView)
        setupBackNavigation()

        retryButton.setOnClickListener {
            offlineOverlay.visibility = View.GONE
            pageHadMainFrameError = false
            webView.reload()
        }

        // Safety fallback: ensure splash fades out even on slow connections
        splashOverlay.postDelayed({ hideSplashIfNeeded() }, 4500L)

        if (savedInstanceState != null) {
            webView.restoreState(savedInstanceState)
        } else {
            val launchUrl = resolveLaunchUrl(intent)
            webView.loadUrl(launchUrl)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val launchUrl = resolveLaunchUrl(intent)
        if (launchUrl.isNotBlank() && launchUrl != webView.url) {
            webView.loadUrl(launchUrl)
        }
    }

    private fun resolveLaunchUrl(intent: Intent?): String {
        val data = intent?.dataString
        if (!data.isNullOrBlank() && data.startsWith(appBaseUrl)) {
            return data
        }
        return appBaseUrl
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun configureWebView(target: WebView) {
        target.setBackgroundColor(Color.parseColor("#0B0D11"))
        target.overScrollMode = View.OVER_SCROLL_NEVER

        val cookieManager = CookieManager.getInstance()
        cookieManager.setAcceptCookie(true)
        cookieManager.setAcceptThirdPartyCookies(target, true)

        target.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            mediaPlaybackRequiresUserGesture = false
            allowFileAccess = true
            allowContentAccess = true
            useWideViewPort = true
            loadWithOverviewMode = true
            setSupportZoom(false)
            builtInZoomControls = false
            displayZoomControls = false
            setSupportMultipleWindows(true)
            javaScriptCanOpenWindowsAutomatically = true
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            cacheMode = WebSettings.LOAD_DEFAULT
            userAgentString = buildCleanMobileUserAgent(userAgentString)
        }

        target.webViewClient = createMainWebViewClient()
        target.webChromeClient = createMainWebChromeClient()
    }

    private fun buildCleanMobileUserAgent(defaultUa: String): String {
        val cleaned = defaultUa
            .replace("; wv", "")
            .replace(Regex("Version/\\d+\\.\\d+\\s*"), "")
            .trim()
        return "$cleaned RaveAndroidAPK/${BuildConfig.VERSION_NAME}"
    }

    private fun createMainWebViewClient(): WebViewClient = object : WebViewClient() {
        override fun shouldOverrideUrlLoading(
            view: WebView?,
            request: WebResourceRequest?
        ): Boolean {
            val uri = request?.url ?: return false
            val url = uri.toString()
            val scheme = uri.scheme?.lowercase() ?: ""

            if (scheme == "tg" || scheme == "mailto" || scheme == "tel" || scheme == "whatsapp") {
                openExternalUri(uri)
                return true
            }

            if (scheme == "intent") {
                try {
                    val intent = Intent.parseUri(url, Intent.URI_INTENT_SCHEME)
                    startActivity(intent)
                } catch (_: Exception) {
                    // Ignore malformed intent URI
                }
                return true
            }

            val host = uri.host?.lowercase() ?: ""
            if (host == "t.me" || host == "telegram.me" || host == "telegram.dog") {
                openExternalUri(uri)
                return true
            }

            // Keep Rave app, OAuth providers, and embedded video players inside the native shell
            return false
        }

        override fun onPageFinished(view: WebView?, url: String?) {
            super.onPageFinished(view, url)
            if (!pageHadMainFrameError) {
                offlineOverlay.visibility = View.GONE
            }
            hideSplashIfNeeded()
        }

        override fun onReceivedError(
            view: WebView?,
            request: WebResourceRequest?,
            error: WebResourceError?
        ) {
            super.onReceivedError(view, request, error)
            if (request?.isForMainFrame == true) {
                pageHadMainFrameError = true
                hideSplashIfNeeded()
                offlineOverlay.visibility = View.VISIBLE
            }
        }

        override fun onReceivedHttpError(
            view: WebView?,
            request: WebResourceRequest?,
            errorResponse: WebResourceResponse?
        ) {
            super.onReceivedHttpError(view, request, errorResponse)
            if (request?.isForMainFrame == true && (errorResponse?.statusCode ?: 200) >= 500) {
                pageHadMainFrameError = true
                hideSplashIfNeeded()
                offlineOverlay.visibility = View.VISIBLE
            }
        }
    }

    private fun createMainWebChromeClient(): WebChromeClient = object : WebChromeClient() {
        override fun onPermissionRequest(request: PermissionRequest?) {
            if (request == null) return
            val requested = request.resources ?: emptyArray()
            val needsAudio = requested.contains(PermissionRequest.RESOURCE_AUDIO_CAPTURE)

            runOnUiThread {
                if (!needsAudio) {
                    request.grant(requested)
                    return@runOnUiThread
                }

                val hasAudioPermission = ContextCompat.checkSelfPermission(
                    this@MainActivity,
                    Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED

                if (hasAudioPermission) {
                    request.grant(requested)
                } else {
                    pendingWebPermissionRequest?.deny()
                    pendingWebPermissionRequest = request
                    audioPermissionLauncher.launch(
                        arrayOf(
                            Manifest.permission.RECORD_AUDIO,
                            Manifest.permission.MODIFY_AUDIO_SETTINGS
                        )
                    )
                }
            }
        }

        override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
            if (view == null) return
            if (customView != null) {
                onHideCustomView()
            }

            customView = view
            customViewCallback = callback

            fullscreenContainer.removeAllViews()
            fullscreenContainer.addView(
                view,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            )
            fullscreenContainer.visibility = View.VISIBLE
            contentHost.visibility = View.GONE

            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            setImmersiveFullscreen(true)
        }

        override fun onHideCustomView() {
            val view = customView ?: return
            fullscreenContainer.removeView(view)
            fullscreenContainer.visibility = View.GONE
            contentHost.visibility = View.VISIBLE

            customView = null
            try {
                customViewCallback?.onCustomViewHidden()
            } catch (_: Exception) {
                // Ignore if already hidden
            }
            customViewCallback = null

            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            setImmersiveFullscreen(false)
        }

        override fun onShowFileChooser(
            webView: WebView?,
            filePathCallback: ValueCallback<Array<Uri>>?,
            fileChooserParams: FileChooserParams?
        ): Boolean {
            pendingFilePathCallback?.onReceiveValue(null)
            pendingFilePathCallback = filePathCallback

            return try {
                val chooserIntent = fileChooserParams?.createIntent()
                    ?: Intent(Intent.ACTION_GET_CONTENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = "*/*"
                    }
                fileChooserLauncher.launch(chooserIntent)
                true
            } catch (_: ActivityNotFoundException) {
                pendingFilePathCallback?.onReceiveValue(null)
                pendingFilePathCallback = null
                false
            }
        }

        @SuppressLint("SetJavaScriptEnabled")
        override fun onCreateWindow(
            view: WebView?,
            isDialog: Boolean,
            isUserGesture: Boolean,
            resultMsg: Message?
        ): Boolean {
            val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false

            closePopupDialog()

            val childWebView = WebView(this@MainActivity).apply {
                setBackgroundColor(Color.parseColor("#0B0D11"))
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.databaseEnabled = true
                settings.setSupportMultipleWindows(true)
                settings.javaScriptCanOpenWindowsAutomatically = true
                settings.userAgentString = buildCleanMobileUserAgent(settings.userAgentString)
            }
            CookieManager.getInstance().setAcceptThirdPartyCookies(childWebView, true)

            val dialog = Dialog(this@MainActivity, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
            dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
            dialog.setContentView(childWebView)
            dialog.setOnDismissListener {
                if (popupWebView === childWebView) {
                    popupWebView = null
                    popupDialog = null
                }
                childWebView.destroy()
            }

            childWebView.webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(
                    v: WebView?,
                    req: WebResourceRequest?
                ): Boolean {
                    val uri = req?.url ?: return false
                    val host = uri.host?.lowercase() ?: ""
                    if (uri.scheme?.lowercase() == "tg" || host == "t.me" || host == "telegram.me") {
                        openExternalUri(uri)
                        closePopupDialog()
                        return true
                    }
                    return false
                }
            }

            childWebView.webChromeClient = object : WebChromeClient() {
                override fun onCloseWindow(window: WebView?) {
                    closePopupDialog()
                }
            }

            popupWebView = childWebView
            popupDialog = dialog
            dialog.show()

            transport.webView = childWebView
            resultMsg.sendToTarget()
            return true
        }
    }

    private fun closePopupDialog() {
        try {
            popupDialog?.dismiss()
        } catch (_: Exception) {
            // Ignore dismiss errors during teardown
        }
        popupDialog = null
        popupWebView = null
    }

    private fun openExternalUri(uri: Uri) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, uri))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(
                this,
                getString(R.string.external_app_missing),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    private fun setImmersiveFullscreen(enabled: Boolean) {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        if (enabled) {
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    private fun hideSplashIfNeeded() {
        if (splashHidden) return
        splashHidden = true
        splashOverlay.animate()
            .alpha(0f)
            .setDuration(220L)
            .withEndAction {
                splashOverlay.visibility = View.GONE
            }
            .start()
    }

    private fun setupBackNavigation() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (customView != null) {
                    webView.webChromeClient?.onHideCustomView()
                    return
                }
                if (popupDialog?.isShowing == true) {
                    closePopupDialog()
                    return
                }
                if (webView.canGoBack()) {
                    webView.goBack()
                    return
                }

                val now = SystemClock.elapsedRealtime()
                if (now - lastBackPressedAtMs < 2000L) {
                    finish()
                } else {
                    lastBackPressedAtMs = now
                    Toast.makeText(
                        this@MainActivity,
                        getString(R.string.press_back_again_to_exit),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        })
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        webView.saveState(outState)
    }

    override fun onResume() {
        super.onResume()
        webView.onResume()
    }

    override fun onPause() {
        webView.onPause()
        super.onPause()
    }

    override fun onDestroy() {
        closePopupDialog()
        pendingWebPermissionRequest?.deny()
        pendingWebPermissionRequest = null
        pendingFilePathCallback?.onReceiveValue(null)
        pendingFilePathCallback = null
        (webView.parent as? ViewGroup)?.removeView(webView)
        webView.destroy()
        super.onDestroy()
    }
}
