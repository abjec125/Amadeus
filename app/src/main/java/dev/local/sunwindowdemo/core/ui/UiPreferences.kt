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
        private const val KEY_WALLPAPER_MODE = "wallpaper_mode"
        private const val KEY_CUSTOM_WALLPAPER = "custom_wallpaper"
        /** 自定义壁纸在应用私有目录中的固定文件名。 */
        const val CUSTOM_WALLPAPER_FILE = "custom_wallpaper.img"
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

    /** 模块界面背景模式：0=动态取色（默认），1=桌面壁纸，2=自定义壁纸。 */
    var wallpaperMode: Int
        get() = prefs.getInt(KEY_WALLPAPER_MODE, 0)
        set(value) = prefs.edit().putInt(KEY_WALLPAPER_MODE, value).apply()

    /** 是否已保存自定义壁纸图片。 */
    var hasCustomWallpaper: Boolean
        get() = prefs.getBoolean(KEY_CUSTOM_WALLPAPER, false)
        set(value) = prefs.edit().putBoolean(KEY_CUSTOM_WALLPAPER, value).apply()
}
