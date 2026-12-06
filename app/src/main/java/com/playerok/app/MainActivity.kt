package com.playerok.app

import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.net.http.SslError
import android.os.Handler
import android.os.Looper
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.widget.TextView
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature
import androidx.webkit.WebViewCompat
import androidx.browser.customtabs.CustomTabColorSchemeParams
import androidx.browser.customtabs.CustomTabsIntent
import org.json.JSONTokener
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ProgressBar
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout

// Сколько раз подряд падал встроенный браузер (чтобы не уйти в бесконечный перезапуск)
private var renderCrashes = 0

class MainActivity : AppCompatActivity() {

    companion object {
        // Страница, которая открывается при запуске приложения
        private const val START_URL = "https://playerok.com/profile/TmSHOP1/products"

        // Этот домен (и его поддомены) открывается внутри приложения.
        // Все остальные ссылки открываются во внешнем браузере.
        private const val APP_HOST = "playerok.com"
    }

    private lateinit var rootLayout: FrameLayout
    private lateinit var webView: WebView
    private lateinit var swipeRefresh: SwipeRefreshLayout
    private lateinit var progressBar: ProgressBar
    private lateinit var errorView: View

    private var fileCallback: ValueCallback<Array<Uri>>? = null
    private lateinit var errorDetails: TextView
    private lateinit var hintBar: View
    private lateinit var hintText: TextView
    private var blankChecks = 0

    private var pageHasError = false
    private var softError = false

    // Если страница грузится слишком долго — показываем подсказку с кнопками
    private val uiHandler = Handler(Looper.getMainLooper())
    private val loadWatchdog = Runnable {
        showHint(getString(R.string.error_timeout))
    }

    // Через несколько секунд после загрузки проверяем, что страница не пустая
    private val blankCheck = Runnable { inspectPage() }

    // Выбор файла (загрузка фото и документов на сайт)
    private val fileChooser = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val uris = WebChromeClient.FileChooserParams.parseResult(result.resultCode, result.data)
        fileCallback?.onReceiveValue(uris)
        fileCallback = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        rootLayout = findViewById(R.id.rootLayout)
        webView = findViewById(R.id.webView)
        swipeRefresh = findViewById(R.id.swipeRefresh)
        progressBar = findViewById(R.id.progressBar)
        errorView = findViewById(R.id.errorView)
        errorDetails = findViewById(R.id.errorDetails)
        hintBar = findViewById(R.id.hintBar)
        hintText = findViewById(R.id.hintText)
        findViewById<Button>(R.id.hintOpen).setOnClickListener { openInChrome(currentUrlOrStart()) }
        findViewById<Button>(R.id.hintClose).setOnClickListener { hideHint() }

        setupInsets()
        setupWebView()
        setupSwipeRefresh()
        setupBackButton()

        findViewById<Button>(R.id.retryButton).setOnClickListener {
            setErrorVisible(false)
            reloadPage()
        }

        // Запасной вариант: открыть эту же страницу в обычном браузере телефона
        findViewById<Button>(R.id.browserButton).setOnClickListener {
            openInChrome(currentUrlOrStart())
        }

