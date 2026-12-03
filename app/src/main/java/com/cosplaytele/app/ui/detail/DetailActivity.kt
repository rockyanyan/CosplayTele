package com.cosplaytele.app.ui.detail

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import coil.load
import com.cosplaytele.app.R
import com.cosplaytele.app.data.Repository
import com.cosplaytele.app.data.download.DownloadService
import com.cosplaytele.app.data.model.PostCard
import com.cosplaytele.app.data.net.Api
import com.cosplaytele.app.data.store.HistoryStore
import com.cosplaytele.app.databinding.ActivityVideoDetailBinding
import com.cosplaytele.app.databinding.ItemImageBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Gallery detail: metadata, download links, photo grid, embedded videos. */
class DetailActivity : AppCompatActivity() {
    private lateinit var b: ActivityVideoDetailBinding
    private var postId: Long = -1
    private var images: List<String> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityVideoDetailBinding.inflate(layoutInflater)
        setContentView(b.root)
        setSupportActionBar(b.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        b.toolbar.setNavigationOnClickListener { finish() }

        postId = intent.getLongExtra(EXTRA_ID, -1)
        if (postId <= 0) {
            Toast.makeText(this, "Invalid gallery", Toast.LENGTH_SHORT).show()
            finish(); return
        }

        lifecycleScope.launch {
            b.progress.visibility = View.VISIBLE
            val result = withContext(Dispatchers.IO) { runCatching { Repository.detail(postId) } }
            b.progress.visibility = View.GONE
            val detail = result.getOrNull()
            if (detail == null) {
                val reason = Api.lastError.ifEmpty { result.exceptionOrNull()?.message ?: "" }
                Toast.makeText(this@DetailActivity, getString(R.string.error_with_reason, reason), Toast.LENGTH_LONG).show()
                return@launch
            }
            b.tvTitle.text = detail.displayTitle
            b.tvMeta.text = detail.metaLines.joinToString("\n").ifEmpty { detail.date.take(10) }

            // Record this gallery in browsing history.
            withContext(Dispatchers.IO) {
                HistoryStore.add(PostCard(
                    id = detail.id, title = detail.title, slug = "",
                    url = detail.url, date = detail.date, cover = detail.cover,
                    excerpt = detail.excerpt,
                ))
            }

            // Download the whole photo gallery.
            b.btnDownloadAll.visibility = if (detail.images.isEmpty()) View.GONE else View.VISIBLE
            b.btnDownloadAll.setOnClickListener {
                val title = detail.displayTitle.ifEmpty { "gallery_${detail.id}" }
                DownloadService.startBatch(this@DetailActivity, detail.images, title)
                Toast.makeText(this@DetailActivity, getString(R.string.download_started, detail.images.size), Toast.LENGTH_SHORT).show()
            }

            // Category / tag chips
            b.chipContainer.removeAllViews()
            (detail.categories + detail.tags).take(8).forEach { t ->
                val chip = com.google.android.material.chip.Chip(this@DetailActivity)
                chip.text = t.displayName
                chip.isClickable = true
                chip.setOnClickListener {
                    com.cosplaytele.app.ui.list.TaggedListActivity.open(this@DetailActivity, t.id, t.name, t.url)
                }
                b.chipContainer.addView(chip)
            }

            // Download links
            b.downloadContainer.removeAllViews()
            detail.downloads.forEach { d ->
                val btn = com.google.android.material.button.MaterialButton(this@DetailActivity)
                btn.text = d.name
                btn.setOnClickListener { openUrl(d.url) }
                b.downloadContainer.addView(btn)
            }
            b.tvDownloadHeader.visibility = if (detail.downloads.isEmpty()) View.GONE else View.VISIBLE

            // Gallery photos
            images = detail.images
            b.galleryRecycler.layoutManager = GridLayoutManager(this@DetailActivity, 3)
            b.galleryRecycler.adapter = ImageAdapter(images) { idx ->
                ImageViewerActivity.open(this@DetailActivity, ArrayList(images), idx)
            }
            b.tvGalleryHeader.visibility = if (images.isEmpty()) View.GONE else View.VISIBLE

            // Embedded videos
            b.videoContainer.removeAllViews()
            detail.videos.forEach { v ->
                val btn = com.google.android.material.button.MaterialButton(this@DetailActivity)
                btn.text = getString(R.string.detail_videos) + ": " + v.provider
                btn.setOnClickListener { openUrl(v.url) }
                b.videoContainer.addView(btn)
            }
            b.tvVideosHeader.visibility = if (detail.videos.isEmpty()) View.GONE else View.VISIBLE
            b.videoContainer.visibility = if (detail.videos.isEmpty()) View.GONE else View.VISIBLE
        }
    }

    private fun openUrl(url: String) {
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
            .onFailure { Toast.makeText(this, R.string.open_url_failed, Toast.LENGTH_SHORT).show() }
    }

    class ImageAdapter(
        private val urls: List<String>,
        private val onClick: (Int) -> Unit,
    ) : RecyclerView.Adapter<ImageAdapter.VH>() {
        class VH(val b: ItemImageBinding) : RecyclerView.ViewHolder(b.root)
        override fun onCreateViewHolder(p: ViewGroup, t: Int): VH {
            val b = ItemImageBinding.inflate(LayoutInflater.from(p.context), p, false)
            return VH(b)
        }
        override fun onBindViewHolder(h: VH, p: Int) {
            h.b.ivImage.load(urls[p]) { crossfade(true) }
            h.b.root.setOnClickListener { onClick(p) }
        }
        override fun getItemCount() = urls.size
    }

    companion object {
        const val EXTRA_ID = "id"
        fun open(ctx: Context, id: Long) {
            ctx.startActivity(Intent(ctx, DetailActivity::class.java).putExtra(EXTRA_ID, id))
        }
    }
}
