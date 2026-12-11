package kr.co.youtubelite

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import android.widget.ImageView
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/** Bounded thumbnail loader: sampled bitmaps, small RAM cache and bounded disk cache. */
object ThumbnailLoader {
    private const val DISK_LIMIT_BYTES = 24L * 1024L * 1024L
    @Volatile private var cacheLimitKb = (Runtime.getRuntime().maxMemory() / 1024 / 24)
        .toInt().coerceIn(768, 3072)
    private val cache = object : LruCache<String, Bitmap>(cacheLimitKb) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount / 1024
    }
    // Small bounded queue prevents a fast scroll from creating an unbounded backlog.
    private val executor = ThreadPoolExecutor(
        2, 2, 30L, TimeUnit.SECONDS,
        ArrayBlockingQueue(16), ThreadPoolExecutor.DiscardOldestPolicy()
    )

    private fun key(url: String): String = MessageDigest.getInstance("MD5")
        .digest(url.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

    private fun diskFile(context: Context, url: String): File =
        File(File(context.cacheDir, "thumb_cache"), key(url) + ".img")

    private fun decodeSampled(file: File, target: ImageView): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val density = target.resources.displayMetrics.density
        val wantedWidth = (target.width.takeIf { it > 0 } ?: 320).coerceAtLeast(120)
        val wantedHeight = (target.height.takeIf { it > 0 } ?: 190).coerceAtLeast(80)
        val reqW = (wantedWidth * 1.25f).toInt()
        val reqH = (wantedHeight * 1.25f).toInt()
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= reqW && bounds.outHeight / (sample * 2) >= reqH) sample *= 2
        return BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.RGB_565
        })
    }

    @Synchronized private fun trimDisk(dir: File) {
        val files = dir.listFiles()?.filter { it.isFile } ?: return
        var total = files.sumOf { it.length() }
        if (total <= DISK_LIMIT_BYTES) return
        for (file in files.sortedBy { it.lastModified() }) {
            if (total <= DISK_LIMIT_BYTES * 3 / 4) break
            val length = file.length()
            if (file.delete()) total -= length
        }
    }

    fun trimMemory(level: Int) {
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
            cache.trimToSize((cacheLimitKb / 2).coerceAtLeast(384))
        }
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) cache.evictAll()
    }

    fun load(url: String, target: ImageView) {
        target.tag = url
        target.setImageDrawable(null)
        if (url.isBlank()) return
        cache.get(url)?.let { target.setImageBitmap(it); return }
        val context = target.context.applicationContext
        val file = diskFile(context, url)
        executor.execute {
            try {
                if (!file.exists() || file.length() == 0L) {
                    val dir = file.parentFile ?: return@execute
                    if (!dir.exists()) dir.mkdirs()
                    val temp = File(dir, file.name + ".tmp")
                    var connection: HttpURLConnection? = null
                    try {
                        connection = (URL(url).openConnection() as HttpURLConnection).apply {
                            connectTimeout = 6000
                            readTimeout = 8000
                            instanceFollowRedirects = true
                            setRequestProperty("User-Agent", "Mozilla/5.0")
                        }
                        if (connection.responseCode in 200..299) {
                            connection.inputStream.use { input -> FileOutputStream(temp).use { output -> input.copyTo(output) } }
                            if (temp.length() > 0) temp.renameTo(file) else temp.delete()
                        } else temp.delete()
                    } finally { connection?.disconnect() }
                    trimDisk(dir)
                }
                if (file.exists()) {
                    val bitmap = decodeSampled(file, target)
                    if (bitmap != null) {
                        synchronized(cache) { cache.put(url, bitmap) }
                        target.post { if (target.tag == url) target.setImageBitmap(bitmap) }
                    }
                }
            } catch (_: Exception) {
                // Keep the placeholder; an unavailable image must not interrupt scrolling.
            }
        }
    }
}
