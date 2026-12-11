package kr.co.youtubelite

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.*
import android.content.res.Configuration
import androidx.recyclerview.widget.GridLayoutManager
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.RecyclerView

class MainActivity : AppCompatActivity() {
    private val api = YouTubeApi()
    private lateinit var adapter: VideoAdapter
    private lateinit var statusText: TextView
    private lateinit var progress: ProgressBar
    private lateinit var retryButton: Button
    private lateinit var videoList: RecyclerView
    private val favoriteVideos = LinkedHashMap<String, Video>()
    private var showingFavorites = false
    private var refreshAfterPlayer = false
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        val list = findViewById<RecyclerView>(R.id.videoList)
        videoList = list
        statusText = findViewById(R.id.statusText)
        progress = findViewById(R.id.loadingProgress)
        retryButton = findViewById(R.id.retryButton)

        loadSavedFavorites()
        adapter = VideoAdapter(
            click = { video ->
                refreshAfterPlayer = true
                startActivity(
                    Intent(this, PlayerActivity::class.java)
                        .putExtra("id", video.id)
                        .putExtra("title", video.title)
                )
            },
            favoriteClick = { video -> toggleFavorite(video) }
        )
        adapter.setFavorites(favoriteVideos.keys)
        val prefs = getSharedPreferences("display_settings", MODE_PRIVATE)
        applyDisplaySettings(
            prefs.getFloat("font_scale", 1.20f),
            prefs.getFloat("thumbnail_scale", 1.20f),
            prefs.getBoolean("high_contrast", false)
        )
        list.adapter = adapter
        list.setHasFixedSize(true)

        findViewById<ImageButton>(R.id.searchButton).setOnClickListener { searchDialog() }
        findViewById<ImageButton>(R.id.settingsButton).setOnClickListener { displaySettingsDialog() }
        findViewById<Button>(R.id.homeChip).setOnClickListener { showingFavorites = false; loadPopular() }
        findViewById<Button>(R.id.shortsChip).setOnClickListener {
            showNotice("쇼츠 피드는 아직 준비 중입니다. 현재 버전은 일반 영상 재생을 지원합니다.")
        }
        findViewById<Button>(R.id.subscriptionsChip).setOnClickListener {
            openYouTubeInBrowser("https://www.youtube.com/feed/subscriptions")
        }
        findViewById<Button>(R.id.savedChip).setOnClickListener { showFavorites() }
        findViewById<Button>(R.id.accountChip).setOnClickListener {
            openYouTubeLogin()
        }
        findViewById<Button>(R.id.newsChip).setOnClickListener { searchVideos("한국 뉴스 오늘") }
        findViewById<Button>(R.id.musicChip).setOnClickListener { searchVideos("한국 인기 음악") }
        findViewById<Button>(R.id.cookingChip).setOnClickListener { searchVideos("한국 요리 레시피") }
        findViewById<Button>(R.id.travelChip).setOnClickListener { searchVideos("국내 여행 명소") }
        retryButton.setOnClickListener { loadPopular() }

        if (savedInstanceState != null) {
            val ids = savedInstanceState.getStringArrayList("video_ids").orEmpty()
            val titles = savedInstanceState.getStringArrayList("video_titles").orEmpty()
            val thumbs = savedInstanceState.getStringArrayList("video_thumbs").orEmpty()
            val restored = ids.indices.mapNotNull { i ->
                if (i < titles.size && i < thumbs.size) Video(ids[i], titles[i], thumbs[i]) else null
            }
            if (restored.isNotEmpty()) {
                adapter.submit(restored)
                showContentState(restored.size, savedInstanceState.getString("list_heading") ?: "이전 목록")
            } else {
                loadPopular()
            }
        } else {
            loadPopular()
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        ThumbnailLoader.trimMemory(level)
    }

    override fun onResume() {
        super.onResume()
        if (refreshAfterPlayer && ::adapter.isInitialized && !showingFavorites) {
            refreshAfterPlayer = false
            loadPopular()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        val items = adapter.snapshot()
        outState.putStringArrayList("video_ids", ArrayList(items.map { it.id }))
        outState.putStringArrayList("video_titles", ArrayList(items.map { it.title }))
        outState.putStringArrayList("video_thumbs", ArrayList(items.map { it.thumbnail }))
        outState.putString("list_heading", statusText.text.toString().substringBefore(" ·"))
    }

    private fun loadSavedFavorites() {
        favoriteVideos.clear()
        val raw = getSharedPreferences("saved_videos", MODE_PRIVATE).getString("items", "[]")
        try {
            val array = org.json.JSONArray(raw)
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                val video = Video(obj.getString("id"), obj.getString("title"), obj.getString("thumbnail"))
                favoriteVideos[video.id] = video
            }
        } catch (_: Exception) {
            favoriteVideos.clear()
        }
    }
