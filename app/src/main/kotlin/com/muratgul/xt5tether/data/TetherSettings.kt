package com.muratgul.xt5tether.data

import android.content.Context
import com.muratgul.xt5tether.ui.theme.AppThemeMode

data class TetherSettings(
    val themeMode: AppThemeMode = AppThemeMode.DARK,
    val sessionName: String = "",
    val autoReturnSeconds: Int = 4, // 0 = Kapalı, 2, 4
    val hapticOnCapture: Boolean = true,
    val keepScreenOn: Boolean = true,
    val wifiHost: String = "192.168.0.1",
    val wifiPort: Int = 15740,
    val wifiJpegOnly: Boolean = false
) {
    fun relativePicturesDir(): String {
        val clean = sessionName.trim().replace(Regex("[\\\\/:*?\"<>|]"), "_")
        return if (clean.isEmpty()) "Pictures/FujiDeck" else "Pictures/FujiDeck/$clean"
    }

    fun relativeDocumentsDir(): String {
        val clean = sessionName.trim().replace(Regex("[\\\\/:*?\"<>|]"), "_")
        return if (clean.isEmpty()) "Documents/FujiDeck" else "Documents/FujiDeck/$clean"
    }
}

object TetherSettingsStore {
    private const val PREFS = "xt5_settings_prefs"
    private const val KEY_THEME = "theme_mode"
    private const val KEY_SESSION = "session_name"
    private const val KEY_AUTO_RETURN = "auto_return_sec"
    private const val KEY_HAPTIC = "haptic_on_capture"
    private const val KEY_KEEP_SCREEN_ON = "keep_screen_on"
    private const val KEY_WIFI_HOST = "wifi_host"
    private const val KEY_WIFI_PORT = "wifi_port"
    private const val KEY_WIFI_JPEG_ONLY = "wifi_jpeg_only"

    fun load(context: Context): TetherSettings {
        val sp = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val theme = runCatching {
            AppThemeMode.valueOf(sp.getString(KEY_THEME, AppThemeMode.DARK.name) ?: AppThemeMode.DARK.name)
        }.getOrDefault(AppThemeMode.DARK)
        return TetherSettings(
            themeMode = theme,
            sessionName = sp.getString(KEY_SESSION, "") ?: "",
            autoReturnSeconds = sp.getInt(KEY_AUTO_RETURN, 4),
            hapticOnCapture = sp.getBoolean(KEY_HAPTIC, true),
            keepScreenOn = sp.getBoolean(KEY_KEEP_SCREEN_ON, true),
            wifiHost = sp.getString(KEY_WIFI_HOST, "192.168.0.1") ?: "192.168.0.1",
            wifiPort = sp.getInt(KEY_WIFI_PORT, 15740),
            wifiJpegOnly = sp.getBoolean(KEY_WIFI_JPEG_ONLY, false)
        )
    }

    fun save(context: Context, settings: TetherSettings) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_THEME, settings.themeMode.name)
            .putString(KEY_SESSION, settings.sessionName)
            .putInt(KEY_AUTO_RETURN, settings.autoReturnSeconds)
            .putBoolean(KEY_HAPTIC, settings.hapticOnCapture)
            .putBoolean(KEY_KEEP_SCREEN_ON, settings.keepScreenOn)
            .putString(KEY_WIFI_HOST, settings.wifiHost)
            .putInt(KEY_WIFI_PORT, settings.wifiPort)
            .putBoolean(KEY_WIFI_JPEG_ONLY, settings.wifiJpegOnly)
            .apply()
    }
}
