package com.cosplaytele.app.ui.settings

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.cosplaytele.app.BuildConfig
import com.cosplaytele.app.R
import com.cosplaytele.app.data.Repository
import com.cosplaytele.app.data.Settings
import com.cosplaytele.app.data.net.Api
import com.cosplaytele.app.databinding.ActivitySettingsBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Simple settings screen. */
class SettingsActivity : AppCompatActivity() {
    private lateinit var b: ActivitySettingsBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(b.root)
        setSupportActionBar(b.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        b.toolbar.setNavigationOnClickListener { finish() }

        b.tvVersion.text = getString(R.string.settings_version, BuildConfig.VERSION_NAME)
        b.tvSite.text = getString(R.string.settings_site, Settings.BASE_URL)
        b.tvSaveDir.text = Settings.downloadPath.ifEmpty { getString(R.string.settings_path_default) }
        b.swWifi.isChecked = Settings.onlyWifiDownload
        b.etHostIp.setText(Settings.hostIp)

        b.btnPath.setOnClickListener {
            MaterialAlertDialogBuilder(this)
                .setTitle(R.string.settings_download_path)
                .setMessage(R.string.settings_path_hint)
                .setPositiveButton(android.R.string.ok, null)
                .show()
        }
        b.btnGithub.setOnClickListener { openUrl(GITHUB_URL) }
        b.btnTest.setOnClickListener { testConnection() }
        b.btnReset.setOnClickListener {
            Settings.reset()
            b.swWifi.isChecked = false
            b.etHostIp.setText("")
            Toast.makeText(this, R.string.saved, Toast.LENGTH_SHORT).show()
        }
        b.btnSave.setOnClickListener {
            Settings.onlyWifiDownload = b.swWifi.isChecked
            Settings.hostIp = b.etHostIp.text?.toString().orEmpty()
            Api.invalidate()
            Toast.makeText(this, R.string.saved, Toast.LENGTH_SHORT).show()
            finish()
        }
        b.swWifi.setOnCheckedChangeListener { _, v -> Settings.onlyWifiDownload = v }
    }

    /** Try fetching the first page and report the real reason on failure. */
    private fun testConnection() {
        Settings.hostIp = b.etHostIp.text?.toString().orEmpty()
        Api.invalidate()
        b.btnTest.isEnabled = false
        b.btnTest.text = getString(R.string.loading)
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { Repository.latest(1) }
            }
            b.btnTest.isEnabled = true
            b.btnTest.text = getString(R.string.settings_test_network)
            result.onSuccess { page ->
                Toast.makeText(this@SettingsActivity, getString(R.string.network_ok, page.items.size), Toast.LENGTH_LONG).show()
            }.onFailure {
                Toast.makeText(this@SettingsActivity, getString(R.string.error_with_reason, Api.lastError.ifEmpty { it.message ?: "" }), Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun openUrl(url: String) {
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
            .onFailure { Toast.makeText(this, R.string.open_url_failed, Toast.LENGTH_SHORT).show() }
    }

    companion object {
        const val GITHUB_URL = "https://github.com/rockyanyan/CosplayTele"
    }
}
