package com.cosplaytele.app.ui.list

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import com.cosplaytele.app.R
import com.cosplaytele.app.data.Repository
import com.cosplaytele.app.data.model.PagedPosts
import com.cosplaytele.app.databinding.ActivityListBinding
import com.cosplaytele.app.ui.common.BaseListFragment

/** A list filtered by a category or tag. */
class TaggedListActivity : AppCompatActivity() {
    private lateinit var b: ActivityListBinding
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityListBinding.inflate(layoutInflater)
        setContentView(b.root)
        setSupportActionBar(b.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        b.toolbar.setNavigationOnClickListener { finish() }

        val id = intent.getLongExtra(EXTRA_ID, -1)
        val title = intent.getStringExtra(EXTRA_TITLE) ?: "Gallery"
        val url = intent.getStringExtra(EXTRA_URL).orEmpty()
        supportActionBar?.title = title

        val isCategory = url.contains("/category/")
        val frag = TaggedListFragment().apply {
            arguments = Bundle().apply {
                putLong("id", id)
                putBoolean("category", isCategory)
            }
        }
        supportFragmentManager.beginTransaction().replace(R.id.container, frag).commit()
    }

    class TaggedListFragment : BaseListFragment() {
        override suspend fun fetch(page: Int): PagedPosts {
            val id = arguments?.getLong("id", -1) ?: -1
            val cat = arguments?.getBoolean("category", true) ?: true
            return if (cat) Repository.categoryPosts(id, page) else Repository.tagPosts(id, page)
        }
    }

    companion object {
        private const val EXTRA_ID = "id"
        private const val EXTRA_TITLE = "title"
        private const val EXTRA_URL = "url"
        fun open(ctx: Context, id: Long, title: String, url: String) {
            ctx.startActivity(Intent(ctx, TaggedListActivity::class.java)
                .putExtra(EXTRA_ID, id).putExtra(EXTRA_TITLE, title).putExtra(EXTRA_URL, url))
        }
    }
}
