package kr.co.youtubelite

import android.os.Handler
import android.os.Looper
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/** YouTube 공개 채널 RSS를 이용합니다. API 키와 Google 로그인이 필요 없습니다. */
class PublicChannelFeed {
    private val executor = Executors.newFixedThreadPool(3)
    private val main = Handler(Looper.getMainLooper())

    // 공식/공개 채널 RSS. 새 영상은 채널이 공개하는 범위에서 자동 갱신됩니다.
    private val channels = listOf(
        "UC3m0s5XAQydCtbLHc8j1Uog", // KBS 한국방송
        "UCiwQRG2sCcfjKkgxMEdJGPg", // MBC 엠뚜루마뚜루
        "UCFw4M1BJYYdN1YtS8SzlDzg", // KBS 걸어서 세계속으로
        "UCAoj1O_pb7N12tFtzwGu21w", // KBS 동물의 왕국
        "UCiV4_cGVt-t-j6jMQ7RCrXw", // KBS 생로병사의 비밀
        "UCoxT1kQSLq564FwpK473w-g", // KBS 크랩
    ).distinct()

    fun popular(done: (List<Video>) -> Unit, fail: (String) -> Unit) = fetch(channels, done, fail)

    fun search(query: String, done: (List<Video>) -> Unit, fail: (String) -> Unit) {
        val words = when {
            query.contains("음악") || query.contains("트로트") -> listOf("노래", "가수", "트로트", "음악", "가요", "공연", "콘서트")
            query.contains("요리") -> listOf("요리", "레시피", "반찬", "김치", "음식", "먹방")
            query.contains("여행") -> listOf("여행", "세계", "풍경", "관광", "명소", "걸어서")
            query.contains("생활") || query.contains("건강") -> listOf("건강", "운동", "생활", "정보", "생로병사", "방법")
            query.contains("정치") || query.contains("시사") -> listOf("정치", "국회", "대통령", "정당", "선거", "여야", "정책", "시사", "토론", "정부")
            query.contains("뉴스") -> listOf("뉴스", "이슈", "시사", "속보", "오늘", "사회", "경제")
            else -> query.trim().split(Regex("\\s+")).filter { it.length >= 2 }
        }
        fetch(channels, { all ->
            val matched = all.filter { v -> words.any { v.title.contains(it, true) } }
            done(if (matched.isNotEmpty()) matched else all)
        }, fail)
    }

    private fun fetch(ids: List<String>, done: (List<Video>) -> Unit, fail: (String) -> Unit) {
        executor.execute {
            try {
                val result = LinkedHashMap<String, Video>()
                var successes = 0
                ids.forEach { id ->
                    try {
                        readFeed(id).forEach { result[it.id] = it }
                        successes++
                    } catch (_: Exception) { }
                }
                val videos = result.values.toList()
                main.post {
                    if (videos.isEmpty() || successes == 0) fail("영상 목록을 가져오지 못했습니다. 인터넷 연결을 확인한 뒤 다시 시도해 주세요.")
                    else done(videos)
                }
            } catch (e: Exception) {
                main.post { fail("영상 목록을 가져오지 못했습니다. 인터넷 연결을 확인해 주세요.") }
            }
        }
    }

    private fun readFeed(channelId: String): List<Video> {
        val connection = (URL("https://www.youtube.com/feeds/videos.xml?channel_id=$channelId").openConnection() as HttpURLConnection)
        connection.connectTimeout = 10000
        connection.readTimeout = 12000
        connection.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 8.0) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36")
        try {
            if (connection.responseCode !in 200..299) error("RSS HTTP ${connection.responseCode}")
            val parser = XmlPullParserFactory.newInstance().newPullParser()
            parser.setInput(connection.inputStream, "UTF-8")
            val videos = mutableListOf<Video>()
            var event = parser.eventType
            var id = ""; var title = ""; var thumbnail = ""
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG) {
                    when (parser.name) {
                        "entry" -> { id = ""; title = ""; thumbnail = "" }
                        "videoId" -> { parser.next(); id = parser.text.orEmpty() }
                        "title" -> { parser.next(); title = parser.text.orEmpty() }
                        "thumbnail" -> thumbnail = parser.getAttributeValue(null, "url").orEmpty()
                    }
                } else if (event == XmlPullParser.END_TAG && parser.name == "entry") {
                    // 첫 화면은 한국어 제목이 확인되는 영상만 노출합니다.
                    // 해외 영상/영어 제목이 섞이는 것을 보수적으로 차단합니다.
                    val isKoreanTitle = title.any { it in '\uAC00'..'\uD7A3' }
                    if (id.matches(Regex("[A-Za-z0-9_-]{11}") ) && isKoreanTitle) {
                        if (thumbnail.isBlank()) thumbnail = "https://i.ytimg.com/vi/$id/hqdefault.jpg"
                        videos.add(Video(id, title, thumbnail))
                    }
                }
                event = parser.next()
            }
            return videos
        } finally { connection.disconnect() }
    }
}
