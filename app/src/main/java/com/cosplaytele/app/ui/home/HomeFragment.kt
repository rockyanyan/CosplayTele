package com.cosplaytele.app.ui.home

import com.cosplaytele.app.R
import com.cosplaytele.app.data.Repository
import com.cosplaytele.app.data.model.PagedPosts
import com.cosplaytele.app.ui.common.BaseListFragment

/** Newest galleries, newest first. Shows a Han1meViewer-style collapsing banner. */
class HomeFragment : BaseListFragment() {
    override fun layoutRes(): Int = R.layout.fragment_home
    override suspend fun fetch(page: Int): PagedPosts = Repository.latest(page)
}
