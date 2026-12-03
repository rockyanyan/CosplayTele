package com.cosplaytele.app.data.store

import android.content.Context
import android.content.SharedPreferences
import com.cosplaytele.app.data.model.PostCard
import org.json.JSONArray
import org.json.JSONObject

/** Recently viewed galleries. */
object HistoryStore {
    private const val KEY = "history_v1"
    private const val MAX = 100
    private lateinit var sp: SharedPreferences

    fun init(context: Context) {
        sp = context.getSharedPreferences("history", Context.MODE_PRIVATE)
    }

    fun all(): List<PostCard> {
        val raw = sp.getString(KEY, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.getJSONObject(i)
                PostCard(
                    id = o.optLong("id"), title = o.optString("title"),
                    slug = o.optString("slug"), url = o.optString("url"),
                    date = o.optString("date"), cover = o.optString("cover"),
                    excerpt = o.optString("excerpt"),
                )
            }
        }.getOrDefault(emptyList())
    }

    fun add(card: PostCard) {
        save((listOf(card) + all().filterNot { it.id == card.id }).take(MAX))
    }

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
