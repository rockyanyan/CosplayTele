package com.cosplaytele.app.data.store

import android.content.Context
import android.content.SharedPreferences
import com.cosplaytele.app.data.model.PostCard
import org.json.JSONArray
import org.json.JSONObject

/** Local favorites (the site's favorites require login). */
object FavoriteStore {
    private const val KEY = "favorites_v1"
    private lateinit var sp: SharedPreferences

    fun init(context: Context) {
        sp = context.getSharedPreferences("favorites", Context.MODE_PRIVATE)
    }

    fun all(): List<PostCard> {
        val raw = sp.getString(KEY, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.getJSONObject(i)
                PostCard(
                    id = o.optLong("id"),
                    title = o.optString("title"),
                    slug = o.optString("slug"),
                    url = o.optString("url"),
                    date = o.optString("date"),
                    cover = o.optString("cover"),
                    excerpt = o.optString("excerpt"),
                )
            }
        }.getOrDefault(emptyList())
    }

    fun contains(id: Long): Boolean = all().any { it.id == id }

    /** Returns true if now favorited. */
    fun toggle(card: PostCard): Boolean {
        val list = all()
        return if (list.any { it.id == card.id }) {
            save(list.filterNot { it.id == card.id }); false
        } else {
            save(listOf(card) + list); true
        }
    }

    fun remove(id: Long) = save(all().filterNot { it.id == id })
    fun clear() = sp.edit().remove(KEY).apply()

    private fun save(list: List<PostCard>) {
        val arr = JSONArray()
        list.forEach { c ->
            arr.put(JSONObject().apply {
                put("id", c.id); put("title", c.title); put("slug", c.slug)
                put("url", c.url); put("date", c.date); put("cover", c.cover); put("excerpt", c.excerpt)
            })
        }
        sp.edit().putString(KEY, arr.toString()).apply()
    }
}
