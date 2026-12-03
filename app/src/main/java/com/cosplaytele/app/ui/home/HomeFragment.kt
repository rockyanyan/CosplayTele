package com.cosplaytele.app.ui.home

import com.cosplaytele.app.R
import com.cosplaytele.app.data.Repository
import com.cosplaytele.app.data.model.PagedPosts
import androidx.lifecycle.lifecycleScope
import com.cosplaytele.app.ui.common.BaseListFragment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Newest galleries, newest first, with a random recommendation banner that
 *  changes on every pull-to-refresh. */
class HomeFragment : BaseListFragment() {
    override fun layoutRes(): Int = R.layout.fragment_home
    override suspend fun fetch(page: Int): PagedPosts = Repository.latest(page)

    override fun loadBanner() {
        // Show the first list item immediately as a placeholder.
        super.loadBanner()
        // Then replace it with a random gallery fetched in the background.
        viewLifecycleOwner.lifecycleScope.launch {
            val random = withContext(Dispatchers.IO) {
                runCatching { Repository.randomBanner() }.getOrNull()
            }
            if (isAdded && random != null) showBanner(random)
        }
    }
}
