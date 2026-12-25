package com.example.util

import android.app.Activity
import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import java.util.Locale

enum class AppLanguage(val tag: String) {
    SYSTEM("system"),
    JAPANESE("ja"),
    ENGLISH("en");

    fun toLocaleOrNull(): Locale? = when (this) {
        SYSTEM -> null
        JAPANESE -> Locale.JAPANESE
        ENGLISH -> Locale.ENGLISH
    }

    companion object {
        fun fromTag(tag: String?): AppLanguage {
            val normalized = tag?.trim()?.lowercase(Locale.US) ?: return SYSTEM
            return when {
                normalized == "ja" || normalized.startsWith("ja-") || normalized.startsWith("ja_") -> JAPANESE
                normalized == "en" || normalized.startsWith("en-") || normalized.startsWith("en_") -> ENGLISH
                else -> SYSTEM
            }
        }
    }
}

object AppLocaleHelper {
    private const val PREFS_NAME = "app_locale_prefs"
    private const val KEY_LANGUAGE = "app_language"

    fun getSavedLanguage(context: Context): AppLanguage {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return AppLanguage.fromTag(prefs.getString(KEY_LANGUAGE, AppLanguage.SYSTEM.tag))
    }

    fun saveLanguageSync(context: Context, language: AppLanguage) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LANGUAGE, language.tag)
            .commit()
    }

    /**
     * Returns the currently active app language preference.
     * On Android 13+ (API 33+), defers to platform LocaleManager (Per-App Language Preferences)
     * so changes made in Android System Settings are always respected.
     * On API 24–32, falls back to the locally stored SharedPreferences value.
     */
    fun getEffectiveLanguage(context: Context): AppLanguage {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val localeManager = runCatching {
                context.getSystemService(LocaleManager::class.java)
            }.getOrNull()
            if (localeManager != null) {
                val locales = localeManager.applicationLocales
                return if (locales.isEmpty) {
                    AppLanguage.SYSTEM
                } else {
                    AppLanguage.fromTag(locales[0]?.toLanguageTag() ?: locales[0]?.language)
                }
            }
        }
        return getSavedLanguage(context)
    }

    fun wrapContext(base: Context): Context {
        val effective = getEffectiveLanguage(base)
        val targetLocale = effective.toLocaleOrNull() ?: return base
        val currentConfig = base.resources.configuration
        val currentPrimary = currentConfig.locales[0]
        if (currentPrimary != null && currentPrimary.language == targetLocale.language) {
            return base
        }
        val updatedConfig = Configuration(currentConfig)
        updatedConfig.setLocale(targetLocale)
        updatedConfig.setLocales(LocaleList(targetLocale))
        return base.createConfigurationContext(updatedConfig)
    }

    /**
     * Persists the selected app language and applies it immediately.
     * On Android 13+ (API 33+), syncs with platform LocaleManager (Per-App Language Preferences).
     * On API 24–32, recreates the hosting Activity so attachBaseContext applies the new locale.
     */
    fun applyLanguage(context: Context, language: AppLanguage) {
        val previous = getEffectiveLanguage(context)
        saveLanguageSync(context, language)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val localeManager = runCatching {
                context.getSystemService(LocaleManager::class.java)
            }.getOrNull()
            if (localeManager != null) {
                val targetList = when (language) {
                    AppLanguage.SYSTEM -> LocaleList.getEmptyLocaleList()
                    AppLanguage.JAPANESE -> LocaleList.forLanguageTags("ja")
                    AppLanguage.ENGLISH -> LocaleList.forLanguageTags("en")
                }
                if (localeManager.applicationLocales != targetList) {
                    localeManager.applicationLocales = targetList
                }
                return
            }
        }
        if (previous != language) {
            (context as? Activity)?.recreate()
        }
    }
}
