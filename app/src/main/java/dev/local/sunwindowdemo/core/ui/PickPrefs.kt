package dev.local.sunwindowdemo.core.ui

import android.content.Context

/**
 * Mirror of the long-press pick settings stored in the module's "settings"
 * SharedPreferences. The hook (running in target apps) reads the very same keys
 * through ConfigProvider, so writing here directly changes live behaviour.
 */
data class PickConfig(
    val enabled: Boolean = true,
    val holdMs: Int = 500,
    val sysSelect: Boolean = true,
    val suppress: Boolean = false,
    val suggestMode: Boolean = true,
    val hapticOff: Boolean = false,
    val freeformGesture: Boolean = true,
    val sensitivity: Int = 1,
    val excluded: Set<String> = emptySet(),
)

class PickPrefs(private val context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    fun read() = PickConfig(
        enabled = !prefs.contains("pick_enabled") || prefs.getBoolean("pick_enabled", true),
        holdMs = prefs.getInt("hold_ms", 500),
        sysSelect = !prefs.contains("sys_select") || prefs.getBoolean("sys_select", true),
        suppress = prefs.contains("suppress") && prefs.getBoolean("suppress", false),
        suggestMode = !prefs.contains("suggest_mode") || prefs.getBoolean("suggest_mode", true),
        hapticOff = prefs.contains("haptic_off") && prefs.getBoolean("haptic_off", false),
        freeformGesture = !prefs.contains("freeform_gesture") || prefs.getBoolean("freeform_gesture", true),
        sensitivity = prefs.getInt("sensitivity", 1),
        excluded = prefs.getString("excluded_pkgs", "")
            ?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() }?.toSet() ?: emptySet(),
    )

    fun save(c: PickConfig) {
        prefs.edit()
            .putBoolean("pick_enabled", c.enabled)
            .putInt("hold_ms", c.holdMs.coerceIn(100, 5000))
            .putBoolean("sys_select", c.sysSelect)
            .putBoolean("suppress", c.suppress)
            .putBoolean("suggest_mode", c.suggestMode)
            .putBoolean("haptic_off", c.hapticOff)
            .putBoolean("freeform_gesture", c.freeformGesture)
            .putInt("sensitivity", c.sensitivity.coerceIn(0, 3))
            .putString("excluded_pkgs", c.excluded.joinToString(","))
            .commit()
    }
}
