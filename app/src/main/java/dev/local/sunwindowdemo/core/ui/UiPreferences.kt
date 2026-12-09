package dev.local.sunwindowdemo.core.ui

import android.content.Context

/**
 * Amadeus UI-only preferences: theme follow-system and dynamic color.
 * Stored separately from the window backend preferences so a theme toggle
 * never touches the system_server snapshot.
 */
class UiPreferences(private val context: Context) {
    companion object {
        private const val NAME = "amadeus_ui"
        private const val KEY_DARK_FOLLOW = "dark_follow_system"
        private const val KEY_DARK_OVERRIDE = "dark_override"
        private const val KEY_DYNAMIC = "dynamic_color"
    }

    private val prefs = context.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    /** true = follow system night mode; false = use [darkOverride]. */
    var darkFollowSystem: Boolean
        get() = prefs.getBoolean(KEY_DARK_FOLLOW, true)
        set(value) = prefs.edit().putBoolean(KEY_DARK_FOLLOW, value).apply()

    /** Manual dark choice used only when [darkFollowSystem] is false. */
    var darkOverride: Boolean
        get() = prefs.getBoolean(KEY_DARK_OVERRIDE, false)
        set(value) = prefs.edit().putBoolean(KEY_DARK_OVERRIDE, value).apply()

    /** Material You dynamic color from the system palette. */
    var dynamicColor: Boolean
        get() = prefs.getBoolean(KEY_DYNAMIC, true)
        set(value) = prefs.edit().putBoolean(KEY_DYNAMIC, value).apply()
}
