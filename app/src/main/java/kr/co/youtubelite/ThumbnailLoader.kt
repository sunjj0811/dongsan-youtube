package kr.co.youtubelite

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import android.widget.ImageView
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * Small bounded thumbnail cache; avoids pulling in a large image-loading library.
 */
object ThumbnailLoader {
    // Keep image memory bounded for the tablet's small heap.
    @Volatile private var cacheLimitKb = (Runtime.getRuntime().maxMemory() / 1024 / 16)
        .toInt().coerceIn(1024, 6144)

    private fun updateCacheBudget(target: ImageView) {
        try {
            val manager = target.context.getSystemService(android.content.Context.ACTIVITY_SERVICE) as android.app.ActivityManager
            val memoryInfo = android.app.ActivityManager.MemoryInfo()
            manager.getMemoryInfo(memoryInfo)
            val heapBudget = (Runtime.getRuntime().maxMemory() / 1024 / 16).toInt()
            val deviceBudget = (memoryInfo.availMem / 1024 / 8).toInt()
            val nextBudget = minOf(heapBudget, deviceBudget).coerceIn(1024, 6144)
            if (nextBudget != cacheLimitKb) {
                cacheLimitKb = nextBudget
                cache.resize(cacheLimitKb)
            }
        } catch (_: Exception) {
            // Keep the conservative heap-based budget if system memory info is unavailable.
        }
    }
    private val executor = ThreadPoolExecutor(
        2, 2, 30L, TimeUnit.SECONDS,
        ArrayBlockingQueue(24),
        ThreadPoolExecutor.DiscardOldestPolicy()
    )
    private val cache = object : LruCache<String, Bitmap>(cacheLimitKb) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount / 1024
    }

    fun trimMemory(level: Int) {
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) cache.trimToSize(cacheLimitKb / 2)
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) cache.evictAll()
    }

    fun load(url: String, target: ImageView) {
        updateCacheBudget(target)
        target.tag = url
        target.setImageDrawable(null)
        if (url.isBlank()) return
        val cached = cache.get(url)
        if (cached != null) {
            target.setImageBitmap(cached)
            return
        }
        executor.execute {
            var connection: HttpURLConnection? = null
            try {
                connection = (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 7000
                    readTimeout = 9000
                }
                val bitmap = connection.inputStream.use { BitmapFactory.decodeStream(it) }
                if (bitmap != null) {
                    cache.put(url, bitmap)
                    target.post {
                        if (target.tag == url) target.setImageBitmap(bitmap)
                    }
                }
            } catch (_: Exception) {
                // Keep the neutral placeholder; a failed thumbnail must not stop scrolling.
            } finally {
                connection?.disconnect()
            }
        }
    }
}
