package com.example.xgglassapp

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate

/** Applies the persisted Light / Dark / Follow-phone theme mode globally. */
object ThemeManager {
    const val MODE_LIGHT = "light"
    const val MODE_DARK = "dark"
    const val MODE_AUTO = "auto"

    fun normalize(raw: String?): String = when (raw?.trim()?.lowercase()) {
        "light", "day" -> MODE_LIGHT
        "dark", "night" -> MODE_DARK
        else -> MODE_AUTO
    }

    fun nightModeFor(raw: String?): Int = when (normalize(raw)) {
        MODE_LIGHT -> AppCompatDelegate.MODE_NIGHT_NO
        MODE_DARK -> AppCompatDelegate.MODE_NIGHT_YES
        else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
    }

    fun apply(context: Context) {
        val mode = SettingsManager(context.applicationContext).getThemeMode()
        val desired = nightModeFor(mode)
        if (AppCompatDelegate.getDefaultNightMode() != desired) {
            AppCompatDelegate.setDefaultNightMode(desired)
        }
    }
}
