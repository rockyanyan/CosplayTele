package com.cosplaytele.app.data

import com.cosplaytele.app.data.model.DownloadLink
import com.cosplaytele.app.data.model.LinkItem
import com.cosplaytele.app.data.model.PagedPosts
import com.cosplaytele.app.data.model.PostCard
import com.cosplaytele.app.data.model.PostDetail
import com.cosplaytele.app.data.net.Api
import org.json.JSONArray
import org.json.JSONObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jsoup.Jsoup
import java.net.URLEncoder

/** Repository over the public WordPress REST API of cosplaytele.com. */
object Repository {
    private const val PAGE_SIZE = 20

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private fun parsePost(json: JSONObject, embedded: JSONObject? = null): PostCard {
        val id = json.optLong("id")
        val title = json.optJSONObject("title")?.optString("rendered") ?: ""
        val slug = json.optString("slug")
        val link = json.optString("link")
        val date = json.optString("date")
        val excerpt = json.optJSONObject("excerpt")?.optString("rendered") ?: ""
        var cover = ""
        val media = embedded?.optJSONArray("wp:featuredmedia")
        if (media != null && media.length() > 0) {
            val m = media.optJSONObject(0)
            cover = m?.optString("source_url") ?: ""
            if (cover.isEmpty()) {
                val sizes = m?.optJSONObject("media_details")?.optJSONObject("sizes")
                val keys = listOf("medium_large", "large", "medium", "thumbnail")
                for (k in keys) {
                    val s = sizes?.optJSONObject(k)
                    if (s != null && s.optString("source_url").isNotEmpty()) {
                        cover = s.optString("source_url")
                        break
                    }
                }
            }
        }
        return PostCard(id, title, slug, link, date, cover, Jsoup.parse(excerpt).text().trim())
    }

    private fun parsePage(array: JSONArray, page: Int): PagedPosts {
        val items = mutableListOf<PostCard>()
        for (i in 0 until array.length()) {
            val o = array.optJSONObject(i) ?: continue
            val emb = o.optJSONObject("_embedded")
            items.add(parsePost(o, emb))
        }
        return PagedPosts(items, page, array.length() >= PAGE_SIZE)
    }

    /** Latest posts. */
    suspend fun latest(page: Int): PagedPosts {
        val path = "/wp-json/wp/v2/posts?per_page=$PAGE_SIZE&page=$page&_embed&orderby=date&order=desc"
        return parsePage(Api.jsonArray(path), page)
    }

    /**
     * Pick a random gallery for the home banner.
     * The site's REST API rejects orderby=rand, so we choose a random page from
     * X-WP-TotalPages, then a random post with a cover from that page.
     */
    suspend fun randomBanner(): PostCard? {
        val pages = withContext(Dispatchers.IO) {
            Api.totalPages("/wp-json/wp/v2/posts?per_page=$PAGE_SIZE", PAGE_SIZE)
        }
        val page = if (pages > 1) (1..pages).random() else 1
        val result = runCatching {
            parsePage(Api.jsonArray("/wp-json/wp/v2/posts?per_page=$PAGE_SIZE&page=$page&_embed"), page)
        }.getOrNull() ?: return null
        val withCover = result.items.filter { it.cover.isNotEmpty() }
        return (withCover.ifEmpty { result.items }).randomOrNull()
    }

    /** Search posts by keyword. */
    suspend fun search(query: String, page: Int): PagedPosts {
        val path = "/wp-json/wp/v2/posts?search=${enc(query.trim())}&per_page=$PAGE_SIZE&page=$page&_embed"
        return parsePage(Api.jsonArray(path), page)
    }

    /** Posts in a category. */
    suspend fun categoryPosts(id: Long, page: Int): PagedPosts {
        val path = "/wp-json/wp/v2/posts?categories=$id&per_page=$PAGE_SIZE&page=$page&_embed"
        return parsePage(Api.jsonArray(path), page)
    }

    /** Posts with a tag. */
    suspend fun tagPosts(id: Long, page: Int): PagedPosts {
        val path = "/wp-json/wp/v2/posts?tags=$id&per_page=$PAGE_SIZE&page=$page&_embed"
        return parsePage(Api.jsonArray(path), page)
    }

    /** Category list. */
    fun categories(page: Int, perPage: Int = 100): List<LinkItem> {
        val arr = Api.jsonArray("/wp-json/wp/v2/categories?per_page=$perPage&page=$page&orderby=count&order=desc")
        return parseTerms(arr)
    }

    /** Tag list. */
    fun tags(page: Int, perPage: Int = 100): List<LinkItem> {
        val arr = Api.jsonArray("/wp-json/wp/v2/tags?per_page=$perPage&page=$page&orderby=count&order=desc")
        return parseTerms(arr)
    }