        if (savedInstanceState == null || webView.restoreState(savedInstanceState) == null) {
            webView.loadUrl(START_URL)
        }
    }

    // Отступы под статус-бар, вырез камеры, навигацию и клавиатуру
    private fun setupInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(rootLayout) { view, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            view.setPadding(bars.left, bars.top, bars.right, maxOf(bars.bottom, ime.bottom))
            WindowInsetsCompat.CONSUMED
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebView() {
        webView.setBackgroundColor(ContextCompat.getColor(this, R.color.playerok_blue))

        CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(webView, true)
        }

        // Отладка через chrome://inspect (только в debug-сборке)
        if ((applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
            WebView.setWebContentsDebuggingEnabled(true)
        }

        // Не отправляем заголовок X-Requested-With: по нему сайты распознают WebView
        if (WebViewFeature.isFeatureSupported(WebViewFeature.REQUESTED_WITH_HEADER_ALLOW_LIST)) {
            WebSettingsCompat.setRequestedWithHeaderOriginAllowList(webView.settings, emptySet())
        }

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            useWideViewPort = true
            loadWithOverviewMode = false
            setSupportZoom(false)
            builtInZoomControls = false
            displayZoomControls = false
            mediaPlaybackRequiresUserGesture = false
            javaScriptCanOpenWindowsAutomatically = true
            allowFileAccess = false
            allowContentAccess = true
            cacheMode = WebSettings.LOAD_DEFAULT
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            // Убираем пометку "wv", чтобы сайт вёл себя как в обычном Chrome
            // User-Agent как у обычного мобильного Chrome: без "wv" и без "Version/4.0"
            userAgentString = userAgentString.replace("; wv", "").replace(" Version/4.0", "")
        }

        webView.webViewClient = object : WebViewClient() {

            override fun shouldOverrideUrlLoading(
                view: WebView,
                request: WebResourceRequest
            ): Boolean {
                if (!request.isForMainFrame) return false
                if (shouldStayInApp(request.url)) return false
                openExternal(request.url)
                return true
            }

            override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                setErrorVisible(false)
                progressBar.visibility = View.VISIBLE
                uiHandler.removeCallbacks(loadWatchdog)
                uiHandler.postDelayed(loadWatchdog, 40000L)
                uiHandler.removeCallbacks(blankCheck)
                hideHint()
            }

            override fun onPageFinished(view: WebView, url: String?) {
                uiHandler.removeCallbacks(loadWatchdog)
                swipeRefresh.isRefreshing = false
                // Страница всё-таки загрузилась — прячем подсказку про долгую загрузку
                if (softError) setErrorVisible(false)
                if (!pageHasError) progressBar.visibility = View.GONE
                CookieManager.getInstance().flush()
                scheduleInspection()
            }

            override fun onReceivedError(
                view: WebView,
                request: WebResourceRequest,
                error: WebResourceError
            ) {
                if (!request.isForMainFrame) return
                val description = error.description?.toString().orEmpty()
                // ERR_ABORTED — обычная отмена перехода (например, при редиректе), это не ошибка
                if (description.contains("ERR_ABORTED")) return
                uiHandler.removeCallbacks(loadWatchdog)
                showError(getString(R.string.error_details, description, error.errorCode))
            }

            override fun onReceivedSslError(
                view: WebView,
                handler: SslErrorHandler,
                error: SslError
            ) {
                // Небезопасное соединение не пропускаем, но объясняем причину
                handler.cancel()
                uiHandler.removeCallbacks(loadWatchdog)
                showError(getString(R.string.error_ssl))
            }

            override fun onRenderProcessGone(
                view: WebView,
                detail: RenderProcessGoneDetail
            ): Boolean {
                // Встроенный браузер аварийно завершился — пересоздаём экран
                if (renderCrashes++ < 2) {
                    recreate()
                } else {
                    showError(getString(R.string.error_crash))
                }
                return true
            }
        }

        webView.webChromeClient = object : WebChromeClient() {

            override fun onProgressChanged(view: WebView, newProgress: Int) {
                progressBar.progress = newProgress
                progressBar.visibility =
                    if (newProgress < 100 && !pageHasError) View.VISIBLE else View.GONE
            }

            override fun onShowFileChooser(
                view: WebView,
                callback: ValueCallback<Array<Uri>>,
                params: FileChooserParams
            ): Boolean {
                fileCallback?.onReceiveValue(null)
                fileCallback = callback
                return try {
                    fileChooser.launch(params.createIntent())
                    true
                } catch (e: Exception) {
                    fileCallback = null
                    false
                }
            }
        }

        // Скачивание файлов — отдаём браузеру/менеджеру загрузок системы
        webView.setDownloadListener { url, _, _, _, _ ->
            openExternal(Uri.parse(url))
        }
    }

    private fun setupSwipeRefresh() {
        swipeRefresh.setColorSchemeResources(R.color.playerok_blue)
        swipeRefresh.setOnRefreshListener { reloadPage() }
        // Обновление свайпом работает только когда страница прокручена в самый верх
        swipeRefresh.setOnChildScrollUpCallback { _, _ -> webView.scrollY > 0 }
    }

    private fun setupBackButton() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (webView.canGoBack()) {
                    webView.goBack()
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })
    }

    private fun reloadPage() {
        val current = webView.url
        if (current.isNullOrEmpty() || current == "about:blank") {
            webView.loadUrl(START_URL)
        } else {
            webView.reload()
        }
    }

    private fun setErrorVisible(visible: Boolean) {
        pageHasError = visible
        softError = false
        errorView.visibility = if (visible) View.VISIBLE else View.GONE
        if (visible) {
            progressBar.visibility = View.GONE
            swipeRefresh.isRefreshing = false
        }
    }

    // Показывает экран ошибки с причиной. soft = true для "долго грузится":
    // такая подсказка сама скроется, если страница всё же загрузится.
    private fun showError(message: String, soft: Boolean = false) {
        errorDetails.text = message
        setErrorVisible(true)
        softError = soft
    }

    private fun currentUrlOrStart(): String {
        val current = webView.url
        return if (current != null && current.startsWith("http")) current else START_URL
    }

    private fun webViewVersion(): String {
        return try {
            WebViewCompat.getCurrentWebViewPackage(this)?.versionName ?: "?"
        } catch (e: Exception) {
            "?"
        }
    }

    // Открыть страницу в настоящем Chrome (Custom Tab) — работает, даже если сайт не любит WebView
    private fun openInChrome(url: String) {
        try {
            val colors = CustomTabColorSchemeParams.Builder()
                .setToolbarColor(ContextCompat.getColor(this, R.color.playerok_blue))
                .build()
            CustomTabsIntent.Builder()
                .setDefaultColorSchemeParams(colors)
                .setShowTitle(true)
                .build()
                .launchUrl(this, Uri.parse(url))
        } catch (e: Exception) {
            openExternal(Uri.parse(url))
        }
    }

    private fun showHint(message: String) {
        hintText.text = message
        hintBar.visibility = View.VISIBLE
    }

    private fun hideHint() {
        hintBar.visibility = View.GONE
    }

    private fun scheduleInspection() {
        blankChecks = 0
        uiHandler.removeCallbacks(blankCheck)
        uiHandler.postDelayed(blankCheck, 5000L)
    }

    // Проверяем, что на странице есть содержимое, а не пустой экран или проверка браузера
    private fun inspectPage() {
        if (isFinishing || isDestroyed || pageHasError) return
        val script = "(function(){var b=document.body;var n=b?b.innerText.trim().length:-1;return document.title+'|'+n;})()"
        webView.evaluateJavascript(script) { raw ->
            val value = try {
                JSONTokener(raw ?: "null").nextValue() as? String
            } catch (e: Exception) {
                null
            }
            if (value != null) {
                val parts = value.split("|")
                val length = parts.last().toIntOrNull()
                val title = parts.dropLast(1).joinToString("|")
                val challenge = Regex(
                    "just a moment|attention required|checking your browser|verify you are human|один момент",
                    RegexOption.IGNORE_CASE
                ).containsMatchIn(title)
                val blank = length != null && length <= 30
                when {
                    challenge -> showHint(getString(R.string.hint_challenge))
                    blank -> showHint(getString(R.string.hint_blank, webViewVersion()))
                    else -> hideHint()
                }
                if ((challenge || blank) && blankChecks < 4) {
                    blankChecks++
                    uiHandler.postDelayed(blankCheck, 5000L)
                }
            }
        }
    }

    private fun shouldStayInApp(uri: Uri): Boolean {
        val scheme = uri.scheme?.lowercase() ?: return true
        if (scheme == "http" || scheme == "https") {
            val host = uri.host?.lowercase() ?: return true
            return host == APP_HOST || host.endsWith("." + APP_HOST)
        }
        return scheme == "about" || scheme == "blob" || scheme == "data" || scheme == "javascript"
    }

    private fun openExternal(uri: Uri) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, uri))
        } catch (e: Exception) {
            // Нет приложения, которое может открыть эту ссылку
        }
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
        CookieManager.getInstance().flush()
        super.onPause()
    }

    override fun onDestroy() {
        uiHandler.removeCallbacksAndMessages(null)
        (webView.parent as? ViewGroup)?.removeView(webView)
        webView.stopLoading()
        webView.destroy()
        super.onDestroy()
    }
}
