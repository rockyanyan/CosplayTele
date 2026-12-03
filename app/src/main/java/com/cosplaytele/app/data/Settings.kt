package com.cosplaytele.app.data

import android.content.Context
import android.content.SharedPreferences

/** Global settings for CosplayTele. */
object Settings {
    private const val KEY_DOWNLOAD_PATH = "download_path"
    private const val KEY_ONLY_WIFI = "only_wifi"
    private const val KEY_SHOW_NSFW = "show_nsfw"
    private const val KEY_GRID_COLUMNS = "grid_columns"
    private const val KEY_HOST_IP = "host_ip"

    const val BASE_URL = "https://cosplaytele.com"

    private lateinit var sp: SharedPreferences

    fun init(context: Context) {
        sp = context.getSharedPreferences("cosplaytele_settings", Context.MODE_PRIVATE)
    }

    var downloadPath: String
        get() = sp.getString(KEY_DOWNLOAD_PATH, "").orEmpty()
        set(value) = sp.edit().putString(KEY_DOWNLOAD_PATH, value.trim()).apply()

    var onlyWifiDownload: Boolean
        get() = sp.getBoolean(KEY_ONLY_WIFI, false)
        set(value) = sp.edit().putBoolean(KEY_ONLY_WIFI, value).apply()

    var showNsfw: Boolean
        get() = sp.getBoolean(KEY_SHOW_NSFW, true)
        set(value) = sp.edit().putBoolean(KEY_SHOW_NSFW, value).apply()

    var gridColumns: Int
        get() = sp.getInt(KEY_GRID_COLUMNS, 2).coerceIn(1, 4)
        set(value) = sp.edit().putInt(KEY_GRID_COLUMNS, value.coerceIn(1, 4)).apply()

    /** Optional pinned IP for poisoned-DNS networks; empty = use system DNS (VPN/proxy friendly). */
    var hostIp: String
        get() = sp.getString(KEY_HOST_IP, "").orEmpty().trim()
        set(value) = sp.edit().putString(KEY_HOST_IP, value.trim()).apply()

    fun reset() {
        sp.edit()
            .putString(KEY_DOWNLOAD_PATH, "")
            .putBoolean(KEY_ONLY_WIFI, false)
            .putBoolean(KEY_SHOW_NSFW, true)
            .putInt(KEY_GRID_COLUMNS, 2)
            .putString(KEY_HOST_IP, "")
            .apply()
    }

    fun absolute(path: String): String = when {
        path.startsWith("http://") || path.startsWith("https://") -> path
        path.startsWith("//") -> "https:$path"
        path.startsWith("/") -> BASE_URL + path
        else -> "$BASE_URL/$path"
    }
}
