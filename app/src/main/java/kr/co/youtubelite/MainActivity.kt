package kr.co.youtubelite

import android.annotation.SuppressLint
import android.app.AlertDialog
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

/**
 * Shows the real YouTube mobile website without custom home/tab/navigation bars.
 * A single floating settings control changes the emulated mobile CSS viewport.
 */
class MainActivity : AppCompatActivity() {
    private lateinit var webView: WebView
    private lateinit var settingsButton: TextView
    private val widths = intArrayOf(400, 430, 460, 490, 520)
    private val labels = arrayOf("작게", "기본", "폴드형", "넓게", "최대")
    private var widthIndex = 2

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        widthIndex = getSharedPreferences("dongsan_web", MODE_PRIVATE)
            .getInt("viewport_index", 2).coerceIn(widths.indices)

        window.statusBarColor = Color.BLACK
        window.navigationBarColor = Color.BLACK

        val container = FrameLayout(this)
        webView = WebView(this).apply {
            setBackgroundColor(Color.WHITE)
            isVerticalScrollBarEnabled = true
            isHorizontalScrollBarEnabled = false
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                databaseEnabled = true
                loadsImagesAutomatically = true
                blockNetworkImage = false
                cacheMode = WebSettings.LOAD_DEFAULT
                useWideViewPort = true
                loadWithOverviewMode = false
                setSupportZoom(true)
                builtInZoomControls = true
                displayZoomControls = false
                javaScriptCanOpenWindowsAutomatically = true
                setSupportMultipleWindows(false)
                // Allow media to start without WebView's extra gesture gate.
                // YouTube may still apply its own autoplay/mute behavior.
                mediaPlaybackRequiresUserGesture = false
                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                userAgentString = "Mozilla/5.0 (Linux; Android 13; Mobile; rv:120.0) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"
            }
            webChromeClient = WebChromeClient()
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    applyMobileViewport()
                    // Persist YouTube/Google session cookies after navigation.
                    CookieManager.getInstance().flush()
                }
            }
        }
        CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(webView, true)
        }
        container.addView(webView, FrameLayout.LayoutParams(-1, -1))

        settingsButton = TextView(this).apply {
            text = "⚙"
            textSize = 24f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setBackgroundColor(0xAA222222.toInt())
            contentDescription = "동산유튜브 설정"
            setOnClickListener { showSettings() }
            elevation = dp(6).toFloat()
        }
        val buttonSize = dp(48)
        val buttonParams = FrameLayout.LayoutParams(buttonSize, buttonSize, Gravity.END or Gravity.BOTTOM)
        buttonParams.setMargins(0, 0, dp(12), dp(18))
        container.addView(settingsButton, buttonParams)

        setContentView(container)
        if (savedInstanceState != null) {
            webView.restoreState(savedInstanceState)
        }
        if (webView.url.isNullOrEmpty()) {
            webView.loadUrl("https://m.youtube.com/")
        }
    }

    private fun showSettings() {
        val options = labels.mapIndexed { i, label ->
            "$label  ·  모바일 화면 폭 ${widths[i]}px${if (i == widthIndex) "  ✓" else ""}"
        }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("화면 배열 설정")
            .setSingleChoiceItems(options, widthIndex) { dialog, which ->
                widthIndex = which
                getSharedPreferences("dongsan_web", MODE_PRIVATE).edit()
                    .putInt("viewport_index", widthIndex).apply()
                dialog.dismiss()
                applyMobileViewport()
                Toast.makeText(this, "모바일 화면: ${labels[widthIndex]}", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("닫기", null)
            .show()
    }

    /**
     * Sets the page's mobile CSS viewport. This changes the responsive layout
     * selected by YouTube; it does not rewrite YouTube's own page or guarantee
     * an exact number of columns.
     */
    private fun applyMobileViewport() {
        if (!::webView.isInitialized) return
        val width = widths[widthIndex]
        val js = """
            (function() {
              var meta = document.querySelector('meta[name="viewport"]');
              if (!meta) {
                meta = document.createElement('meta');
                meta.name = 'viewport';
                document.head.appendChild(meta);
              }
              meta.setAttribute('content', 'width=$width, initial-scale=1, maximum-scale=5, user-scalable=yes');
              window.dispatchEvent(new Event('resize'));
            })();
        """.trimIndent()
        webView.evaluateJavascript(js, null)
    }

    override fun onPause() {
        if (::webView.isInitialized) {
            CookieManager.getInstance().flush()
            webView.onPause()
        }
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        if (::webView.isInitialized) webView.onResume()
    }

    override fun onStop() {
        CookieManager.getInstance().flush()
        super.onStop()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        if (::webView.isInitialized) webView.saveState(outState)
        super.onSaveInstanceState(outState)
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        if (::webView.isInitialized && webView.canGoBack()) webView.goBack()
        else super.onBackPressed()
    }

    override fun onDestroy() {
        if (::webView.isInitialized) {
            CookieManager.getInstance().flush()
            webView.stopLoading()
            webView.webChromeClient = null
            webView.webViewClient = WebViewClient()
            webView.destroy()
        }
        super.onDestroy()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
