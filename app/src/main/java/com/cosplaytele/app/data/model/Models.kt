package com.cosplaytele.app.data.model

/** A gallery card in list views. */
data class PostCard(
    val id: Long,
    val title: String,
    val slug: String,
    val url: String,
    val date: String,
    val cover: String,
    val excerpt: String,
) {
    val displayTitle: String get() = decodeEntities(title)
    val hasVideo: Boolean get() = excerpt.contains("video", true)
}

/** A name + link entry (category, tag, author). */
data class LinkItem(
    val id: Long,
    val name: String,
    val slug: String,
    val url: String,
) {
    val displayName: String get() = decodeEntities(name)
}

/** A download link extracted from a post. */
data class DownloadLink(
    val name: String,
    val url: String,
)

/** An embedded video player URL from a post. */
data class VideoEmbed(
    val url: String,
    val provider: String,
)

/** Full gallery detail. */
data class PostDetail(
    val id: Long,
    val title: String,
    val url: String,
    val date: String,
    val cover: String,
    val contentHtml: String,
    val excerpt: String,
    val images: List<String>,
    val videos: List<VideoEmbed>,
    val downloads: List<DownloadLink>,
    val categories: List<LinkItem>,
    val tags: List<LinkItem>,
    val authorName: String,
    val metaLines: List<String>,
) {
    val displayTitle: String get() = decodeEntities(title)
}

data class PagedPosts(
    val items: List<PostCard>,
    val page: Int,
    val hasMore: Boolean,
)

/** Decode common HTML entities that appear in WP-rendered titles. */
fun decodeEntities(s: String): String = s
    .replace("&#8211;", "-")
    .replace("&#8220;", "\"")
    .replace("&#8221;", "\"")
    .replace("&#8217;", "'")
    .replace("&#038;", "&")
    .replace("&amp;", "&")
    .replace("&quot;", "\"")
    .replace("&#8216;", "'")
    .replace("&nbsp;", " ")