    private fun parseTerms(arr: JSONArray): List<LinkItem> {
        val out = mutableListOf<LinkItem>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            out.add(LinkItem(
                id = o.optLong("id"),
                name = o.optJSONObject("name")?.optString("rendered") ?: o.optString("name"),
                slug = o.optString("slug"),
                url = o.optString("link"),
            ))
        }
        return out
    }

    /** Full post detail by id. */
    fun detail(id: Long): PostDetail {
        val json = Api.json("/wp-json/wp/v2/posts/$id?_embed")
        return parseDetail(json)
    }

    private fun parseDetail(json: JSONObject): PostDetail {
        val id = json.optLong("id")
        val title = json.optJSONObject("title")?.optString("rendered") ?: ""
        val url = json.optString("link")
        val date = json.optString("date")
        val contentHtml = json.optJSONObject("content")?.optString("rendered") ?: ""
        val excerpt = json.optJSONObject("excerpt")?.optString("rendered") ?: ""

        var cover = ""
        val media = json.optJSONObject("_embedded")?.optJSONArray("wp:featuredmedia")
        if (media != null && media.length() > 0) {
            val m = media.optJSONObject(0)
            cover = m?.optString("source_url") ?: ""
            if (cover.isEmpty()) {
                val sizes = m?.optJSONObject("media_details")?.optJSONObject("sizes")
                for (k in listOf("large", "medium_large", "medium", "thumbnail")) {
                    val s = sizes?.optJSONObject(k)
                    if (s != null && s.optString("source_url").isNotEmpty()) {
                        cover = s.optString("source_url"); break
                    }
                }
            }
        }

        val doc = Jsoup.parse(contentHtml)
        // Gallery images: prefer full-size uploads, keep order, dedupe.
        val images = LinkedHashSet<String>()
        doc.select("a[href]").forEach { a ->
            val href = a.attr("abs:href")
            if (href.contains("wp-content/uploads") && href.matches(Regex(".*\\.(webp|jpg|jpeg|png)(\\?.*)?$", RegexOption.IGNORE_CASE))) {
                images.add(href)
            }
        }
        doc.select("img[src]").forEach { img ->
            val src = img.attr("abs:src")
            if (src.contains("wp-content/uploads") && !src.contains("-150x150") && !src.contains("-300x300")) {
                images.add(src)
            }
        }
        // Fallback to cover if no gallery images found.
        if (images.isEmpty() && cover.isNotEmpty()) images.add(cover)

        // Embedded videos (third-party iframes such as cossora.stream).
        val videos = mutableListOf<com.cosplaytele.app.data.model.VideoEmbed>()
        doc.select("iframe[src]").forEach { f ->
            val src = f.attr("abs:src")
            if (src.startsWith("http")) {
                val host = runCatching { java.net.URI(src).host }.getOrDefault("")
                if (videos.none { it.url == src }) {
                    videos.add(com.cosplaytele.app.data.model.VideoEmbed(src, host))
                }
            }
        }

        // Download links from buttons / anchors whose text mentions download providers.
        val downloads = mutableListOf<DownloadLink>()
        doc.select("a[href]").forEach { a ->
            val text = a.text().trim()
            val href = a.attr("abs:href")
            if (href.startsWith("http") &&
                (text.contains("Download", true) || text.contains("Mediafire", true) ||
                 text.contains("Telegram", true) || text.contains("Gofile", true) ||
                 text.contains("Sora", true) || text.contains("Mega", true) || text.contains("Mirror", true))) {
                if (downloads.none { it.url == href }) downloads.add(DownloadLink(text.ifEmpty { "Download" }, href))
            }
        }

        // Meta lines from the blockquote (Cosplayer / Character / Photos / Password ...).
        val metaLines = mutableListOf<String>()
        doc.select("blockquote").first()?.let { bq ->
            bq.select("p").forEach { p ->
                val t = p.text().trim()
                if (t.isNotEmpty()) metaLines.add(t)
            }
        }
        if (metaLines.isEmpty()) metaLines.add(Jsoup.parse(excerpt).text().trim())

        val categories = parseTerms(json.optJSONArray("categories") ?: JSONArray())
        // category ids are ints in wp/v2 posts; need term names from _embed.
        val embeddedTerms = json.optJSONObject("_embedded")?.optJSONArray("wp:term")
        val catItems = mutableListOf<LinkItem>()
        val tagItems = mutableListOf<LinkItem>()
        if (embeddedTerms != null) {
            for (i in 0 until embeddedTerms.length()) {
                val group = embeddedTerms.optJSONArray(i) ?: continue
                for (j in 0 until group.length()) {
                    val o = group.optJSONObject(j) ?: continue
                    val item = LinkItem(
                        id = o.optLong("id"),
                        name = o.optJSONObject("name")?.optString("rendered") ?: o.optString("name"),
                        slug = o.optString("slug"),
                        url = o.optString("link"),
                    )
                    when (o.optString("taxonomy")) {
                        "category" -> catItems.add(item)
                        "post_tag" -> tagItems.add(item)
                    }
                }
            }
        }

        val authorName = json.optJSONObject("_embedded")
            ?.optJSONArray("author")?.optJSONObject(0)
            ?.optJSONObject("name")?.optString("rendered")
            ?: ""

        return PostDetail(
            id = id, title = title, url = url, date = date, cover = cover,
            contentHtml = contentHtml, excerpt = excerpt, images = images.toList(),
            videos = videos, downloads = downloads, categories = catItems, tags = tagItems,
            authorName = authorName, metaLines = metaLines,
        )
    }
}
