package kr.co.youtubelite

data class Video(
    val id: String,
    val title: String,
    val thumbnail: String,
    val channelId: String = "",
    val channelTitle: String = ""
)
