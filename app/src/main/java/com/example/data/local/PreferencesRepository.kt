package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.util.AppLanguage
import com.example.util.AppLocaleHelper
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.gpsPreferencesDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "gps_precision_preferences"
)

data class MeasurementPreferences(
    val samplingIntervalMs: Long = 1000L,
    val targetThresholdMeters: Float = 10f,
    val isDarkTheme: Boolean = true,
    val rawGpsOnly: Boolean = true,
    val keepScreenOn: Boolean = true,
    val appLanguage: AppLanguage = AppLanguage.SYSTEM
)

class PreferencesRepository(private val context: Context) {

    private object Keys {
        val SAMPLING_INTERVAL_MS = longPreferencesKey("sampling_interval_ms")
        val TARGET_THRESHOLD_METERS = floatPreferencesKey("target_threshold_meters")
        val IS_DARK_THEME = booleanPreferencesKey("is_dark_theme")
        val RAW_GPS_ONLY = booleanPreferencesKey("raw_gps_only")
        val KEEP_SCREEN_ON = booleanPreferencesKey("keep_screen_on")
        val APP_LANGUAGE = stringPreferencesKey("app_language")
    }

    val preferencesFlow: Flow<MeasurementPreferences> = context.gpsPreferencesDataStore.data.map { prefs ->
        MeasurementPreferences(
            samplingIntervalMs = prefs[Keys.SAMPLING_INTERVAL_MS] ?: 1000L,
            targetThresholdMeters = prefs[Keys.TARGET_THRESHOLD_METERS] ?: 10f,
            isDarkTheme = prefs[Keys.IS_DARK_THEME] ?: true,
            rawGpsOnly = prefs[Keys.RAW_GPS_ONLY] ?: true,
            keepScreenOn = prefs[Keys.KEEP_SCREEN_ON] ?: true,
            appLanguage = AppLanguage.fromTag(prefs[Keys.APP_LANGUAGE])
        )
    }

    suspend fun setSamplingIntervalMs(intervalMs: Long) {
        context.gpsPreferencesDataStore.edit { prefs ->
            prefs[Keys.SAMPLING_INTERVAL_MS] = intervalMs
        }
    }

    suspend fun setTargetThresholdMeters(thresholdMeters: Float) {
        context.gpsPreferencesDataStore.edit { prefs ->
            prefs[Keys.TARGET_THRESHOLD_METERS] = thresholdMeters
        }
    }

    suspend fun setDarkTheme(isDark: Boolean) {
        context.gpsPreferencesDataStore.edit { prefs ->
            prefs[Keys.IS_DARK_THEME] = isDark
        }
    }

    suspend fun setRawGpsOnly(rawGpsOnly: Boolean) {
        context.gpsPreferencesDataStore.edit { prefs ->
            prefs[Keys.RAW_GPS_ONLY] = rawGpsOnly
        }
    }

    suspend fun setKeepScreenOn(keepScreenOn: Boolean) {
        context.gpsPreferencesDataStore.edit { prefs ->
            prefs[Keys.KEEP_SCREEN_ON] = keepScreenOn
        }
    }

    suspend fun setAppLanguage(language: AppLanguage) {
        AppLocaleHelper.saveLanguageSync(context, language)
        context.gpsPreferencesDataStore.edit { prefs ->
            prefs[Keys.APP_LANGUAGE] = language.tag
        }
    }
}
