package io.github.barista9409.money

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.content.edit
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** アプリの設定（端末内だけ）。GitHub の鍵は暗号化して保存する */
class Settings(context: Context) {
    private val p = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    /** Money-data を読むための Fine-grained token（Contents: Read-only）。Android Keystore の鍵で暗号化して保存する */
    var token: String
        get() = p.getString("token_enc", "").orEmpty().takeIf { it.isNotEmpty() }?.let { runCatching { decrypt(it) }.getOrNull() }.orEmpty()
        set(v) = p.edit { if (v.isBlank()) remove("token_enc") else putString("token_enc", encrypt(v.trim())) }

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256).build()
        )
        return gen.generateKey()
    }

    private fun encrypt(plain: String): String {
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        val out = c.iv + c.doFinal(plain.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(out, Base64.NO_WRAP)
    }

    private fun decrypt(enc: String): String {
        val b = Base64.decode(enc, Base64.NO_WRAP)
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, b, 0, 12)) }
        return String(c.doFinal(b, 12, b.size - 12), Charsets.UTF_8)
    }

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

    /** マネーフォワードから最後に同期した日時と、その結果の説明 */
    var lastMfSync: Long
        get() = p.getLong("last_mf_sync", 0)
        set(v) = p.edit { putLong("last_mf_sync", v) }
    var lastMfResult: String
        get() = p.getString("last_mf_result", "").orEmpty()
        set(v) = p.edit { putString("last_mf_result", v) }
    /** 半日に1回、自動でマネーフォワードから同期する */
    var mfAutoSync: Boolean
        get() = p.getBoolean("mf_auto_sync", true)
        set(v) = p.edit { putBoolean("mf_auto_sync", v) }

    /** 資産配分の目標（種類 → ％）。自分で決めていなければ代表的な目安（DEFAULT_TARGETS）を使う */
    var allocationTargets: Map<String, Int>
        get() = if (!p.contains("alloc_targets")) DEFAULT_TARGETS else p.getString("alloc_targets", "").orEmpty().split(';').mapNotNull { e ->
            val k = e.substringBefore('=', ""); val v = e.substringAfter('=', "").toIntOrNull()
            if (k.isBlank() || v == null) null else k to v
        }.toMap()
        set(v) = p.edit { putString("alloc_targets", v.filterValues { it > 0 }.entries.joinToString(";") { "${it.key}=${it.value}" }) }
    /** 目標が代表的な目安のまま（自分で決めていない） */
    val allocationIsDefault: Boolean get() = !p.contains("alloc_targets")
    /** 目標を代表的な目安に戻す */
    fun resetAllocationTargets() = p.edit { remove("alloc_targets") }

    /** 全体の代わりに見るグループ（空なら全体）。選ぶと、すべてのタブがそのグループの口座だけで計算される */
    var selectedGroup: String
        get() = p.getString("selected_group", "").orEmpty()
        set(v) = p.edit { putString("selected_group", v) }

    companion object {
        private const val KEY_ALIAS = "money-token"
        /**
         * 資産配分の代表的な目安（働く世代の家計で、生活防衛資金を残しつつ長期で増やす配分）。
         * 現金25%・投資信託（分散）45%・個別株10%・年金（確定拠出など）20%
         */
        val DEFAULT_TARGETS = mapOf("預金・現金" to 25, "投資信託" to 45, "株式(現物)" to 10, "年金" to 20)
    }
}
