package kr.co.youtubelite

import android.content.Context
import org.json.JSONObject

/** Private on-device preference learning. No account or analytics upload. */
object RecommendationStore {
    private const val PREFS = "local_recommendations"
    private const val SCORES = "topic_scores"
    private const val WATCHED = "watched_video_ids"

    private val topicWords = linkedMapOf(
        "정치·시사" to listOf("정치", "국회", "대통령", "국회의원", "정당", "선거", "여야", "정책", "장관", "청문회", "의원", "탄핵", "정부", "시사", "토론"),
        "뉴스" to listOf("뉴스", "속보", "오늘", "사건", "사고", "사회", "경제", "날씨", "브리핑", "현장", "단독", "기자"),
        "음악" to listOf("노래", "가수", "트로트", "가요", "발라드", "콘서트", "뮤직", "음악", "색소폰", "7080"),
        "요리" to listOf("요리", "레시피", "반찬", "김치", "찌개", "국", "만들기", "먹방", "맛집"),
        "여행" to listOf("여행", "관광", "명소", "바다", "산책", "기차", "드라이브", "풍경", "제주"),
        "생활정보" to listOf("생활", "청소", "정리", "절약", "사용법", "방법", "수리", "텃밭", "원예", "살림"),
        "자연" to listOf("동물", "강아지", "고양이", "새", "물고기", "자연", "꽃", "식물", "산"),
        "웃음" to listOf("웃긴", "유머", "재미", "코미디", "개그", "웃음", "콩트"),
        "스포츠" to listOf("축구", "야구", "골프", "배구", "농구", "운동", "경기", "선수", "스포츠")
    )

    @Synchronized
    fun record(context: Context, videoId: String, title: String, watchedSeconds: Int, durationSeconds: Int, ended: Boolean) {
        if (watchedSeconds <= 0 && !ended) return
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val scores = try { JSONObject(prefs.getString(SCORES, "{}") ?: "{}") } catch (_: Exception) { JSONObject() }
        val topic = detectTopic(title) ?: return
        val old = scores.optInt(topic, 0)
        val added = watchedSeconds.coerceAtMost(15)
        scores.put(topic, (old + added + if (ended && durationSeconds > 0) 20 else 0).coerceAtMost(100000))
        val watched = (prefs.getStringSet(WATCHED, emptySet()) ?: emptySet()).toMutableSet()
        if (watchedSeconds >= 10 || ended) {
            watched.add(videoId)
            while (watched.size > 300) watched.remove(watched.first())
        }
        prefs.edit().putString(SCORES, scores.toString()).putStringSet(WATCHED, watched).apply()
    }

    @Synchronized
    fun topTopic(context: Context): String? {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val scores = try { JSONObject(prefs.getString(SCORES, "{}") ?: "{}") } catch (_: Exception) { JSONObject() }
        var best: String? = null
        var bestScore = 0
        val keys = scores.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val value = scores.optInt(key, 0)
            if (value > bestScore) { best = key; bestScore = value }
        }
        return best?.takeIf { bestScore >= 30 }
    }

    fun queryFor(topic: String): String = when (topic) {
        "정치·시사" -> "한국 정치 시사 국회 정책 토론"
        "뉴스" -> "한국 뉴스 오늘 주요뉴스 사회 경제"
        "음악" -> "한국 인기 음악 트로트 가요"
        "요리" -> "한국 요리 레시피"
        "여행" -> "국내 여행 명소 풍경"
        "생활정보" -> "생활에 유용한 정보"
        "자연" -> "자연 동물 식물 영상"
        "웃음" -> "한국 유머 재미있는 영상"
        "스포츠" -> "한국 스포츠 하이라이트"
        else -> topic
    }

    fun unseenVideos(context: Context, videos: List<Video>): List<Video> {
        val watched = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getStringSet(WATCHED, emptySet()) ?: emptySet()
        return videos.filterNot { watched.contains(it.id) }
    }

    fun reset(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
    }

    fun isNewsOrPolitics(title: String): Boolean =
        detectTopic(title) == "정치·시사" || detectTopic(title) == "뉴스"

    private fun detectTopic(title: String): String? {
        val normalized = title.lowercase()
        return topicWords.entries
            .map { entry -> entry.key to entry.value.count { normalized.contains(it) } }
            .filter { it.second > 0 }
            .maxByOrNull { it.second }?.first
    }
}
