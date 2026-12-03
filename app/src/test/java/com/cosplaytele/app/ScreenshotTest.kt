package com.cosplaytele.app

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.drawable.BitmapDrawable
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ApplicationProvider
import com.cosplaytele.app.data.Settings
import com.cosplaytele.app.data.download.DownloadStore
import com.cosplaytele.app.data.download.DownloadTask
import com.cosplaytele.app.data.model.LinkItem
import com.cosplaytele.app.data.model.PostCard
import com.cosplaytele.app.data.store.FavoriteStore
import com.cosplaytele.app.data.store.HistoryStore
import com.cosplaytele.app.ui.MainActivity
import com.cosplaytele.app.ui.explore.ExploreFragment
import com.cosplaytele.app.ui.home.HomeFragment
import com.cosplaytele.app.ui.settings.SettingsActivity
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/**
 * 用 Robolectric 的原生图形模式把真实布局渲染成 PNG，用于 README 截图。
 *
 * 启动真正的 Activity / Fragment，跑真实的 View 测量-布局-绘制，
 * 只把封面换成一张本地生成的柔和色块图（联网环境在 CI 上不可靠），
 * 保证截图稳定、可复现，且不涉及站点真实图片。
 *
 * 运行：gradle :app:testDebugUnitTest --tests "com.cosplaytele.app.ScreenshotTest"
 * 产物：E:\cos\CosplayTele\docs\screenshots\*.png
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h780dp-xxhdpi")
class ScreenshotTest {

    private val outDir = File("E:/rule34/_work/ctshots/out")

    /** 假图集数据：让首页 / 发现页有内容可显示，完全本地、稳定可复现。 */
    private val demoPosts: List<PostCard> = listOf(
        "Sakura Miko - Cherry Blossom Set",
        "Hoshino Ai - Idol Stage",
        "Zero Two - Code 002 Collection",
        "Kato Megumi - Cat Cafe",
        "Yuzu & Kotori - Winter Date",
        "Asuna - Knights of Blood",
        "Rem - Re:Zero Special",
        "Miku Nakano - The Quints",
    ).mapIndexed { idx, title ->
        PostCard(
            id = (idx + 1).toLong(), title = title, slug = "", url = "",
            date = "2026-11-${(28 - idx).toString().padStart(2, '0')}T10:00:00",
            cover = "", excerpt = "",
        )
    }

    @Before
    fun setUp() {
        Settings.init(ApplicationProvider.getApplicationContext())
        DownloadStore.init(ApplicationProvider.getApplicationContext())
        outDir.mkdirs()
    }

    /** 通过反射把假数据塞进当前 HomeFragment 的 ListAdapter，绕过网络。 */
    private fun injectDemoPosts(activity: MainActivity) {
        val frag = activity.supportFragmentManager.fragments.firstOrNull { it is HomeFragment } ?: return
        val adapterField = com.cosplaytele.app.ui.common.BaseListFragment::class.java
            .getDeclaredField("adapter").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        val adapter = adapterField.get(frag) as? androidx.recyclerview.widget.ListAdapter<PostCard, *> ?: return
        adapter.submitList(demoPosts)
        // 同时填横幅标题，避免空白
        val bannerField = com.cosplaytele.app.ui.common.BaseListFragment::class.java
            .getDeclaredField("bannerTitle").apply { isAccessible = true }
        (bannerField.get(frag) as? TextView)?.text = demoPosts.first().displayTitle
    }

    /** 生成一张柔和的封面图（不联网、不依赖站点内容）。 */
    private fun coverBitmap(seed: Int, w: Int = 480, h: Int = 360): Bitmap {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val hues = intArrayOf(
            0xFF2B3A67.toInt(), 0xFF6B3F6B.toInt(), 0xFF2E5A57.toInt(),
            0xFF7A4B2B.toInt(), 0xFF3D4A7A.toInt(), 0xFF5A2E4A.toInt(),
        )
        val base = hues[seed % hues.size]
        c.drawColor(base)
        // 几块半透明色斑，模拟封面构图
        val blobs = arrayOf(
            0x66FFFFFF to (w * 0.3f to h * 0.35f),
            0x44FFB0C0 to (w * 0.72f to h * 0.55f),
            0x3380C0FF to (w * 0.5f to h * 0.8f),
        )
        blobs.forEachIndexed { i, (color, pos) ->
            val paint = android.graphics.Paint().apply {
                this.color = color
                isAntiAlias = true
            }
            c.drawCircle(pos.first, pos.second, (60 + (seed + i) * 9).toFloat(), paint)
        }
        return bmp
    }

    /** 把封面 ImageView 填上本地生成的柔和色块，让截图看起来是完整加载后的状态。 */
    private fun fillImages(root: View) {
        val ids = setOf(
            R.id.ivCover, R.id.ivImage, R.id.nav_avatar, R.id.iv_banner_cover,
        )
        var i = 0
        fun walk(v: View) {
            if (v is ImageView && v.visibility == View.VISIBLE && v.width > 8 && v.height > 8 && ids.contains(v.id)) {
                v.setImageDrawable(BitmapDrawable(v.resources, coverBitmap(i++)))
            }
            if (v is ViewGroup) for (k in 0 until v.childCount) walk(v.getChildAt(k))
        }
        walk(root)
    }

    private fun idle(times: Int = 10, sleepMs: Long = 80) {
        repeat(times) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(sleepMs)
        }
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun layoutPass(root: View, w: Int = 1080, h: Int = 2340) {
        root.measure(
            View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY),
        )
        root.layout(0, 0, w, h)
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun shoot(activity: Activity, name: String) {
        val root = activity.window.decorView
        layoutPass(root)
        fillImages(root)
        layoutPass(root)
        val bmp = Bitmap.createBitmap(1080, 2340, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bmp))
        val file = File(outDir, "$name.png")
        FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        println("SHOT $name -> ${file.absolutePath} ${file.length()} bytes")
    }

    private fun chooseTab(activity: MainActivity, itemId: Int) {
        val item = activity.findViewById<com.google.android.material.navigation.NavigationView>(R.id.nav_view)
            .menu.findItem(itemId) ?: return
        activity.onNavigationItemSelected(item)
        idle(6)
    }

    @Test
    fun home() {
        val a = Robolectric.buildActivity(MainActivity::class.java)
            .setup().start().resume().visible().get()
        idle(6)
        injectDemoPosts(a)
        idle(6)
        shoot(a, "01_home")
    }

    @Test
    fun drawer() {
        val a = Robolectric.buildActivity(MainActivity::class.java)
            .setup().start().resume().visible().get()
        idle(6)
        val dl = a.findViewById<androidx.drawerlayout.widget.DrawerLayout>(R.id.drawer_layout)
        dl.openDrawer(androidx.core.view.GravityCompat.START, false)
        idle(6)
        shoot(a, "02_drawer")
    }

    private fun injectExploreContent(activity: MainActivity) {
        val frag = activity.supportFragmentManager.fragments.firstOrNull { it is ExploreFragment } ?: return
        val bField = ExploreFragment::class.java.getDeclaredField("b").apply { isAccessible = true }
        val binding = bField.get(frag) as com.cosplaytele.app.databinding.FragmentExploreBinding
        val cats = listOf("Cosplay", "Idol", "Anime", "Game", "Original", "R-18", "School", "Fantasy")
            .mapIndexed { i, n -> LinkItem(i.toLong(), n, n, "") }
        val tags = listOf("sakura_miko", "hoshino_ai", "zero_two", "miku_nakano", "asuna", "rem", "megumi", "yuzu", "kotori", "idol", "bikini", "cosplay")
            .mapIndexed { i, n -> LinkItem((i + 100).toLong(), n, n, "") }
        binding.recycler.adapter = ExploreFragment.ExploreAdapter(cats, tags) { _, _ -> }
        idle(4)
    }

    @Test
    fun explore() {
        val a = Robolectric.buildActivity(MainActivity::class.java)
            .setup().start().resume().visible().get()
        idle(6)
        chooseTab(a, R.id.nav_explore)
        injectExploreContent(a)
        shoot(a, "03_explore")
    }

    @Test
    fun saved() {
        FavoriteStore.init(ApplicationProvider.getApplicationContext())
        demoPosts.take(4).forEach { FavoriteStore.toggle(it) }
        val a = Robolectric.buildActivity(MainActivity::class.java)
            .setup().start().resume().visible().get()
        idle(6)
        chooseTab(a, R.id.nav_saved)
        shoot(a, "06_saved")
    }

    @Test
    fun history() {
        HistoryStore.init(ApplicationProvider.getApplicationContext())
        demoPosts.take(5).forEach { HistoryStore.add(it) }
        val a = Robolectric.buildActivity(MainActivity::class.java)
            .setup().start().resume().visible().get()
        idle(6)
        chooseTab(a, R.id.nav_history)
        shoot(a, "07_history")
    }

    @Test
    fun downloads() {
        val demo = listOf(
            DownloadTask(
                id = 1L, url = "https://cosplaytele.com/a.zip", fileName = "sakura_miko_set.zip",
                filePath = "/storage/emulated/0/Download/CosplayTele/sakura_miko_set.zip",
                totalBytes = 734_003_200L, doneBytes = 734_003_200L,
                status = DownloadTask.STATUS_DONE, mime = "application/zip",
            ),
            DownloadTask(
                id = 2L, url = "https://cosplaytele.com/b.zip", fileName = "hoshino_ai_set.zip",
                filePath = "/storage/emulated/0/Download/CosplayTele/hoshino_ai_set.zip",
                totalBytes = 1_288_490_188L, doneBytes = 611_240_000L,
                status = DownloadTask.STATUS_RUNNING, mime = "application/zip",
            ),
            DownloadTask(
                id = 3L, url = "https://cosplaytele.com/c.zip", fileName = "zero_two_set.zip",
                filePath = "/storage/emulated/0/Download/CosplayTele/zero_two_set.zip",
                totalBytes = 251_658_240L, doneBytes = 88_080_384L,
                status = DownloadTask.STATUS_FAILED, mime = "application/zip",
                error = "Network timeout",
            ),
        )
        demo.forEach { DownloadStore.upsert(it) }
        val a = Robolectric.buildActivity(MainActivity::class.java)
            .setup().start().resume().visible().get()
        idle(6)
        chooseTab(a, R.id.nav_downloads)
        shoot(a, "08_downloads")
    }

    @Test
    fun settings() {
        val a = Robolectric.buildActivity(SettingsActivity::class.java).setup().get()
        idle(8)
        shoot(a, "09_settings")
    }
}
