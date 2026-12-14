package io.github.barista9409.money

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/** アプリの設定（端末内だけ）。GitHub の鍵は暗号化して保存する */
class Settings(context: Context) {
    private val p = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private val secret: SharedPreferences? = runCatching {
        val key = MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
        EncryptedSharedPreferences.create(
            context, "secret", key,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }.getOrNull()

    /** Money-data を読むための Fine-grained token（Contents: Read-only） */
    var token: String
        get() = secret?.getString("token", "").orEmpty()
        set(v) { secret?.edit { putString("token", v.trim()) } }

    /** データのリポジトリ（owner/name） */
    var dataRepo: String
        get() = p.getString("data_repo", BuildConfig.DEFAULT_DATA_REPO).orEmpty().ifBlank { BuildConfig.DEFAULT_DATA_REPO }
        set(v) = p.edit { putString("data_repo", v.trim()) }

    var lastSync: Long
        get() = p.getLong("last_sync", 0)
        set(v) = p.edit { putLong("last_sync", v) }

    var autoUpdateCheck: Boolean
        get() = p.getBoolean("auto_update", true)
        set(v) = p.edit { putBoolean("auto_update", v) }
    var updateWifiOnly: Boolean
        get() = p.getBoolean("update_wifi_only", false)
        set(v) = p.edit { putBoolean("update_wifi_only", v) }
    var lastUpdateCheck: Long
        get() = p.getLong("last_update_check", 0)
        set(v) = p.edit { putLong("last_update_check", v) }
    /** 見つかった新しい版（update.json の中身）。なければ空 */
    var availableUpdateJson: String
        get() = p.getString("available_update", "").orEmpty()
        set(v) = p.edit { putString("available_update", v) }

    /** 画面のスクリーンショットを禁止する */
    var blockScreenshots: Boolean
        get() = p.getBoolean("block_screenshots", false)
        set(v) = p.edit { putBoolean("block_screenshots", v) }
}
