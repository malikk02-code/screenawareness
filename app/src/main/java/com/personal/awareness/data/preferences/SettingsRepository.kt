package com.personal.awareness.data.preferences

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.personal.awareness.BuildConfig
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "awareness_settings")

data class AppSettings(
    val geminiApiKey: String = "",
    val notionToken: String = "",
    val dailySummaryDbId: String = "",
    val activityLogDbId: String = "",
    val syncHour: Int = 23,
    val syncMinute: Int = 55
) {
    val isConfigured: Boolean
        get() = geminiApiKey.isNotBlank() &&
            notionToken.isNotBlank() &&
            dailySummaryDbId.isNotBlank() &&
            activityLogDbId.isNotBlank()

    val formattedSyncTime: String
        get() = "%02d:%02d".format(syncHour, syncMinute)
}

class SettingsRepository(private val context: Context) {

    private object Keys {
        val GEMINI_API_KEY = stringPreferencesKey("gemini_api_key_enc")
        val NOTION_TOKEN = stringPreferencesKey("notion_token_enc")
        val DAILY_SUMMARY_DB_ID = stringPreferencesKey("daily_summary_db_id")
        val ACTIVITY_LOG_DB_ID = stringPreferencesKey("activity_log_db_id")
        val SYNC_HOUR = intPreferencesKey("sync_hour")
        val SYNC_MINUTE = intPreferencesKey("sync_minute")
    }

    val settingsFlow: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        val storedGemini = CryptoHelper.decrypt(prefs[Keys.GEMINI_API_KEY].orEmpty())
        val storedNotion = CryptoHelper.decrypt(prefs[Keys.NOTION_TOKEN].orEmpty())
        val storedDailyDb = prefs[Keys.DAILY_SUMMARY_DB_ID].orEmpty()
        val storedActivityDb = prefs[Keys.ACTIVITY_LOG_DB_ID].orEmpty()
        AppSettings(
            geminiApiKey = storedGemini.ifBlank { BuildConfig.DEFAULT_GEMINI_API_KEY },
            notionToken = storedNotion.ifBlank { BuildConfig.DEFAULT_NOTION_TOKEN },
            dailySummaryDbId = storedDailyDb.ifBlank { BuildConfig.DEFAULT_DAILY_SUMMARY_DB_ID },
            activityLogDbId = storedActivityDb.ifBlank { BuildConfig.DEFAULT_ACTIVITY_LOG_DB_ID },
            syncHour = prefs[Keys.SYNC_HOUR] ?: 23,
            syncMinute = prefs[Keys.SYNC_MINUTE] ?: 55
        )
    }

    suspend fun getSettings(): AppSettings = settingsFlow.first()

    suspend fun saveSettings(settings: AppSettings) {
        context.dataStore.edit { prefs ->
            prefs[Keys.GEMINI_API_KEY] = CryptoHelper.encrypt(settings.geminiApiKey.trim())
            prefs[Keys.NOTION_TOKEN] = CryptoHelper.encrypt(settings.notionToken.trim())
            prefs[Keys.DAILY_SUMMARY_DB_ID] = settings.dailySummaryDbId.trim()
            prefs[Keys.ACTIVITY_LOG_DB_ID] = settings.activityLogDbId.trim()
            prefs[Keys.SYNC_HOUR] = settings.syncHour.coerceIn(0, 23)
            prefs[Keys.SYNC_MINUTE] = settings.syncMinute.coerceIn(0, 59)
        }
    }
}

private object CryptoHelper {
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val KEY_ALIAS = "screen_awareness_secret_key"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_IV_LENGTH = 12
    private const val GCM_TAG_BITS = 128

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry
        if (existing != null) return existing.secretKey

        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    fun encrypt(plainText: String): String {
        if (plainText.isEmpty()) return ""
        return runCatching {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
            val iv = cipher.iv
            val encrypted = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
            val combined = ByteArray(iv.size + encrypted.size)
            System.arraycopy(iv, 0, combined, 0, iv.size)
            System.arraycopy(encrypted, 0, combined, iv.size, encrypted.size)
            Base64.encodeToString(combined, Base64.NO_WRAP)
        }.getOrDefault("")
    }

    fun decrypt(encoded: String): String {
        if (encoded.isEmpty()) return ""
        return runCatching {
            val combined = Base64.decode(encoded, Base64.NO_WRAP)
            if (combined.size <= GCM_IV_LENGTH) return ""
            val iv = combined.copyOfRange(0, GCM_IV_LENGTH)
            val cipherText = combined.copyOfRange(GCM_IV_LENGTH, combined.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
            String(cipher.doFinal(cipherText), Charsets.UTF_8)
        }.getOrDefault("")
    }
}
