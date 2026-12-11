package kr.co.youtubelite

import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.*
import android.widget.TextView
import android.widget.Button
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity

class PlayerActivity : AppCompatActivity() {
    private lateinit var web: WebView
    private lateinit var qualityButton: Button
    private var customView: View? = null
    private var customCallback: WebChromeClient.CustomViewCallback? = null
    private var savedUiVisibility = 0
    private var videoId: String = ""
    private var qualityIndex = 0
    private var pageFailed = false
    private val videoTitle: String by lazy { intent.getStringExtra("title").orEmpty() }

    private val qualityLabels = arrayOf("자동 (권장)", "높음 (최대 1080p 요청)", "중간 (480p 요청)", "절약 (360p 요청)")
    private val qualityHints = arrayOf("", "hd1080", "large", "medium")

    @Suppress("SetJavaScriptEnabled", "DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_player)
        videoId = intent.getStringExtra("id").orEmpty()
        if (!videoId.matches(Regex("[A-Za-z0-9_-]{11}"))) {
            Toast.makeText(this, "영상 주소가 올바르지 않습니다.", Toast.LENGTH_LONG).show()
            finish()
            return
        }

        val prefs = getSharedPreferences("display_settings", MODE_PRIVATE)
        val fontScale = prefs.getFloat("font_scale", 1.20f)
        findViewById<TextView>(R.id.playerTitle).apply {
            text = intent.getStringExtra("title").orEmpty()
            textSize = 17f * fontScale
        }
        findViewById<TextView>(R.id.playerHelp).apply {
            text = "화질은 자동으로 조절됩니다. YouTube 재생 화면의 설정(⚙)에서도 화질을 바꿀 수 있습니다."
            textSize = 13f * fontScale
        }
        findViewById<Button>(R.id.backToList).apply {
            textSize = 16f * fontScale
            minHeight = (52 * resources.displayMetrics.density).toInt()
            setOnClickListener { finish() }
        }

        val playerPrefs = getSharedPreferences("player_settings", MODE_PRIVATE)
        qualityIndex = playerPrefs.getInt("quality_index", 0).coerceIn(0, qualityLabels.lastIndex)
        qualityButton = findViewById(R.id.qualityButton)
        updateQualityButton()
        qualityButton.setOnClickListener { showQualityDialog() }

        web = findViewById(R.id.playerWebView)
        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = true
            builtInZoomControls = false
            displayZoomControls = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            cacheMode = WebSettings.LOAD_DEFAULT
            setSupportMultipleWindows(false)
        }
        web.setBackgroundColor(android.graphics.Color.BLACK)
        web.addJavascriptInterface(WatchBridge(), "AndroidWatch")
        web.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                pageFailed = false
            }
            override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                if (request?.isForMainFrame == true) showPlayerError()
            }
            override fun onReceivedHttpError(view: WebView?, request: WebResourceRequest?, response: WebResourceResponse?) {
                if (request?.isForMainFrame == true && (response?.statusCode ?: 200) >= 400) showPlayerError()
            }
            override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
                showPlayerError("재생 화면 메모리가 부족해 종료됐습니다. 다른 앱을 닫고 다시 시도해 주세요.")
                return true
            }
        }
        web.webChromeClient = object : WebChromeClient() {
            override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                if (view == null || customView != null) { callback?.onCustomViewHidden(); return }
                customView = view
                customCallback = callback
                savedUiVisibility = window.decorView.systemUiVisibility
                (window.decorView as ViewGroup).addView(view, ViewGroup.LayoutParams(-1, -1))
                window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
                window.decorView.systemUiVisibility =
                    View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                    View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                    View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            }
            override fun onHideCustomView() { leaveFullscreen() }
        }
        loadVideo()
    }

    private fun showQualityDialog() {
        AlertDialog.Builder(this)
            .setTitle("재생 화질 선택")
            .setSingleChoiceItems(qualityLabels, qualityIndex) { dialog, which ->
                val changed = qualityIndex != which
                qualityIndex = which
                getSharedPreferences("player_settings", MODE_PRIVATE).edit()
                    .putInt("quality_index", qualityIndex).apply()
                updateQualityButton()
                dialog.dismiss()
                if (changed) {
                    AlertDialog.Builder(this)
                        .setMessage("화질 설정을 적용하려면 영상이 다시 시작됩니다. 계속할까요?")
                        .setPositiveButton("다시 시작") { _, _ -> loadVideo() }
                        .setNegativeButton("나중에", null)
                        .show()
                }
            }
            .setNegativeButton("닫기", null)
            .show()
    }

    private fun updateQualityButton() {
        qualityButton.text = "화질: ${qualityLabels[qualityIndex]}"
    }

    private fun loadVideo() {
        pageFailed = false
        val hint = qualityHints[qualityIndex]
        val qualityParam = if (hint.isBlank()) "" else ",vq:'$hint'"
        val html = """
            <!doctype html><html><head>
            <meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1">
            <style>html,body{margin:0;padding:0;background:#000;width:100%;height:100%;overflow:hidden}
            #player{position:absolute;inset:0;width:100%;height:100%}</style></head><body>
            <div id="player"></div>
            <script>
              var player, watchTimer=null, lastTime=0;
              function onYouTubeIframeAPIReady(){
                player=new YT.Player('player',{
                  width:'100%',height:'100%',videoId:'$videoId',
                  playerVars:{autoplay:1,playsinline:1,controls:1,rel:0,enablejsapi:1,origin:'https://www.youtube-nocookie.com'$qualityParam},
                  events:{onReady:onReady,onStateChange:onState}
                });
              }
              function onReady(){ try{lastTime=player.getCurrentTime()||0;}catch(e){} }
              function onState(event){
                if(event.data===YT.PlayerState.PLAYING){
                  try{lastTime=player.getCurrentTime()||0;}catch(e){}
                  if(watchTimer)clearInterval(watchTimer);
                  watchTimer=setInterval(function(){
                    try{
                      var now=player.getCurrentTime()||0;
                      var duration=player.getDuration()||0;
                      var delta=Math.max(0,Math.min(12,Math.round(now-lastTime)));
                      lastTime=now;
                      if(delta>0 && window.AndroidWatch)AndroidWatch.onWatch(delta,Math.round(duration),false);
                    }catch(e){}
                  },10000);
                }else if(watchTimer){clearInterval(watchTimer);watchTimer=null;}
                if(event.data===YT.PlayerState.ENDED){
                  try{if(window.AndroidWatch)AndroidWatch.onWatch(0,Math.round(player.getDuration()||0),true);}catch(e){}
                }
              }
              var tag=document.createElement('script');tag.src='https://www.youtube.com/iframe_api';
              document.head.appendChild(tag);
            </script></body></html>
        """.trimIndent()
        web.loadDataWithBaseURL("https://www.youtube-nocookie.com", html, "text/html", "UTF-8", null)
    }

    inner class WatchBridge {
        @JavascriptInterface
        fun onWatch(seconds: Int, duration: Int, ended: Boolean) {
            RecommendationStore.record(this@PlayerActivity, videoId, videoTitle, seconds, duration, ended)
        }
    }

    private fun showPlayerError(message: String = "영상을 불러오지 못했습니다. 인터넷 연결을 확인하고 다시 시도해 주세요.") {
        if (pageFailed || isFinishing) return
        pageFailed = true
        runOnUiThread {
            Toast.makeText(this, message, Toast.LENGTH_LONG).show()
            AlertDialog.Builder(this)
                .setTitle("재생 오류")
                .setMessage(message)
                .setPositiveButton("다시 시도") { _, _ -> loadVideo() }
                .setNegativeButton("목록으로", null)
                .show()
        }
    }

    private fun leaveFullscreen() {
        val view = customView ?: return
        (window.decorView as ViewGroup).removeView(view)
        customView = null
        customCallback?.onCustomViewHidden()
        customCallback = null
        window.clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        window.decorView.systemUiVisibility = savedUiVisibility
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        if (customView != null) leaveFullscreen() else super.onBackPressed()
    }
    override fun onPause() { if (::web.isInitialized) { web.onPause(); web.pauseTimers() }; super.onPause() }
    override fun onResume() { super.onResume(); if (::web.isInitialized) web.resumeTimers() }
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (::web.isInitialized && level >= TRIM_MEMORY_RUNNING_LOW) web.clearCache(false)
    }
    override fun onDestroy() {
        if (::web.isInitialized) {
            leaveFullscreen()
            web.stopLoading()
            web.loadUrl("about:blank")
            web.clearHistory()
            web.removeAllViews()
            web.destroy()
        }
        super.onDestroy()
    }
}
