package com.roshetareader.app.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.roshetareader.app.BuildConfig
import com.roshetareader.app.data.model.AiReadingMode

class AppPreferences(context: Context) {

    private val legacyPrefs: SharedPreferences =
        context.getSharedPreferences("rosheta_reader_prefs", Context.MODE_PRIVATE)

    private val securePrefs: SharedPreferences = runCatching {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context,
            "roushita_secure_prefs",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }.getOrElse {
        legacyPrefs
    }

    init {
        // Migrate legacy plain API key to encrypted preferences if present
        val oldKey = legacyPrefs.getString("gemini_api_key", "")?.trim().orEmpty()
        if (oldKey.isNotEmpty() && securePrefs !== legacyPrefs) {
            if (securePrefs.getString("gemini_api_key", "").isNullOrBlank()) {
                securePrefs.edit().putString("gemini_api_key", oldKey).apply()
            }
            legacyPrefs.edit().remove("gemini_api_key").apply()
        }
    }

    var disclaimerAccepted: Boolean
        get() = legacyPrefs.getBoolean("disclaimer_accepted", false)
        set(value) = legacyPrefs.edit().putBoolean("disclaimer_accepted", value).apply()

    var geminiApiKey: String
        get() {
            val saved = securePrefs.getString("gemini_api_key", "")?.trim().orEmpty()
            return saved.ifBlank { BuildConfig.DEFAULT_GEMINI_API_KEY.trim() }
        }
        set(value) = securePrefs.edit().putString("gemini_api_key", value.trim()).apply()

    val hasBuiltInApiKey: Boolean
        get() = BuildConfig.DEFAULT_GEMINI_API_KEY.trim().isNotEmpty()

    var aiReadingMode: AiReadingMode
        get() = AiReadingMode.fromId(legacyPrefs.getString("ai_reading_mode", AiReadingMode.BALANCED.id) ?: AiReadingMode.BALANCED.id)
        set(value) = legacyPrefs.edit().putString("ai_reading_mode", value.id).apply()

    var customModelId: String
        get() = legacyPrefs.getString("custom_gemini_model", "gemini-helium") ?: "gemini-helium"
        set(value) = legacyPrefs.edit().putString("custom_gemini_model", value.trim()).apply()

    var dualEnhancedVision: Boolean
        get() = legacyPrefs.getBoolean("dual_enhanced_vision", true)
        set(value) = legacyPrefs.edit().putBoolean("dual_enhanced_vision", value).apply()

    var enablePass2Verification: Boolean
        get() = legacyPrefs.getBoolean("enable_pass2_verification", true)
        set(value) = legacyPrefs.edit().putBoolean("enable_pass2_verification", value).apply()
}
