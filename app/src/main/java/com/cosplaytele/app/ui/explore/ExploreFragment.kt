package com.cosplaytele.app.ui.explore

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import com.cosplaytele.app.databinding.FragmentExploreBinding
import com.cosplaytele.app.ui.list.TaggedListActivity
import com.google.android.material.chip.Chip
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.cosplaytele.app.data.Repository
import com.cosplaytele.app.data.model.LinkItem
import com.cosplaytele.app.R

/** Grid of popular categories and tags. */
class ExploreFragment : Fragment() {
    private lateinit var b: FragmentExploreBinding

    override fun onCreateView(i: LayoutInflater, c: ViewGroup?, s: Bundle?): View {
        b = FragmentExploreBinding.inflate(i, c, false)
        return b.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        b.recycler.layoutManager = GridLayoutManager(requireContext(), 1)
        b.refresh.setColorSchemeResources(R.color.brand, R.color.accent)
        b.refresh.setOnRefreshListener { load() }
        load()
    }

    private fun load() {
        lifecycleScope.launch {
            b.refresh.isRefreshing = true
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val cats = Repository.categories(1, 60)
                    val tags = Repository.tags(1, 60)
                    cats to tags
                }.getOrNull()
            }
            b.refresh.isRefreshing = false
            if (result == null) {
                Toast.makeText(requireContext(), R.string.error_network, Toast.LENGTH_SHORT).show()
                return@launch
            }
            val adapter = ExploreAdapter(result.first, result.second) { item, isCat ->
                TaggedListActivity.open(requireContext(), item.id, item.displayName, item.url)
            }
            b.recycler.adapter = adapter
        }
    }

    class ExploreAdapter(
        cats: List<LinkItem>, tags: List<LinkItem>,
        private val onClick: (LinkItem, Boolean) -> Unit,
    ) : androidx.recyclerview.widget.RecyclerView.Adapter<ExploreAdapter.VH>() {
        class VH(val view: View) : androidx.recyclerview.widget.RecyclerView.ViewHolder(view)

        private val items = mutableListOf<Pair<String, Any>>()
        init {
            if (cats.isNotEmpty()) items.add("CATEGORIES" to cats)
            if (tags.isNotEmpty()) items.add("TAGS" to tags)
        }

        override fun onCreateViewHolder(p: ViewGroup, t: Int): VH {
            val linear = android.widget.LinearLayout(p.context).apply {
                orientation = android.widget.LinearLayout.VERTICAL
                layoutParams = androidx.recyclerview.widget.RecyclerView.LayoutParams(
                    android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                    android.widget.LinearLayout.LayoutParams.WRAP_CONTENT)
            }
            return VH(linear)
        }

        override fun onBindViewHolder(h: VH, pos: Int) {
            val (header, data) = items[pos]
            val ll = h.view as android.widget.LinearLayout
            ll.removeAllViews()
            val title = android.widget.TextView(ll.context).apply {
                text = when (header) {
                    "CATEGORIES" -> ll.context.getString(R.string.explore_categories)
                    else -> ll.context.getString(R.string.explore_tags)
                }
                textSize = 15f
                setTextColor(ll.context.resources.getColor(R.color.accent))
                setPadding(8, 16, 8, 8)
            }
            ll.addView(title)
            val group = com.google.android.material.chip.ChipGroup(ll.context).apply {
                isSingleLine = false
                setPadding(8, 0, 8, 8)
            }
            @Suppress("UNCHECKED_CAST")
            val list = data as List<LinkItem>
            list.take(80).forEach { item ->
                val chip = Chip(ll.context).apply { text = item.displayName }
                chip.setOnClickListener { onClick(item, header == "CATEGORIES") }
                group.addView(chip)
            }
            ll.addView(group)
        }

        override fun getItemCount() = items.size
    }
}
