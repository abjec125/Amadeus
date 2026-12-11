package dev.local.sunwindowdemo.core.ui

import android.app.Activity
import android.content.ContextWrapper
import android.graphics.drawable.ColorDrawable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ComplementsTheme(dark: Boolean = isSystemInDarkTheme(), dynamic: Boolean = true,
                     transparentWindow: Boolean = false,
                     wallpaperMode: Int = 0,
                     wallpaperRevision: Int = 0,
                     content: @Composable () -> Unit) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var paletteRevision by remember(context) { mutableIntStateOf(0) }
    if (dynamic) DisposableEffect(context, lifecycle) {
        val palette = SystemPalette(context) { paletteRevision++ }
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) palette.recheck()
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            palette.close()
        }
    }
    val baseColors = remember(context, configuration, paletteRevision, dynamic, dark) {
        when {
            dynamic && dark -> dynamicDarkColorScheme(context)
            dynamic -> dynamicLightColorScheme(context)
            dark -> darkColorScheme(primary = Color(0xFFB5C9ED), background = Color(0xFF141318), surface = Color(0xFF141318), surfaceContainerLow = Color(0xFF1D1C22), surfaceContainerHighest = Color(0xFF35343B))
            else -> lightColorScheme(primary = Color(0xFF405F91), background = Color(0xFFEFEEF6), surface = Color(0xFFEFEEF6), surfaceContainerLow = Color(0xFFFAF8FE), surfaceContainerHighest = Color(0xFFE2E2EC))
        }
    }
    // 壁纸背景下（模式 1 桌面壁纸 / 2 自定义壁纸），把页面底色与容器色调为半透明，
    // 让底层壁纸透出来；模式 0（动态取色）保持原色板不透明。
    // 卡片（surfaceBright 等）保持不透明，确保文字与控件对比度。
    val colors = if (wallpaperMode > 0) {
        if (dark) baseColors.copy(
            background = Color.Transparent,
            surface = Color(0xFF141318).copy(alpha = 0.62f),
            surfaceContainer = Color(0xFF141318).copy(alpha = 0.62f),
            surfaceContainerLow = Color(0xFF1D1C22).copy(alpha = 0.66f),
            surfaceContainerHighest = Color(0xFF35343B).copy(alpha = 0.72f),
        ) else baseColors.copy(
            background = Color.Transparent,
            surface = Color(0xFFEFEEF6).copy(alpha = 0.66f),
            surfaceContainer = Color(0xFFEFEEF6).copy(alpha = 0.66f),
            surfaceContainerLow = Color(0xFFFAF8FE).copy(alpha = 0.70f),
            surfaceContainerHighest = Color(0xFFE2E2EC).copy(alpha = 0.76f),
        )
    } else baseColors
    val view = LocalView.current
    SideEffect {
        var current = context
        while (current is ContextWrapper && current !is Activity) current = current.baseContext
        val window = (current as? Activity)?.window
        if (window != null && !transparentWindow) {
            // Insets and transition gaps must use the same dynamic surface as the pages.
            window.setBackgroundDrawable(ColorDrawable(colors.surfaceContainer.toArgb()))
            val darkIcons = colors.surfaceContainer.luminance() > .5f
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = darkIcons
                isAppearanceLightNavigationBars = darkIcons
            }
            // Draw the page under both gesture and three-button navigation without a second scrim.
            window.isNavigationBarContrastEnforced = false
            window.isStatusBarContrastEnforced = false
            @Suppress("DEPRECATION")
            window.navigationBarColor = android.graphics.Color.TRANSPARENT
            @Suppress("DEPRECATION")
            window.statusBarColor = android.graphics.Color.TRANSPARENT
        }
    }
    val wallpaperOn = wallpaperMode > 0 && !transparentWindow
    val wallpaperPrefs = remember(context) { UiPreferences(context) }
    // 组合结构必须恒定：始终 Box + 始终调用 WallpaperBackdrop（enabled 控制是否绘制），
    // 只让 content() 固定处于同一位置，避免切换壁纸模式时重建子树、丢失 tab/detail 的 remember 状态。
    MaterialExpressiveTheme(colorScheme = colors, motionScheme = MotionScheme.expressive()) {
        androidx.compose.foundation.layout.Box(Modifier.fillMaxSize()) {
            WallpaperBackdrop(
                enabled = wallpaperOn,
                useCustom = wallpaperMode == 2,
                customFile = java.io.File(context.filesDir, UiPreferences.CUSTOM_WALLPAPER_FILE),
                revision = wallpaperRevision,
                dark = dark,
            )
            content()
        }
    }
}
