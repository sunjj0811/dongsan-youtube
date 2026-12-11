package kr.co.youtubelite

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Small local feed snapshot so the home screen can appear immediately on repeat launches. */
object FeedCache {
    private const val PREFS = "home_feed_cache"
    private const val ITEMS = "items"
    private const val SAVED_AT = "saved_at"
    private const val MAX_ITEMS = 60

    @Synchronized fun read(context: Context): List<Video> {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val raw = prefs.getString(ITEMS, null) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val item = array.optJSONObject(i) ?: continue
                    val id = item.optString("id")
                    val title = item.optString("title")
                    val thumbnail = item.optString("thumbnail")
                    if (id.matches(Regex("[A-Za-z0-9_-]{11}") ) && title.isNotBlank() && thumbnail.isNotBlank()) {
                        add(Video(id, title, thumbnail, item.optString("channel_id"), item.optString("channel_title")))
                    }
                }
            }.distinctBy { it.id }.take(MAX_ITEMS)
        } catch (_: Exception) { emptyList() }
    }

    @Synchronized fun write(context: Context, videos: List<Video>) {
        val array = JSONArray()
        videos.distinctBy { it.id }.take(MAX_ITEMS).forEach { video ->
            array.put(JSONObject().apply {
                put("id", video.id)
                put("title", video.title)
                put("thumbnail", video.thumbnail)
                put("channel_id", video.channelId)
                put("channel_title", video.channelTitle)
            })
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(ITEMS, array.toString())
            .putLong(SAVED_AT, System.currentTimeMillis())
            .apply()
    }
}
