package ru.nickstokes215.toastnotificationsblocker.ui.theme

import android.content.Context

object UiPrefs {
    private const val FILE = "ui"
    private const val KEY = "theme"

    fun read(context: Context): ThemeMode {
        val raw = context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(KEY, null)
        return ThemeMode.entries.firstOrNull { it.name == raw } ?: ThemeMode.SYSTEM
    }

    fun write(context: Context, mode: ThemeMode) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putString(KEY, mode.name).apply()
    }
}
