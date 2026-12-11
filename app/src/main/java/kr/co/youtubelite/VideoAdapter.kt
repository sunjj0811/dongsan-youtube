package kr.co.youtubelite

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

class VideoAdapter(
    private val click: (Video) -> Unit,
    private val favoriteClick: (Video) -> Unit,
    private val subscribeClick: (Video) -> Unit = {}
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
    private sealed class Row {
        data class Main(val video: Video) : Row()
        data class Shorts(val videos: List<Video>) : Row()
    }
    private val rows = ArrayList<Row>()
    private val mainVideos = ArrayList<Video>()
    private val favoriteIds = HashSet<String>()
    private val subscribedIds = HashSet<String>()
    private var fontScale = 1.20f
    private var thumbnailScale = 1.20f
    private var highContrast = false
    private val shortsPool = RecyclerView.RecycledViewPool()

    fun setDisplayScale(font: Float, thumbnail: Float, contrast: Boolean) {
        fontScale = font.coerceIn(0.9f, 1.9f)
        thumbnailScale = thumbnail.coerceIn(0.8f, 1.8f)
        highContrast = contrast
        notifyDataSetChanged()
    }
    fun setFavorites(ids: Set<String>) { favoriteIds.clear(); favoriteIds.addAll(ids); notifyDataSetChanged() }
    fun setSubscriptions(ids: Set<String>) { subscribedIds.clear(); subscribedIds.addAll(ids); notifyDataSetChanged() }
    fun submit(items: List<Video>) { mainVideos.clear(); mainVideos.addAll(items); rebuildRows(emptyList()) }
    fun submitShortsOnly(items: List<Video>) {
        mainVideos.clear()
        rows.clear()
        val shorts = items.filter { isShortCandidate(it.title) }.distinctBy { it.id }.take(40)
        shorts.forEach { rows.add(Row.Main(it)) }
        notifyDataSetChanged()
    }
    fun submitHome(items: List<Video>) {
        mainVideos.clear(); mainVideos.addAll(items)
        // RSS does not expose a reliable Shorts flag. Only videos clearly marked as Shorts are put in this shelf.
        val shorts = items.filter { isShortCandidate(it.title) }.distinctBy { it.id }.take(10)
        rebuildRows(shorts)
    }
    private fun rebuildRows(shorts: List<Video>) {
        rows.clear()
        mainVideos.forEachIndexed { index, video ->
            rows.add(Row.Main(video))
            if (index == 5 && shorts.isNotEmpty()) rows.add(Row.Shorts(shorts))
        }
        // When there are six or fewer main videos, keep the short shelf at the end rather than hiding it.
        if (shorts.isNotEmpty() && mainVideos.size <= 6) rows.add(Row.Shorts(shorts))
        notifyDataSetChanged()
    }
    fun snapshot(): List<Video> = mainVideos.toList()
    private fun isShortCandidate(title: String): Boolean {
        val t = title.lowercase()
        return t.contains("#shorts") || t.contains("#쇼츠") || t.contains("쇼츠") || t.contains("shorts")
    }

    class MainHolder(view: View) : RecyclerView.ViewHolder(view) {
        val image: ImageView = view.findViewById(R.id.thumbnail)
        val title: TextView = view.findViewById(R.id.title)
        val favorite: Button = view.findViewById(R.id.favoriteButton)
        val subscribe: Button = view.findViewById(R.id.subscribeButton)
    }
    class ShortsHolder(view: View) : RecyclerView.ViewHolder(view) {
        val title: TextView = view.findViewById(R.id.shortsHeading)
        val list: RecyclerView = view.findViewById(R.id.shortsList)
    }
    private inner class ShortsAdapter(private val videos: List<Video>) : RecyclerView.Adapter<ShortsAdapter.Holder>() {
        inner class Holder(view: View) : RecyclerView.ViewHolder(view) {
            val image: ImageView = view.findViewById(R.id.shortThumbnail)
            val title: TextView = view.findViewById(R.id.shortTitle)
        }
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = Holder(LayoutInflater.from(parent.context).inflate(R.layout.item_short_video, parent, false))
        override fun getItemCount() = videos.size
        override fun onBindViewHolder(holder: Holder, position: Int) {
            val video = videos[position]
            holder.title.text = video.title
            holder.title.textSize = 13f * fontScale
            holder.image.layoutParams = holder.image.layoutParams.apply { height = (118 * thumbnailScale * holder.itemView.resources.displayMetrics.density).toInt() }
            ThumbnailLoader.load(video.thumbnail, holder.image)
            holder.itemView.setOnClickListener { click(video) }
        }
        override fun onViewRecycled(holder: Holder) { holder.image.tag = null; holder.image.setImageDrawable(null); super.onViewRecycled(holder) }
    }

    override fun getItemViewType(position: Int) = if (rows[position] is Row.Shorts) 1 else 0
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder =
        if (viewType == 1) ShortsHolder(LayoutInflater.from(parent.context).inflate(R.layout.item_shorts_row, parent, false))
        else MainHolder(LayoutInflater.from(parent.context).inflate(R.layout.item_video, parent, false))
    override fun getItemCount() = rows.size
    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val row = rows[position]) {
            is Row.Main -> (holder as MainHolder).let { h ->
                val item = row.video
                h.title.text = item.title
                h.title.textSize = 15f * fontScale
                h.title.setTextColor(if (highContrast) android.graphics.Color.BLACK else android.graphics.Color.rgb(23, 23, 23))
                h.itemView.setBackgroundColor(android.graphics.Color.WHITE)
                h.title.maxLines = if (fontScale >= 1.6f) 6 else if (fontScale >= 1.3f) 5 else 4
                h.title.ellipsize = null
                val pad = (12 * h.itemView.resources.displayMetrics.density).toInt()
                h.title.setPadding(0, pad, pad / 2, pad)
                h.favorite.textSize = 13f * fontScale
                h.favorite.text = if (favoriteIds.contains(item.id)) "★ 저장됨" else "☆ 저장"
                h.favorite.contentDescription = if (favoriteIds.contains(item.id)) "보관함에서 삭제" else "보관함에 저장"
                val baseHeight = if (h.itemView.resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE) 160 else 190
                h.image.layoutParams = h.image.layoutParams.apply { height = (baseHeight * thumbnailScale * h.itemView.resources.displayMetrics.density).toInt() }
                ThumbnailLoader.load(item.thumbnail, h.image)
                h.itemView.setOnClickListener { click(item) }
                h.favorite.setOnClickListener { favoriteClick(item) }
                h.subscribe.text = when {
                    item.channelId.isBlank() -> "채널 없음"
                    subscribedIds.contains(item.channelId) -> "구독중"
                    else -> "구독"
                }
                h.subscribe.isEnabled = item.channelId.isNotBlank()
                h.subscribe.textSize = 13f * fontScale
                h.subscribe.setOnClickListener { subscribeClick(item) }
            }
            is Row.Shorts -> (holder as ShortsHolder).let { h ->
                h.title.text = "짧은 영상 · 제목에 쇼츠 표시가 있는 영상"
                h.title.textSize = 18f * fontScale
                if (h.list.layoutManager == null) {
                    h.list.layoutManager = LinearLayoutManager(h.itemView.context, RecyclerView.HORIZONTAL, false)
                }
                h.list.setRecycledViewPool(shortsPool)
                h.list.setHasFixedSize(true)
                h.list.adapter = ShortsAdapter(row.videos)
            }
        }
    }
    override fun onViewRecycled(holder: RecyclerView.ViewHolder) {
        if (holder is MainHolder) { holder.image.tag = null; holder.image.setImageDrawable(null) }
        super.onViewRecycled(holder)
    }
}
