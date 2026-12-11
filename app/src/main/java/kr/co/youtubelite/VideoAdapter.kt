package kr.co.youtubelite

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

class VideoAdapter(
    private val click: (Video) -> Unit,
    private val favoriteClick: (Video) -> Unit
) : RecyclerView.Adapter<VideoAdapter.Holder>() {
    private val data = ArrayList<Video>()
    private val favoriteIds = HashSet<String>()
    private var fontScale = 1.20f
    private var thumbnailScale = 1.20f
    private var highContrast = false

    fun setDisplayScale(font: Float, thumbnail: Float, contrast: Boolean) {
        fontScale = font.coerceIn(0.9f, 1.9f)
        thumbnailScale = thumbnail.coerceIn(0.8f, 1.8f)
        highContrast = contrast
        notifyDataSetChanged()
    }

    fun setFavorites(ids: Set<String>) {
        favoriteIds.clear()
        favoriteIds.addAll(ids)
        notifyDataSetChanged()
    }

    fun submit(items: List<Video>) {
        data.clear()
        data.addAll(items)
        notifyDataSetChanged()
    }

    fun snapshot(): List<Video> = data.toList()

    class Holder(view: View) : RecyclerView.ViewHolder(view) {
        val image: ImageView = view.findViewById(R.id.thumbnail)
        val title: TextView = view.findViewById(R.id.title)
        val favorite: Button = view.findViewById(R.id.favoriteButton)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        Holder(LayoutInflater.from(parent.context).inflate(R.layout.item_video, parent, false))

    override fun getItemCount() = data.size

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val item = data[position]
        holder.title.text = item.title
        holder.title.textSize = 15f * fontScale
        holder.title.setTextColor(if (highContrast) android.graphics.Color.BLACK else android.graphics.Color.rgb(23, 23, 23))
        holder.itemView.setBackgroundColor(android.graphics.Color.WHITE)
        holder.title.maxLines = if (fontScale >= 1.6f) 6 else if (fontScale >= 1.3f) 5 else 4
        holder.title.ellipsize = null
        val pad = (12 * holder.itemView.resources.displayMetrics.density).toInt()
        holder.title.setPadding(0, pad, pad / 2, pad)
        holder.favorite.textSize = 13f * fontScale
        holder.favorite.text = if (favoriteIds.contains(item.id)) "★ 저장됨" else "☆ 저장"
        holder.favorite.contentDescription =
            if (favoriteIds.contains(item.id)) "보관함에서 삭제" else "보관함에 저장"
        val baseHeight = if (holder.itemView.resources.configuration.orientation ==
            android.content.res.Configuration.ORIENTATION_LANDSCAPE) 160 else 190
        val height = (baseHeight * thumbnailScale *
            holder.itemView.resources.displayMetrics.density).toInt()
        holder.image.layoutParams = holder.image.layoutParams.apply { this.height = height }
        ThumbnailLoader.load(item.thumbnail, holder.image)
        holder.itemView.setOnClickListener { click(item) }
        holder.favorite.setOnClickListener { favoriteClick(item) }
    }

    override fun onViewRecycled(holder: Holder) {
        holder.image.tag = null
        holder.image.setImageDrawable(null)
        super.onViewRecycled(holder)
    }
}
