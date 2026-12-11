package kr.co.youtubelite

import android.os.Handler
import android.os.Looper
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * 공개 YouTube 채널 RSS를 읽습니다.
 * XML 네임스페이스(yt:, media:)가 붙은 태그도 로컬 이름으로 처리합니다.
 */
class PublicChannelFeed {
    private val executor = Executors.newFixedThreadPool(3)
    private val main = Handler(Looper.getMainLooper())

    private val channels = listOf(
        "UC3m0s5XAQydCtbLHc8j1Uog", // KBS 한국방송
        "UCiwQRG2sCcfjKkgxMEdJGPg", // MBC
        "UCFw4M1BJYYdN1YtS8SzlDzg", // KBS 교양
        "UCAoj1O_pb7N12tFtzwGu21w", // KBS 동물
        "UCiV4_cGVt-t-j6jMQ7RCrXw", // KBS 건강
        "UCoxT1kQSLq564FwpK473w-g"  // KBS 크랩
    ).distinct()

    private fun channelTitle(id: String): String = when (id) {
        "UC3m0s5XAQydCtbLHc8j1Uog" -> "KBS 한국방송"
        "UCiwQRG2sCcfjKkgxMEdJGPg" -> "MBC"
        "UCFw4M1BJYYdN1YtS8SzlDzg" -> "KBS 교양"
        "UCAoj1O_pb7N12tFtzwGu21w" -> "KBS 동물"
        "UCiV4_cGVt-t-j6jMQ7RCrXw" -> "KBS 건강"
        "UCoxT1kQSLq564FwpK473w-g" -> "KBS 크랩"
        else -> "구독 채널"
    }

    fun popular(done: (List<Video>) -> Unit, fail: (String) -> Unit) {
        fetch(channels, done, fail)
    }


    fun subscribed(channelIds: List<String>, done: (List<Video>) -> Unit, fail: (String) -> Unit) {
        val valid = channelIds.filter { it.matches(Regex("UC[A-Za-z0-9_-]{20,}")) }.distinct()
        if (valid.isEmpty()) {
            done(emptyList())
            return
        }
        fetch(valid, done, fail)
    }

    fun search(query: String, done: (List<Video>) -> Unit, fail: (String) -> Unit) {
        val words = when {
            query.contains("음악") || query.contains("트로트") ->
                listOf("노래", "가수", "트로트", "음악", "가요", "공연", "콘서트")
            query.contains("요리") ->
                listOf("요리", "레시피", "반찬", "김치", "음식", "먹방")
            query.contains("여행") ->
                listOf("여행", "세계", "풍경", "관광", "명소", "걸어서")
            query.contains("생활") || query.contains("건강") ->
                listOf("건강", "운동", "생활", "정보", "생로병사", "방법")
            query.contains("정치") || query.contains("시사") ->
                listOf("정치", "국회", "대통령", "정당", "선거", "여야", "정책", "시사", "토론", "정부")
            query.contains("뉴스") ->
                listOf("뉴스", "이슈", "시사", "속보", "오늘", "사회", "경제")
            else -> query.trim().split(Regex("\\s+")).filter { it.length >= 2 }
        }
        fetch(channels, { all ->
            val matched = all.filter { video -> words.any { video.title.contains(it, true) } }
            done(matched.ifEmpty { all })
        }, fail)
    }

    private fun fetch(ids: List<String>, done: (List<Video>) -> Unit, fail: (String) -> Unit) {
        executor.execute {
            val results = java.util.Collections.synchronizedList(mutableListOf<Video>())
            val errors = java.util.Collections.synchronizedList(mutableListOf<String>())
            val workers = Executors.newFixedThreadPool(3)
            try {
                val tasks = ids.map { id ->
                    workers.submit {
                        try {
                            results.addAll(readFeed(id))
                        } catch (e: Exception) {
                            errors.add("${id.take(8)}: ${e.javaClass.simpleName}")
                        }
                    }
                }
                tasks.forEach { it.get(18, TimeUnit.SECONDS) }
                workers.shutdownNow()

                val videos = results.distinctBy { it.id }
                main.post {
                    if (videos.isNotEmpty()) {
                        done(videos)
                    } else {
                        val detail = errors.firstOrNull() ?: "RSS 응답에 표시 가능한 영상이 없습니다."
                        fail("영상 목록을 가져오지 못했습니다. ($detail) 인터넷 연결을 확인하거나 잠시 후 다시 시도해 주세요.")
                    }
                }
            } catch (e: Exception) {
                workers.shutdownNow()
                main.post {
                    fail("영상 목록 요청이 시간 초과되었거나 실패했습니다. 인터넷 연결을 확인한 뒤 다시 시도해 주세요.")
                }
            }
        }
    }

    private fun readFeed(channelId: String): List<Video> {
        val url = URL("https://www.youtube.com/feeds/videos.xml?channel_id=$channelId")
        val connection = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 8000
            readTimeout = 10000
            useCaches = true
            setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 8.0) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36")
            setRequestProperty("Accept", "application/atom+xml, application/xml, text/xml, */*")
        }

        try {
            val code = connection.responseCode
            if (code !in 200..299) throw IllegalStateException("HTTP $code")

            val factory = XmlPullParserFactory.newInstance().apply {
                isNamespaceAware = true
            }
            val parser = factory.newPullParser()
            connection.inputStream.use { input ->
                parser.setInput(input, "UTF-8")
                val videos = mutableListOf<Video>()
                var inEntry = false
                var id = ""
                var title = ""
                var thumbnail = ""

                // XmlPullParser 구현에 따라 name에 prefix가 포함될 수 있어
                // 항상 prefix를 제거하고 소문자로 비교합니다.
                fun localTagName(): String =
                    parser.name.orEmpty().substringAfter(':').lowercase()

                fun attributeByLocalName(wanted: String): String {
                    for (i in 0 until parser.attributeCount) {
                        val attrName = parser.getAttributeName(i).orEmpty()
                            .substringAfter(':').lowercase()
                        if (attrName == wanted.lowercase()) {
                            return parser.getAttributeValue(i).orEmpty()
                        }
                    }
                    return ""
                }

                var event = parser.eventType
                while (event != XmlPullParser.END_DOCUMENT) {
                    if (event == XmlPullParser.START_TAG) {
                        when (localTagName()) {
                            "entry" -> {
                                inEntry = true
                                id = ""
                                title = ""
                                thumbnail = ""
                            }
                            "videoid" -> if (inEntry) id = parser.nextText().orEmpty().trim()
                            "title" -> if (inEntry) title = parser.nextText().orEmpty().trim()
                            "thumbnail" -> if (inEntry) {
                                thumbnail = attributeByLocalName("url")
                            }
                        }
                    } else if (event == XmlPullParser.END_TAG && localTagName() == "entry") {
                        val isKoreanTitle = title.any { it in '\uAC00'..'\uD7A3' }
                        if (id.matches(Regex("[A-Za-z0-9_-]{11}")) && isKoreanTitle) {
                            if (thumbnail.isBlank()) thumbnail = "https://i.ytimg.com/vi/$id/hqdefault.jpg"
                            videos.add(Video(id, title, thumbnail, channelId, channelTitle(channelId)))
                        }
                        inEntry = false
                    }
                    event = parser.next()
                }
                return videos
            }
        } finally {
            connection.disconnect()
        }
    }
}
