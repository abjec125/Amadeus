package dev.local.sunwindowdemo

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.lifecycleScope
import dev.local.sunwindowdemo.core.RootCommand
import kotlinx.coroutines.launch
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import dev.local.sunwindowdemo.core.ui.ComplementsTheme
import dev.local.sunwindowdemo.core.ui.UiPreferences
import dev.local.sunwindowdemo.navigation.ModuleApp
import dev.local.sunwindowdemo.navigation.Page

open class MainActivity : ComponentActivity() {
    private lateinit var controller: WindowController
    private lateinit var uiPrefs: UiPreferences
    protected open val initialPage: Page get() = Page.Home
    protected open val initialAppPackage: String? get() = null
    private var darkFollow by mutableStateOf(true)
    private var darkOverride by mutableStateOf(false)
    private var dynamicColor by mutableStateOf(true)
    private var themeRevision by mutableStateOf(0)
    private var wallpaperMode by mutableIntStateOf(0)
    private var wallpaperRevision by mutableIntStateOf(0)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        dev.local.sunwindowdemo.features.diagnostics.Diagnostics.initialize(this, dev.local.sunwindowdemo.features.diagnostics.Diagnostics.APP)
        controller = WindowController(this)
        uiPrefs = UiPreferences(this)
        syncThemePrefs()
        setContent {
            val systemDark = androidx.compose.foundation.isSystemInDarkTheme()
            val dark = if (darkFollow) systemDark else darkOverride
            ComplementsTheme(dark = dark, dynamic = dynamicColor,
                wallpaperMode = wallpaperMode, wallpaperRevision = wallpaperRevision) {
                ModuleApp(controller, initialPage, ::openPage, ::finish, initialAppPackage,
                    { openAppSettings(Page.IconApp, it) }, { openAppSettings(Page.BackgroundApp, it) },
                    { openAppSettings(Page.BackgroundAdvanced, it) },
                    uiPrefs, ::onDarkFollowChange, ::onDarkOverrideChange, ::onDynamicChange, themeRevision,
                    wallpaperMode = wallpaperMode, onWallpaperModeChange = ::onWallpaperModeChange,
                    wallpaperRevision = wallpaperRevision, onWallpaperChanged = ::onWallpaperChanged)
            }
        }
        if (intent.action == "recover") controller.restore()
        requestStartupRoot()
        // 音量条高度：App 启动时把当前配置推给 SystemUI（覆盖其重启后 hook 侧状态丢失）
        pushVolumeOffset()
        registerVolumeConfigReceiver()
    }
    /** SystemUI hook 在音量条创建时才注册接收器（晚于 App 启动），此时它会请求回推配置。 */
    private fun registerVolumeConfigReceiver() {
        try {
            val filter = IntentFilter(dev.local.sunwindowdemo.features.shade.ShadeStore.VOLUME_CONFIG_REQUEST_ACTION)
            applicationContext.registerReceiver(object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) { pushVolumeOffset() }
            }, filter, Context.RECEIVER_EXPORTED)
        } catch (_: Exception) {}
    }
    private fun pushVolumeOffset() {
        try {
            dev.local.sunwindowdemo.features.shade.ShadeStore.setVolumeOffset(this,
                dev.local.sunwindowdemo.features.shade.ShadeStore.volumeOffsetEnabled(this),
                dev.local.sunwindowdemo.features.shade.ShadeStore.volumeOffset(this))
        } catch (_: Exception) {}
    }
    private fun requestStartupRoot() {
        if (javaClass == MainActivity::class.java) {
            lifecycleScope.launch { RootCommand.requestStartupRoot(applicationContext) }
        }
    }
    private fun syncThemePrefs() {
        darkFollow = uiPrefs.darkFollowSystem
        darkOverride = uiPrefs.darkOverride
        dynamicColor = uiPrefs.dynamicColor
        wallpaperMode = uiPrefs.wallpaperMode
    }
    private fun onDarkFollowChange(value: Boolean) { uiPrefs.darkFollowSystem = value; darkFollow = value; themeRevision++ }
    private fun onDarkOverrideChange(value: Boolean) { uiPrefs.darkOverride = value; darkOverride = value; themeRevision++ }
    private fun onWallpaperModeChange(value: Int) { uiPrefs.wallpaperMode = value; wallpaperMode = value; themeRevision++ }
    private fun onWallpaperChanged() { wallpaperRevision++ }
    private fun onDynamicChange(value: Boolean) { uiPrefs.dynamicColor = value; dynamicColor = value; themeRevision++ }
    override fun onResume() { super.onResume(); if (::controller.isInitialized) controller.resume(); if (::uiPrefs.isInitialized) syncThemePrefs() }
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent); setIntent(intent)
        if (intent.action == "recover") controller.restore()
        if (intent.action == Intent.ACTION_MAIN && intent.hasCategory(Intent.CATEGORY_LAUNCHER)) requestStartupRoot()
    }
    override fun onDestroy() { if (::controller.isInitialized) controller.close(); super.onDestroy() }
    private fun openPage(page: Page) {
        startActivity(Intent(this, SettingsActivity::class.java).putExtra(PAGE_EXTRA, page.name))
    }
    private fun openAppSettings(page: Page, pkg: String) {
        startActivity(Intent(this, SettingsActivity::class.java).putExtra(PAGE_EXTRA, page.name).putExtra(APP_EXTRA, pkg))
    }

    companion object { const val PAGE_EXTRA = "settingsPage"; const val APP_EXTRA = "iconAppPackage" }
}

// Preserve the component referenced by Android accessibility settings and the existing fan panel.
class SettingsActivity : MainActivity() {
    override val initialPage: Page
        get() {
            val destination = intent.getStringExtra(PAGE_EXTRA) ?: return Page.Window
            if (destination == "GameApps") return Page.GameMode
            if (destination == "Tombstone") return Page.Background
            return Page.entries.firstOrNull { it.name == destination } ?: Page.Home
        }
    override val initialAppPackage: String? get() = intent.getStringExtra(APP_EXTRA)
}
