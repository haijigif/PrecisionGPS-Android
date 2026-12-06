package com.example.util

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.provider.Settings

enum class SettingsLaunchResult {
    OPENED_DIRECT,
    OPENED_FALLBACK,
    FAILED
}

/**
 * 端末の「Google 位置情報の精度」および「開発者向けオプション」設定画面へ安全に遷移するナビゲーター。
 * 機種・GMSバージョン差によるクラッシュを防ぎ、直接遷移できない場合は標準設定画面へフォールバックする。
 */
object SystemSettingsNavigator {

    private const val GMS_PACKAGE = "com.google.android.gms"

    fun openGoogleLocationAccuracySettings(context: Context): SettingsLaunchResult {
        val directCandidates = listOf(
            Intent("com.google.android.gms.location.settings.GOOGLE_LOCATION_ACCURACY").apply {
                setPackage(GMS_PACKAGE)
            },
            Intent().setClassName(
                GMS_PACKAGE,
                "com.google.android.gms.location.settings.LocationAccuracyV31Activity"
            ),
            Intent().setClassName(
                GMS_PACKAGE,
                "com.google.android.gms.location.settings.LocationAccuracyActivity"
            )
        )

        for (candidate in directCandidates) {
            if (tryStartActivity(context, candidate)) {
                return SettingsLaunchResult.OPENED_DIRECT
            }
        }

        // Fallback to standard Android Location Source Settings
        return if (tryStartActivity(context, Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))) {
            SettingsLaunchResult.OPENED_FALLBACK
        } else {
            SettingsLaunchResult.FAILED
        }
    }

    fun openDeveloperOptions(context: Context): SettingsLaunchResult {
        val devEnabled = runCatching {
            Settings.Global.getInt(
                context.contentResolver,
                Settings.Global.DEVELOPMENT_SETTINGS_ENABLED,
                0
            ) == 1
        }.getOrDefault(false)

        if (devEnabled && tryStartActivity(context, Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))) {
            return SettingsLaunchResult.OPENED_DIRECT
        }

        // Some OEMs still allow direct launch even if flag read differs; try if flag wasn't readable
        if (!devEnabled) {
            val fallbackOpened = tryStartActivity(context, Intent(Settings.ACTION_DEVICE_INFO_SETTINGS)) ||
                tryStartActivity(context, Intent(Settings.ACTION_SETTINGS))
            return if (fallbackOpened) SettingsLaunchResult.OPENED_FALLBACK else SettingsLaunchResult.FAILED
        }

        val fallbackOpened = tryStartActivity(context, Intent(Settings.ACTION_SETTINGS))
        return if (fallbackOpened) SettingsLaunchResult.OPENED_FALLBACK else SettingsLaunchResult.FAILED
    }

    private fun tryStartActivity(context: Context, intent: Intent): Boolean {
        return runCatching {
            val launchIntent = Intent(intent).apply {
                if (context !is Activity) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            context.startActivity(launchIntent)
            true
        }.getOrDefault(false)
    }
}
