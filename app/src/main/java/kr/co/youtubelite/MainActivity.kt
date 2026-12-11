package kr.co.youtubelite

import android.annotation.SuppressLint
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

/** Mobile-site prototype with Fold-like viewport presets. YouTube's own page remains intact. */
class MainActivity : AppCompatActivity() {
    private lateinit var webView: WebView
    private lateinit var progress: ProgressBar
    private lateinit var status: TextView

    // Wider virtual mobile viewport generally lets responsive sites fit more cards per row.
    // Actual column counts remain controlled by YouTube's responsive page implementation.
    private val viewportWidths = intArrayOf(390, 430, 470, 510, 550)
    private var densityIndex = 1 // Fold-like, slightly wider-than-phone starting point.
    private val textZooms = intArrayOf(120, 110, 100, 95, 90)
    private val densityLabels = arrayOf("큼", "기본", "촘촘", "더 촘촘", "최대")

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.BLACK
        window.navigationBarColor = Color.BLACK

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.WHITE)
        }
        val toolbar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(3), dp(2), dp(3), dp(2))
            setBackgroundColor(Color.rgb(248, 248, 248))
        }
        fun toolButton(label: String, action: () -> Unit): Button = Button(this).apply {
            text = label
            textSize = 12f
            isAllCaps = false
            minHeight = dp(46)
            minWidth = dp(44)
            setPadding(dp(2), 0, dp(2), 0)
            setOnClickListener { action() }
        }
        toolbar.addView(toolButton("뒤로") { if (webView.canGoBack()) webView.goBack() },
            LinearLayout.LayoutParams(0, dp(48), 0.8f))
        toolbar.addView(toolButton("새로고침") { webView.reload() },
            LinearLayout.LayoutParams(0, dp(48), 1f))
        toolbar.addView(toolButton("열 −") { changeDensity(-1) },
            LinearLayout.LayoutParams(0, dp(48), 0.8f))
        toolbar.addView(toolButton("열 +") { changeDensity(1) },
            LinearLayout.LayoutParams(0, dp(48), 0.8f))
        root.addView(toolbar, LinearLayout.LayoutParams(-1, dp(50)))

        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
        }
        root.addView(progress, LinearLayout.LayoutParams(-1, dp(3)))
        status = TextView(this).apply {
            text = densityStatus()
            textSize = 11f
            setTextColor(Color.DKGRAY)
            setPadding(dp(8), dp(2), dp(8), dp(2))
        }
        root.addView(status, LinearLayout.LayoutParams(-1, dp(22)))

        webView = WebView(this)
        webView.setBackgroundColor(Color.WHITE)
        webView.isVerticalScrollBarEnabled = true
        webView.isHorizontalScrollBarEnabled = false
        webView.settings.apply {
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
            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(false)
            mediaPlaybackRequiresUserGesture = true
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            // Force a mobile browser identity; viewport below emulates a large-fold phone.
            userAgentString = "Mozilla/5.0 (Linux; Android 13; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"
            textZoom = textZooms[densityIndex]
        }
        CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(webView, true)
        }
        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                progress.progress = newProgress
                progress.visibility = if (newProgress >= 100) View.GONE else View.VISIBLE
            }
            override fun onReceivedTitle(view: WebView?, title: String?) {
                status.text = "${densityStatus()}  ·  ${title?.take(35) ?: "YouTube 모바일"}"
            }
        }
        webView.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                applyMobileViewport()
                status.text = densityStatus()
                progress.visibility = View.GONE
            }
            override fun onReceivedError(view: WebView?, errorCode: Int, description: String?, failingUrl: String?) {
                status.text = "연결 오류: ${description ?: errorCode}"
            }
        }
        root.addView(webView, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)

        if (savedInstanceState != null) {
            webView.restoreState(savedInstanceState)
        } else {
            webView.loadUrl("https://m.youtube.com/")
        }
    }

    private fun changeDensity(delta: Int) {
        val next = (densityIndex + delta).coerceIn(viewportWidths.indices)
        if (next == densityIndex) {
            Toast.makeText(this, "이미 가장 ${if (delta < 0) "큰" else "촘촘한"} 배열입니다.", Toast.LENGTH_SHORT).show()
            return
        }
        densityIndex = next
        webView.settings.textZoom = textZooms[densityIndex]
        applyMobileViewport()
        status.text = densityStatus()
        Toast.makeText(this, "배열 ${densityLabels[densityIndex]} · 글씨 ${textZooms[densityIndex]}%", Toast.LENGTH_SHORT).show()
    }

    /** Adjusts the mobile CSS viewport, not YouTube's DOM or player controls. */
    private fun applyMobileViewport() {
        if (!::webView.isInitialized) return
        val width = viewportWidths[densityIndex]
        val script = "(function(){var m=document.querySelector('meta[name=viewport]');if(!m){m=document.createElement('meta');m.name='viewport';document.head.appendChild(m);}m.setAttribute('content','width=${width}, initial-scale=1, maximum-scale=5, user-scalable=yes');window.dispatchEvent(new Event('resize'));})();"
        webView.evaluateJavascript(script, null)
    }

    private fun densityStatus(): String = "모바일 폴드형 · 배열 ${densityLabels[densityIndex]} · 글씨 ${textZooms[densityIndex]}%"

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt("densityIndex", densityIndex)
        if (::webView.isInitialized) webView.saveState(outState)
        super.onSaveInstanceState(outState)
    }

    override fun onRestoreInstanceState(savedInstanceState: Bundle) {
        densityIndex = savedInstanceState.getInt("densityIndex", 1).coerceIn(viewportWidths.indices)
        super.onRestoreInstanceState(savedInstanceState)
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        if (::webView.isInitialized && webView.canGoBack()) webView.goBack() else super.onBackPressed()
    }

    override fun onDestroy() {
        if (::webView.isInitialized) {
            webView.stopLoading()
            webView.webChromeClient = null
            webView.webViewClient = WebViewClient()
            webView.destroy()
        }
        super.onDestroy()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
