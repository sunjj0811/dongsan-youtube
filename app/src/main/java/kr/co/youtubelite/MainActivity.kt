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

    private fun persistFavorites() {
        val array = org.json.JSONArray()
        favoriteVideos.values.forEach { video ->
            array.put(org.json.JSONObject().apply {
                put("id", video.id)
                put("title", video.title)
                put("thumbnail", video.thumbnail)
            })
        }
        getSharedPreferences("saved_videos", MODE_PRIVATE).edit()
            .putString("items", array.toString()).apply()
        adapter.setFavorites(favoriteVideos.keys)
    }

    private fun toggleFavorite(video: Video) {
        if (favoriteVideos.containsKey(video.id)) {
            favoriteVideos.remove(video.id)
            showNotice("보관함에서 삭제했습니다.")
        } else {
            favoriteVideos[video.id] = video
            showNotice("보관함에 저장했습니다.")
        }
        persistFavorites()
        if (showingFavorites) showFavorites()
    }

    private fun showFavorites() {
        showingFavorites = true
        val saved = favoriteVideos.values.toList()
        adapter.submit(saved)
        showContentState(saved.size, "내 보관함")
        if (saved.isEmpty()) showNotice("아직 저장한 영상이 없습니다. 영상의 ☆ 저장 버튼을 눌러보세요.")
    }

    private fun loadPopular() {
        showingFavorites = false
        val topic = RecommendationStore.topTopic(this)
        showLoading(if (topic == null) "한국 인기 영상을 불러오는 중…" else "시청 취향에 맞는 영상을 찾는 중…")
        api.popular(
            { popular ->
                if (topic == null) {
                    val fresh = RecommendationStore.unseenVideos(this, popular)
                    adapter.submit(if (fresh.isEmpty()) popular else fresh)
                    showContentState(popular.size, "한국 인기 영상")
                } else {
                    api.search(RecommendationStore.queryFor(topic),
                        { personalized ->
                            val freshPersonal = RecommendationStore.unseenVideos(this, personalized)
                            val freshPopular = RecommendationStore.unseenVideos(this, popular)
                            val merged = (freshPersonal + freshPopular).distinctBy { it.id }.take(30)
                            adapter.submit(if (merged.isEmpty()) popular else merged)
                            showContentState(merged.size, "내 취향 추천 · $topic")
                        },
                        { _ ->
                            val fresh = RecommendationStore.unseenVideos(this, popular)
                            adapter.submit(if (fresh.isEmpty()) popular else fresh)
                            showContentState(popular.size, "한국 인기 영상")
                        }
                    )
                }
            },
            { message -> showError(message) }
        )
    }

    private fun openYouTubeLogin() {
        val prefs = getSharedPreferences("browser_login", MODE_PRIVATE)
        if (prefs.getBoolean("login_guide_shown", false)) {
            openYouTubeInBrowser("https://accounts.google.com/ServiceLogin?service=youtube&continue=https%3A%2F%2Fwww.youtube.com%2F")
            return
        }
        AlertDialog.Builder(this)
            .setTitle("YouTube 계정 로그인")
            .setMessage(
                "처음 한 번만 Chrome에서 Google 계정으로 로그인해 주세요.\\n\\n" +
                "로그인한 뒤에는 동산유튜브의 '구독' 버튼을 누르면 같은 Chrome에서 구독 목록이 열립니다.\\n\\n" +
                "로그인 상태를 유지하려면 Chrome에서 로그아웃하거나 인터넷 사용 기록 및 쿠키를 삭제하지 마세요."
            )
            .setPositiveButton("Chrome에서 로그인") { _, _ ->
                prefs.edit().putBoolean("login_guide_shown", true).apply()
                openYouTubeInBrowser("https://accounts.google.com/ServiceLogin?service=youtube&continue=https%3A%2F%2Fwww.youtube.com%2F")
            }
            .setNegativeButton("나중에", null)
            .show()
    }

    private fun openYouTubeInBrowser(url: String) {
        val webIntent = Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
        }
        try {
            // Chrome을 우선 사용해 로그인 쿠키/세션이 같은 브라우저에 계속 남도록 합니다.
            webIntent.setPackage("com.android.chrome")
            startActivity(webIntent)
        } catch (_: android.content.ActivityNotFoundException) {
            try {
                // Chrome이 없는 태블릿에서는 기본 브라우저로 열되 선택창은 띄우지 않습니다.
                webIntent.setPackage(null)
                startActivity(webIntent)
            } catch (_: Exception) {
                showNotice("인터넷 브라우저를 찾을 수 없습니다. Chrome 또는 다른 브라우저를 설치해 주세요.")
            }
        } catch (_: Exception) {
            showNotice("YouTube 페이지를 열지 못했습니다. 인터넷 연결을 확인해 주세요.")
        }
    }

    private fun searchVideos(query: String) {
        showingFavorites = false
        showLoading("'$query' 영상 찾는 중…")
        api.search(
            query,
            { videos ->
                adapter.submit(videos)
                showContentState(videos.size, query)
            },
            { message -> showError(message) }
        )
    }

    private fun displaySettingsDialog() {
        val prefs = getSharedPreferences("display_settings", MODE_PRIVATE)
        val initialFont = prefs.getFloat("font_scale", 1.20f)
        val initialThumb = prefs.getFloat("thumbnail_scale", 1.20f)
        var fontScale = initialFont
        var thumbScale = initialThumb
        var highContrast = prefs.getBoolean("high_contrast", false)

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(10), dp(20), dp(8))
        }

        val fontValue = TextView(this).apply {
            textSize = 19f
            setTextColor(android.graphics.Color.BLACK)
        }
        val fontSeek = SeekBar(this).apply {
            max = 10
            minimumHeight = dp(52)
            progress = ((initialFont - 0.9f) / 0.1f).toInt().coerceIn(0, 10)
        }
        val thumbValue = TextView(this).apply {
            textSize = 19f
            setTextColor(android.graphics.Color.BLACK)
        }
        val thumbSeek = SeekBar(this).apply {
            max = 10
            minimumHeight = dp(52)
            progress = ((initialThumb - 0.8f) / 0.1f).toInt().coerceIn(0, 10)
        }
        val previewTitle = TextView(this).apply {
            text = "동산유튜브 영상 제목 미리보기"
            setTextColor(android.graphics.Color.BLACK)
            setPadding(dp(10), dp(8), dp(10), dp(8))
            setBackgroundColor(android.graphics.Color.rgb(245, 245, 245))
        }
        val previewThumbnail = TextView(this).apply {
            text = "영상 그림 영역"
            gravity = android.view.Gravity.CENTER
            textSize = 15f
            setTextColor(android.graphics.Color.WHITE)
            setBackgroundColor(android.graphics.Color.DKGRAY)
        }

        fun updateLabels() {
            fontValue.text = "글자 크기  ${((fontScale * 100).toInt())}%"
            thumbValue.text = "섬네일 크기  ${((thumbScale * 100).toInt())}%"
            previewTitle.textSize = 15f * fontScale
            previewThumbnail.layoutParams = previewThumbnail.layoutParams?.apply {
                height = dp((58f * thumbScale).toInt())
            } ?: LinearLayout.LayoutParams(-1, dp((58f * thumbScale).toInt()))
        }

        container.addView(TextView(this).apply {
            text = "아래에서 간편하게 고르거나 직접 조절하세요."
            textSize = 17f
            setTextColor(android.graphics.Color.DKGRAY)
        })

        val presetRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER
        }
        fun addPreset(label: String, font: Float, thumbnail: Float) {
            val button = Button(this).apply {
                text = label
                textSize = 14f
                minHeight = dp(48)
                setPadding(dp(3), 0, dp(3), 0)
                isAllCaps = false
                setOnClickListener {
                    fontSeek.progress = ((font - 0.9f) / 0.1f).toInt().coerceIn(0, 10)
                    thumbSeek.progress = ((thumbnail - 0.8f) / 0.1f).toInt().coerceIn(0, 10)
                }
            }
            presetRow.addView(button, LinearLayout.LayoutParams(0, dp(50), 1f).apply {
                marginEnd = dp(3)
            })
        }
        addPreset("작게", 1.0f, 1.0f)
        addPreset("보통", 1.2f, 1.2f)
        addPreset("크게", 1.5f, 1.5f)
        addPreset("아주 크게", 1.8f, 1.6f)
        container.addView(presetRow, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = dp(8)
        })

        val contrastCheck = CheckBox(this).apply {
            text = "글자와 배경을 더 선명하게 보기"
            textSize = 17f
            minHeight = dp(52)
            isChecked = highContrast
            setOnCheckedChangeListener { _, checked -> highContrast = checked }
        }
        container.addView(contrastCheck, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = dp(8)
        })

        container.addView(fontValue, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = dp(12)
        })
        container.addView(fontSeek, LinearLayout.LayoutParams(-1, -2))
        container.addView(thumbValue, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = dp(8)
        })
        container.addView(thumbSeek, LinearLayout.LayoutParams(-1, -2))
        container.addView(TextView(this).apply {
            text = "미리보기"
            textSize = 16f
            setTextColor(android.graphics.Color.DKGRAY)
        }, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = dp(8)
        })
        container.addView(previewThumbnail, LinearLayout.LayoutParams(-1, dp(70)).apply {
            topMargin = dp(4)
        })
        container.addView(previewTitle, LinearLayout.LayoutParams(-1, -2))
        container.addView(TextView(this).apply {
            text = "기본값은 글자 120%, 섬네일 120%입니다."
            textSize = 14f
            setTextColor(android.graphics.Color.GRAY)
        }, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = dp(6)
        })

        val resetRecommendations = Button(this).apply {
            text = "추천 취향 초기화"
            textSize = 16f
            minHeight = dp(48)
            setOnClickListener {
                AlertDialog.Builder(this@MainActivity)
                    .setTitle("추천 기록 초기화")
                    .setMessage("이 태블릿에 저장된 시청 취향 기록을 지울까요?")
                    .setPositiveButton("초기화") { _, _ ->
                        RecommendationStore.reset(this@MainActivity)
                        showNotice("추천 기록을 초기화했습니다. 앞으로 다시 시청하면서 취향을 학습합니다.")
                    }
                    .setNegativeButton("취소", null)
                    .show()
            }
        }
        container.addView(resetRecommendations, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = dp(8)
        })

        fontSeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                fontScale = 0.9f + progress * 0.1f
                updateLabels()
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })
        thumbSeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                thumbScale = 0.8f + progress * 0.1f
                updateLabels()
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })
        updateLabels()

        AlertDialog.Builder(this)
            .setTitle("글자·섬네일 크기 설정")
            .setView(container)
            .setNeutralButton("기본값", null)
            .setNegativeButton("취소", null)
            .setPositiveButton("적용", null)
            .create().also { dialog ->
                dialog.setOnShowListener {
                    listOf(
                        AlertDialog.BUTTON_NEUTRAL,
                        AlertDialog.BUTTON_NEGATIVE,
                        AlertDialog.BUTTON_POSITIVE
                    ).forEach { which ->
                        dialog.getButton(which).apply {
                            textSize = 16f
                            minHeight = dp(48)
                        }
                    }
                    dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                        fontSeek.progress = 3
                        thumbSeek.progress = 4
                    }
                    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                        prefs.edit()
                            .putFloat("font_scale", fontScale)
                            .putFloat("thumbnail_scale", thumbScale)
                            .putBoolean("high_contrast", highContrast)
                            .apply()
                        applyDisplaySettings(fontScale, thumbScale, highContrast)
                        dialog.dismiss()
                    }
                }
                dialog.show()
            }
    }

    private fun applyDisplaySettings(fontScale: Float, thumbnailScale: Float, highContrast: Boolean) {
        adapter.setDisplayScale(fontScale, thumbnailScale, highContrast)
        val primaryText = if (highContrast) android.graphics.Color.BLACK else android.graphics.Color.rgb(45, 45, 45)
        val secondaryText = if (highContrast) android.graphics.Color.BLACK else android.graphics.Color.DKGRAY
        val surface = if (highContrast) android.graphics.Color.WHITE else android.graphics.Color.rgb(248, 248, 248)
        findViewById<View>(R.id.appToolbar).setBackgroundColor(android.graphics.Color.WHITE)
        findViewById<View>(R.id.statusBar).setBackgroundColor(surface)
        findViewById<TextView>(R.id.appTitle).setTextColor(if (highContrast) android.graphics.Color.BLACK else android.graphics.Color.rgb(220, 0, 35))
        statusText.setTextColor(primaryText)
        findViewById<TextView>(R.id.bottomNavigation).apply {
            setTextColor(primaryText)
            setBackgroundColor(android.graphics.Color.WHITE)
        }
        val isLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val useTwoColumns = isLandscape && fontScale <= 1.1f && thumbnailScale <= 1.1f
        val desiredSpanCount = if (useTwoColumns) 2 else 1
        val currentManager = videoList.layoutManager
        if (currentManager !is GridLayoutManager || currentManager.spanCount != desiredSpanCount) {
            videoList.layoutManager = GridLayoutManager(this, desiredSpanCount)
        }
        statusText.textSize = 12f * fontScale
        retryButton.textSize = 14f * fontScale
        findViewById<TextView>(R.id.appTitle).textSize = 20f * fontScale
        findViewById<View>(R.id.appToolbar).minimumHeight = dp((56f * fontScale).toInt().coerceAtLeast(56))
        findViewById<View>(R.id.statusBar).minimumHeight = dp((42f * fontScale).toInt().coerceAtLeast(42))
        findViewById<View>(R.id.bottomNavigation).minimumHeight = dp((52f * fontScale).toInt().coerceAtLeast(52))
        findViewById<Button>(R.id.homeChip).textSize = 14f * fontScale
        findViewById<Button>(R.id.shortsChip).textSize = 14f * fontScale
        findViewById<Button>(R.id.subscriptionsChip).textSize = 14f * fontScale
        findViewById<Button>(R.id.savedChip).textSize = 14f * fontScale
        findViewById<Button>(R.id.accountChip).textSize = 14f * fontScale
        listOf(R.id.newsChip, R.id.musicChip, R.id.cookingChip, R.id.travelChip).forEach {
            findViewById<Button>(it).textSize = 14f * fontScale
        }
        findViewById<TextView>(R.id.bottomNavigation).textSize = 13f * fontScale

        val buttonHeight = dp((40f * fontScale).toInt().coerceAtLeast(40))
        listOf(R.id.homeChip, R.id.shortsChip, R.id.subscriptionsChip, R.id.savedChip, R.id.accountChip, R.id.newsChip, R.id.musicChip, R.id.cookingChip, R.id.travelChip).forEach { id ->
            findViewById<Button>(id).minimumHeight = buttonHeight
        }
        retryButton.minimumHeight = dp((44f * fontScale).toInt().coerceAtLeast(44))
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density + 0.5f).toInt()

    private fun searchDialog() {
        val prefs = getSharedPreferences("search_history", MODE_PRIVATE)
        val field = EditText(this).apply {
            hint = "검색어를 입력하세요"
            textSize = 20f
            minHeight = dp(60)
            singleLine = true
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(8), dp(18), dp(4))
        }
        container.addView(field, LinearLayout.LayoutParams(-1, -2))

        val historyHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
        }
        val historyTitle = TextView(this).apply {
            text = "최근 검색어"
            textSize = 16f
            setTextColor(android.graphics.Color.DKGRAY)
        }
        val clearHistory = TextView(this).apply {
            text = "기록 지우기"
            textSize = 14f
            setTextColor(android.graphics.Color.rgb(190, 0, 30))
            setPadding(dp(12), dp(10), dp(4), dp(10))
        }
        historyHeader.addView(historyTitle, LinearLayout.LayoutParams(0, -2, 1f))
        historyHeader.addView(clearHistory)
        container.addView(historyHeader, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = dp(8)
        })
        val historyItems = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        container.addView(historyItems, LinearLayout.LayoutParams(-1, -2))

        fun refreshHistory() {
            historyItems.removeAllViews()
            val history = prefs.getString("terms", "").orEmpty()
                .split("\\n").filter { it.isNotBlank() }.take(8)
            if (history.isEmpty()) {
                historyItems.addView(TextView(this).apply {
                    text = "아직 검색 기록이 없습니다."
                    textSize = 14f
                    setTextColor(android.graphics.Color.GRAY)
                    setPadding(0, dp(4), 0, dp(8))
                })
            } else {
                history.forEach { term ->
                    val item = Button(this).apply {
                        text = "↻  $term"
                        textSize = 15f
                        isAllCaps = false
                        gravity = android.view.Gravity.START or android.view.Gravity.CENTER_VERTICAL
                        minHeight = dp(44)
                        setOnClickListener { field.setText(term); field.setSelection(field.text.length) }
                    }
                    historyItems.addView(item, LinearLayout.LayoutParams(-1, -2))
                }
            }
        }
        refreshHistory()
        clearHistory.setOnClickListener {
            prefs.edit().remove("terms").apply()
            refreshHistory()
        }

        val dialog = AlertDialog.Builder(this)
            .setTitle("YouTube 검색")
            .setView(container)
            .setPositiveButton("검색", null)
            .setNegativeButton("취소", null)
            .create()

        dialog.setOnShowListener {
            listOf(AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEGATIVE).forEach { which ->
                dialog.getButton(which).apply {
                    textSize = 18f
                    minHeight = dp(48)
                }
            }
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val query = field.text.toString().trim()
                if (query.isEmpty()) {
                    field.error = "검색어를 입력하세요."
                    return@setOnClickListener
                }
                val old = prefs.getString("terms", "").orEmpty()
                    .split("\\n").filter { it.isNotBlank() && !it.equals(query, true) }
                prefs.edit().putString("terms", (listOf(query) + old).take(8).joinToString("\\n")).apply()
                dialog.dismiss()
                searchVideos(query)
            }
        }
        dialog.show()
        field.requestFocus()
    }

    private fun showLoading(message: String) {
        progress.visibility = View.VISIBLE
        statusText.visibility = View.VISIBLE
        statusText.text = message
        retryButton.visibility = View.GONE
    }

    private fun showContentState(count: Int, heading: String = "인기 영상") {
        progress.visibility = View.GONE
        statusText.visibility = View.VISIBLE
        statusText.text = if (count == 0) "$heading가 없습니다." else "$heading · ${count}개"
        retryButton.visibility = if (count == 0) View.VISIBLE else View.GONE
    }

    private fun showError(message: String) {
        progress.visibility = View.GONE
        statusText.visibility = View.VISIBLE
        statusText.text = message
        retryButton.visibility = View.VISIBLE
    }

    private fun showNotice(message: String) {
        val dialog = AlertDialog.Builder(this)
            .setMessage(message)
            .setPositiveButton("확인", null)
            .create()
        dialog.setOnShowListener {
            dialog.findViewById<TextView>(androidx.appcompat.R.id.message)?.textSize = 18f
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).apply {
                textSize = 18f
                minHeight = dp(48)
            }
        }
        dialog.show()
    }
}
