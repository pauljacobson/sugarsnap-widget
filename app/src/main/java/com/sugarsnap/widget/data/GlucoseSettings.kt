package com.sugarsnap.widget.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

val Context.settingsDataStore by preferencesDataStore(name = "glucose_settings")

data class GlucoseSettings(
    val nightscoutUrl: String = "",
    val apiSecret: String = "",
    val accessToken: String = "",
    val lowThreshold: Int = DEFAULT_LOW,
    val highThreshold: Int = DEFAULT_HIGH,
    val urgentHighThreshold: Int = DEFAULT_URGENT_HIGH
) {
    fun validateThresholds(): String? = when {
        lowThreshold <= 0 -> "Low threshold must be greater than 0."
        lowThreshold >= highThreshold -> "Low threshold must be less than High threshold."
        highThreshold >= urgentHighThreshold -> "High threshold must be less than Urgent High threshold."
        else -> null
    }

    companion object {
        const val DEFAULT_LOW = 70
        const val DEFAULT_HIGH = 180
        const val DEFAULT_URGENT_HIGH = 250
    }
}

object SettingsStore {
    private val URL_KEY = stringPreferencesKey("nightscout_url")
    private val SECRET_KEY = stringPreferencesKey("api_secret")
    private val TOKEN_KEY = stringPreferencesKey("access_token")
    private val LOW_KEY = intPreferencesKey("low_threshold")
    private val HIGH_KEY = intPreferencesKey("high_threshold")
    private val URGENT_HIGH_KEY = intPreferencesKey("urgent_high_threshold")

    fun flow(context: Context): Flow<GlucoseSettings> = context.settingsDataStore.data.map { prefs ->
        GlucoseSettings(
            nightscoutUrl = prefs[URL_KEY].orEmpty(),
            apiSecret = SecretCipher.decrypt(prefs[SECRET_KEY].orEmpty()),
            accessToken = SecretCipher.decrypt(prefs[TOKEN_KEY].orEmpty()),
            lowThreshold = prefs[LOW_KEY] ?: GlucoseSettings.DEFAULT_LOW,
            highThreshold = prefs[HIGH_KEY] ?: GlucoseSettings.DEFAULT_HIGH,
            urgentHighThreshold = prefs[URGENT_HIGH_KEY] ?: GlucoseSettings.DEFAULT_URGENT_HIGH
        )
    }

    suspend fun get(context: Context): GlucoseSettings = flow(context).first()

    suspend fun save(context: Context, settings: GlucoseSettings) {
        // Pre-hash API secret to SHA-1 so plaintext admin secrets are never persisted at rest.
        val hashedSecret = NightscoutApi.normalizeApiSecretHeader(settings.apiSecret)
        val encryptedSecret = SecretCipher.encrypt(hashedSecret)
        val encryptedToken = SecretCipher.encrypt(settings.accessToken.trim())

        context.settingsDataStore.edit { prefs ->
            prefs[URL_KEY] = NightscoutApi.normalizeBaseUrl(settings.nightscoutUrl)
            prefs[SECRET_KEY] = encryptedSecret
            prefs[TOKEN_KEY] = encryptedToken
            prefs[LOW_KEY] = settings.lowThreshold
            prefs[HIGH_KEY] = settings.highThreshold
            prefs[URGENT_HIGH_KEY] = settings.urgentHighThreshold
        }
    }
}
