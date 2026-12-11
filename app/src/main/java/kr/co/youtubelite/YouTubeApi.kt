package kr.co.youtubelite

import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URLEncoder
import java.net.URL
import java.util.concurrent.Executors

/**
 * Official YouTube Data API v3 client.
 * The API key must be configured by the app owner in app/build.gradle.kts.
 */
class YouTubeApi {
    private val executor = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    fun popular(done: (List<Video>) -> Unit, fail: (String) -> Unit) {
        request(
            "https://www.googleapis.com/youtube/v3/videos?part=snippet&chart=mostPopular&maxResults=20&regionCode=KR&relevanceLanguage=ko&key=${BuildConfig.YOUTUBE_API_KEY}",
            done, fail
        )
    }

    fun search(query: String, done: (List<Video>) -> Unit, fail: (String) -> Unit) {
        val q = URLEncoder.encode(query, "UTF-8")
        request(
            "https://www.googleapis.com/youtube/v3/search?part=snippet&type=video&maxResults=20&q=$q&regionCode=KR&relevanceLanguage=ko&key=${BuildConfig.YOUTUBE_API_KEY}",
            done, fail
        )
    }

    private fun request(url: String, done: (List<Video>) -> Unit, fail: (String) -> Unit) {
        if (BuildConfig.YOUTUBE_API_KEY == "PUT_YOUTUBE_DATA_API_KEY_HERE") {
            fail("YouTube Data API 키 설정이 필요합니다. 현재는 영상 목록을 불러올 수 없습니다.")
            return
        }
        executor.execute {
            var connection: HttpURLConnection? = null
            try {
                connection = (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 10000
                    readTimeout = 12000
                    requestMethod = "GET"
                }
                val code = connection.responseCode
                if (code !in 200..299) {
                    val errorBody = connection.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                    val detail = try {
                        JSONObject(errorBody).optJSONObject("error")?.optString("message").orEmpty()
                    } catch (_: Exception) { "" }
                    val friendly = when (code) {
                        400 -> "검색 요청이 올바르지 않습니다."
                        403 -> "YouTube API 사용량 한도 또는 API 키 설정을 확인해 주세요."
                        404 -> "요청한 영상을 찾을 수 없습니다."
                        429 -> "요청이 너무 많습니다. 잠시 후 다시 시도해 주세요."
                        in 500..599 -> "YouTube 서버가 일시적으로 응답하지 않습니다."
                        else -> "YouTube API 오류 ($code)"
                    }
                    error(if (detail.isBlank()) friendly else "$friendly\\n$detail")
                }
                val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                val items = JSONObject(body).optJSONArray("items")
                val result = ArrayList<Video>(20)
                if (items != null) for (i in 0 until items.length()) {
                    val item = items.getJSONObject(i)
                    val idObject = item.optJSONObject("id")
                    val videoId = idObject?.optString("videoId") ?: item.optString("id")
                    val snippet = item.optJSONObject("snippet") ?: continue
                    val thumbnails = snippet.optJSONObject("thumbnails")
                    val thumbnail = thumbnails?.optJSONObject("medium")?.optString("url")
                        ?: thumbnails?.optJSONObject("default")?.optString("url") ?: ""
                    if (videoId.isNotBlank()) result.add(Video(videoId, snippet.optString("title"), thumbnail))
                }
                main.post { done(result) }
            } catch (e: Exception) {
                main.post { fail(e.message ?: "네트워크 오류") }
            } finally {
                connection?.disconnect()
            }
        }
    }
}
