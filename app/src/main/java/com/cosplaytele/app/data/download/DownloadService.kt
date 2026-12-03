package com.cosplaytele.app.data.download

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import com.cosplaytele.app.R
import com.cosplaytele.app.data.Settings
import com.cosplaytele.app.data.net.Api
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.net.URLDecoder
import java.util.concurrent.ConcurrentHashMap

/** Foreground download service: file + batch gallery downloads with HTTP Range resume. */
class DownloadService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val jobs = ConcurrentHashMap<Long, Job>()

    override fun onCreate() {
        super.onCreate()
        createChannel()
        startForeground(NOTIF_ID, buildNotification(getString(R.string.downloading_idle)))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_BATCH -> {
                val urls = intent.getStringArrayExtra(EXTRA_URLS) ?: emptyArray()
                val title = intent.getStringExtra(EXTRA_TITLE) ?: getString(R.string.app_name)
                enqueueBatch(urls.toList(), title)
            }
            ACTION_SINGLE -> {
                val url = intent.getStringExtra(EXTRA_URL) ?: return START_STICKY
                val name = intent.getStringExtra(EXTRA_NAME) ?: "file"
                enqueueOne(url, name, "")
            }
            ACTION_CANCEL -> {
                val id = intent.getLongExtra(EXTRA_ID, -1L)
                jobs.remove(id)?.cancel()
                DownloadStore.all().find { it.id == id }?.let {
                    DownloadStore.upsert(it.copy(status = DownloadTask.STATUS_FAILED, error = getString(R.string.download_cancelled)))
                }
            }
            ACTION_RETRY_ALL -> retryFailed()
        }
        return START_STICKY
    }

    /** Download a whole gallery into its own folder. */
    private fun enqueueBatch(urls: List<String>, title: String) {
        if (urls.isEmpty()) return
        val folder = sanitize(title).take(60).ifEmpty { "gallery_" + System.currentTimeMillis() }
        urls.forEach { url -> enqueueOne(url, folder, url) }
    }

    private fun enqueueOne(url: String, group: String, source: String) {
        // Derive a readable filename from the URL, keeping the extension.
        val name = derivedName(source.ifEmpty { url })
        val task = DownloadTask(url = url, fileName = name, mime = guessMime(name))
        // Persist a targetFolder hint inside fileName prefix is messy; use a parallel map via filePath once started.
        DownloadStore.upsert(task)
        val job = scope.launch { run(task, group) }
        jobs[task.id] = job
    }

    private fun run(task: DownloadTask, group: String) {
        if (Settings.onlyWifiDownload && !isWifi()) {
            DownloadStore.upsert(task.copy(status = DownloadTask.STATUS_FAILED, error = getString(R.string.download_wifi_only)))
            notifyProgress(0, 0, getString(R.string.download_wifi_only))
            jobs.remove(task.id); stopSelfIfIdle(); return
        }
        val base = saveDir()
        val dir = File(base, group)
        if (!dir.exists()) runCatching { dir.mkdirs() }
        val file = File(dir, uniqueName(task.fileName, dir))
        var done = if (file.exists()) file.length() else 0L
        var current = task.copy(filePath = file.absolutePath, status = DownloadTask.STATUS_RUNNING, doneBytes = done)
        DownloadStore.upsert(current)
        try {
            val builder = Request.Builder()
                .url(task.url)
                .header("User-Agent", Api.imageHeaders()["User-Agent"] ?: "Mozilla/5.0")
                .header("Referer", Api.imageHeaders()["Referer"] ?: (Api.BASE + "/"))
            if (done > 0) builder.header("Range", "bytes=$done-")
            Api.downloadClient().newCall(builder.build()).execute().use { resp ->
                val append = resp.code == 206 && done > 0
                if (!resp.isSuccessful && resp.code != 206) throw IllegalStateException("HTTP ${resp.code}")
                val total = if (append) done + (resp.body?.contentLength() ?: 0)
                            else (resp.body?.contentLength() ?: 0)
                val out = if (append) FileOutputStream(file, true) else FileOutputStream(file)
                out.use { o ->
                    resp.body?.byteStream()?.use { input ->
                        val buf = ByteArray(64 * 1024)
                        var n: Int
                        var last = 0L
                        while (input.read(buf).also { n = it } != -1) {
                            o.write(buf, 0, n)
                            done += n
                            if (done - last > 150_000L) {
                                last = done
                                DownloadStore.upsert(current.copy(doneBytes = done, totalBytes = total))
                                notifyProgress(done, total, task.fileName)
                            }
                        }
                    }
                }
                DownloadStore.upsert(current.copy(
                    status = DownloadTask.STATUS_DONE, doneBytes = done,
                    totalBytes = if (total > 0) total else done, error = ""
                ))
                notifyProgress(done, if (total > 0) total else done, getString(R.string.download_done) + ": " + task.fileName)
            }
        } catch (e: Exception) {
            Log.w("DownloadService", "failed ${task.url}: ${e.message}")
            DownloadStore.upsert(current.copy(status = DownloadTask.STATUS_FAILED, error = e.message ?: "error"))
            notifyProgress(0, 0, getString(R.string.download_failed) + ": " + task.fileName)
        } finally {
            jobs.remove(task.id)
            stopSelfIfIdle()
        }
    }

    private fun retryFailed() {
        DownloadStore.all().filter { it.status == DownloadTask.STATUS_FAILED }.forEach { t ->
            DownloadStore.upsert(t.copy(status = DownloadTask.STATUS_PENDING, error = ""))
            val job = scope.launch { run(t.copy(status = DownloadTask.STATUS_PENDING), "") }
            jobs[t.id] = job
        }
    }

    private fun isWifi(): Boolean {
        val cm = getSystemService(ConnectivityManager::class.java) ?: return true
        val net = cm.activeNetwork ?: return true
        val caps = cm.getNetworkCapabilities(net) ?: return true
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
               caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
    }

    private fun saveDir(): File {
        val custom = Settings.downloadPath
        return if (custom.isNotBlank()) File(custom)
               else getExternalFilesDir("Downloads") ?: File(cacheDir, "downloads")
    }

    private fun derivedName(raw: String): String {
        var v = try { URLDecoder.decode(raw, "UTF-8") } catch (e: Exception) { raw }
        v = v.substringAfterLast("/").substringBefore("?").substringBefore("#")
        v = v.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim()
        if (v.isBlank() || !v.contains(".")) v = "image_" + System.currentTimeMillis() + ".jpg"
        return v.take(120)
    }

    private fun guessMime(name: String): String = when {
        name.endsWith(".png", true) -> "image/png"
        name.endsWith(".webp", true) -> "image/webp"
        name.endsWith(".jpeg", true) || name.endsWith(".jpg", true) -> "image/jpeg"
        else -> "application/octet-stream"
    }

    private fun sanitize(s: String): String =
        s.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().take(60)

    private fun uniqueName(name: String, dir: File): String {
        val f = File(dir, name)
        if (!f.exists()) return name
        val dot = name.lastIndexOf('.')
        val base = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        var i = 1
        while (File(dir, "${base}_$i$ext").exists()) i++
        return "${base}_$i$ext"
    }

    private fun stopSelfIfIdle() { if (jobs.isEmpty()) stopSelf() }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(CHANNEL, getString(R.string.download_notification_channel), NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
        }
    }

    private fun notifyProgress(done: Long, total: Long, text: String) {
        val nm = getSystemService(NotificationManager::class.java)
        val p = if (total > 0) (done * 100 / total).toInt().coerceIn(0, 100) else 0
        nm.notify(NOTIF_ID, buildNotification(text, p, total > 0))
    }

    private fun buildNotification(text: String, progress: Int = 0, determinate: Boolean = false): android.app.Notification {
        val pi = PendingIntent.getActivity(
            this, 0, Intent(this, com.cosplaytele.app.ui.MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(text)
            .setContentIntent(pi)
            .setOngoing(true)
            .setProgress(100, progress, !determinate)
            .build()
    }

    override fun onBind(intent: Intent?): IBinder? = null
    override fun onDestroy() { super.onDestroy(); scope.cancel() }

    companion object {
        const val ACTION_BATCH = "batch"
        const val ACTION_SINGLE = "single"
        const val ACTION_CANCEL = "cancel"
        const val ACTION_RETRY_ALL = "retry_all"
        const val EXTRA_URLS = "urls"
        const val EXTRA_URL = "url"
        const val EXTRA_NAME = "name"
        const val EXTRA_TITLE = "title"
        const val EXTRA_ID = "id"
        private const val CHANNEL = "cosplaytele_downloads"
        private const val NOTIF_ID = 1001

        fun startBatch(ctx: Context, urls: List<String>, title: String) {
            if (urls.isEmpty()) return
            val i = Intent(ctx, DownloadService::class.java).apply {
                action = ACTION_BATCH
                putExtra(EXTRA_URLS, urls.toTypedArray())
                putExtra(EXTRA_TITLE, title)
            }
            start(ctx, i)
        }

        fun startSingle(ctx: Context, url: String, name: String) {
            val i = Intent(ctx, DownloadService::class.java).apply {
                action = ACTION_SINGLE
                putExtra(EXTRA_URL, url); putExtra(EXTRA_NAME, name)
            }
            start(ctx, i)
        }

        fun cancel(ctx: Context, id: Long) {
            val i = Intent(ctx, DownloadService::class.java).apply { action = ACTION_CANCEL; putExtra(EXTRA_ID, id) }
            start(ctx, i)
        }

        fun retryAll(ctx: Context) {
            val i = Intent(ctx, DownloadService::class.java).apply { action = ACTION_RETRY_ALL }
            start(ctx, i)
        }

        private fun start(ctx: Context, i: Intent) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) ctx.startForegroundService(i)
            else ctx.startService(i)
        }
    }
}
