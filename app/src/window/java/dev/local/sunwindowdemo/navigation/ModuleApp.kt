package dev.local.sunwindowdemo.navigation

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.local.sunwindowdemo.*
import dev.local.sunwindowdemo.core.ui.*
import dev.local.sunwindowdemo.features.floatingwindow.ui.*

/** Bottom navigation destinations. */
enum class Tab { Home, Settings }

/**
 * Amadeus standalone product shell.
 * Home mirrors the Cirno manager layout; Settings carries window/pick entries
 * plus theme controls. Window/pick detailed settings live one level deeper.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModuleApp(
    controller: WindowController,
    page: Page,
    navigate: (Page) -> Unit,
    back: () -> Unit,
    appPackage: String? = null,
    openIconApp: (String) -> Unit = {},
    openBackgroundApp: (String) -> Unit = {},
    openBackgroundAdvanced: (String) -> Unit = {},
    uiPrefs: UiPreferences,
    onDarkFollow: (Boolean) -> Unit,
    onDarkOverride: (Boolean) -> Unit,
    onDynamic: (Boolean) -> Unit,
    themeRevision: Int = 0,
    wallpaperMode: Int = 0,
    onWallpaperModeChange: (Int) -> Unit = {},
    wallpaperRevision: Int = 0,
    onWallpaperChanged: () -> Unit = {},
) {
    var tab by remember { mutableStateOf(Tab.Home) }
    // Deep pages (window / pick detail) overlay the shell with a back arrow.
    var detail by remember { mutableStateOf<Detail?>(null) }

    // 逐级返回（支持系统 Predictive Back 拖拽预览动画）：
    // 小窗二级页(WindowDetail 内部) → 详情页 detail → 主页 back() 退出。
    // 顶层这两个互斥：永远只有一个 enabled，避免手势返回直接 finish 回桌面。
    // manifest 已开启 enableOnBackInvokedCallback=true，Compose BackHandler 自动接入预测返回动画。
    BackHandler(enabled = detail == null) { back() }
    BackHandler(enabled = detail != null) { detail = null }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        bottomBar = { AmadeusBottomBar(tab) { tab = it } },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            // Which page is currently shown; drives the cross-fade transition.
            val target = when {
                detail is Detail.Window -> "window"
                detail is Detail.Pick -> "pick"
                detail is Detail.Dock -> "dock"
                detail is Detail.Recents -> "recents"
                detail is Detail.Drawer -> "drawer"
                detail is Detail.About -> "about"
                detail is Detail.Blocked -> "blocked"
                tab == Tab.Home -> "home"
                else -> "settings"
            }
            AnimatedContent(
                targetState = target,
                transitionSpec = {
                    (fadeIn(animationSpec = tween(220)) + slideInHorizontally(
                        animationSpec = tween(220), initialOffsetX = { it / 12 })) togetherWith
                        (fadeOut(animationSpec = tween(140)) + slideOutHorizontally(
                            animationSpec = tween(140), targetOffsetX = { -it / 16 }))
                },
                label = "page-transition",
            ) { page ->
                when (page) {
                    "window" -> DetailScreen(Detail.Window, controller, uiPrefs, onDarkFollow, onDarkOverride,
                        onDynamic, navigate, appPackage, onBack = { detail = null },
                        onOpenBlocked = { detail = Detail.Blocked })
                    "pick" -> DetailScreen(Detail.Pick, controller, uiPrefs, onDarkFollow, onDarkOverride,
                        onDynamic, navigate, appPackage, onBack = { detail = null },
                        onOpenBlocked = { detail = Detail.Blocked })
                    "dock" -> DetailScreen(Detail.Dock, controller, uiPrefs, onDarkFollow, onDarkOverride,
                        onDynamic, navigate, appPackage, onBack = { detail = null },
                        onOpenBlocked = { detail = Detail.Blocked })
                    "recents" -> DetailScreen(Detail.Recents, controller, uiPrefs, onDarkFollow, onDarkOverride,
                        onDynamic, navigate, appPackage, onBack = { detail = null },
                        onOpenBlocked = { detail = Detail.Blocked })
                    "drawer" -> DetailScreen(Detail.Drawer, controller, uiPrefs, onDarkFollow, onDarkOverride,
                        onDynamic, navigate, appPackage, onBack = { detail = null },
                        onOpenBlocked = { detail = Detail.Blocked })
                    "about" -> DetailScreen(Detail.About, controller, uiPrefs, onDarkFollow, onDarkOverride,
                        onDynamic, navigate, appPackage, onBack = { detail = null },
                        onOpenBlocked = { detail = Detail.Blocked })
                    "blocked" -> DetailScreen(Detail.Blocked, controller, uiPrefs, onDarkFollow, onDarkOverride,
                        onDynamic, navigate, appPackage, onBack = { detail = null },
                        onOpenBlocked = { detail = Detail.Blocked })
                    "home" -> AmadeusHome(controller, onOpenWindow = { detail = Detail.Window },
                        onOpenPick = { detail = Detail.Pick }, onOpenSettings = { tab = Tab.Settings })
                    else -> AmadeusSettings(controller, uiPrefs, onDarkFollow, onDarkOverride, onDynamic,
                        onOpenWindow = { detail = Detail.Window }, onOpenPick = { detail = Detail.Pick },
                        onOpenDock = { detail = Detail.Dock },
                        onOpenRecents = { detail = Detail.Recents },
                        onOpenDrawer = { detail = Detail.Drawer },
                        onOpenAbout = { detail = Detail.About },
                        wallpaperMode = wallpaperMode, onWallpaperModeChange = onWallpaperModeChange,
                        onWallpaperChanged = onWallpaperChanged)
                }
            }
        }
    }
}

private sealed class Detail {
    data object Window : Detail()
    data object Pick : Detail()
    data object Dock : Detail()
    data object Recents : Detail()
    data object Drawer : Detail()
    data object About : Detail()
    data object Blocked : Detail()
}

// ---------------- Bottom navigation ----------------

@Composable
private fun AmadeusBottomBar(current: Tab, onSelect: (Tab) -> Unit) {
    NavigationBar(
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = 0.dp,
    ) {
        val items = listOf(Tab.Home, Tab.Settings)
        items.forEach { item ->
            NavigationBarItem(
                selected = current == item,
                onClick = { onSelect(item) },
                icon = { TabIcon(item, current == item) },
                label = { Text(if (item == Tab.Home) "主页" else "设置") },
                alwaysShowLabel = true,
            )
        }
    }
}

@Composable
private fun TabIcon(tab: Tab, selected: Boolean) {
    val fg = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Canvas(Modifier.size(24.dp)) {
        val stroke = Stroke(width = 2.dp.toPx())
        when (tab) {
            Tab.Home -> {
                drawRoundRect(fg, Offset(2.dp.toPx(), 10.dp.toPx()), Size(20.dp.toPx(), 12.dp.toPx()),
                    androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()), style = stroke)
                drawLine(fg, Offset(2.dp.toPx(), 10.dp.toPx()), Offset(12.dp.toPx(), 2.dp.toPx()), 2.dp.toPx())
                drawLine(fg, Offset(12.dp.toPx(), 2.dp.toPx()), Offset(22.dp.toPx(), 10.dp.toPx()), 2.dp.toPx())
            }
            Tab.Settings -> {
                drawCircle(fg, 9.dp.toPx(), Offset(12.dp.toPx(), 12.dp.toPx()), style = stroke)
                drawCircle(fg, 3.dp.toPx(), Offset(12.dp.toPx(), 12.dp.toPx()))
                for (i in 0..5) {
                    val a = i * 60f * Math.PI.toFloat() / 180f
                    val cx = 12.dp.toPx(); val cy = 12.dp.toPx()
                    drawLine(fg, Offset(cx + kotlin.math.cos(a) * 10.dp.toPx(), cy + kotlin.math.sin(a) * 10.dp.toPx()),
                        Offset(cx + kotlin.math.cos(a) * 12.dp.toPx(), cy + kotlin.math.sin(a) * 12.dp.toPx()), 2.dp.toPx())
                }
            }
        }
    }
}

// ---------------- Home ----------------

@Composable
private fun AmadeusHome(
    controller: WindowController,
    onOpenWindow: () -> Unit,
    onOpenPick: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val ctx = LocalContext.current
    val working = controller.runtime.received && controller.runtime.compatible && controller.preferences.enabled
    val version = ModuleInfo.managerVersion()
    val hook = ModuleInfo.hookCategory(ctx)
    val xposed = ModuleInfo.xposedVersion(ctx)
    val android = ModuleInfo.androidVersion()
    val fingerprint = ModuleInfo.fingerprint()
    val root = ModuleInfo.rootState()

    // 已启用功能数（4 个模块）：各读自己的总开关。
    val pickCfg = remember { dev.local.sunwindowdemo.core.ui.PickPrefs(ctx).read() }
    fun confEnabled(path: String, key: String, default: Boolean): Boolean = runCatching {
        java.io.File(path).readLines().firstOrNull { it.trim().startsWith("$key=") }
            ?.substringAfter("=")?.trim()?.toBoolean() ?: default
    }.getOrDefault(default)
    val dockEnabled = confEnabled("/data/local/tmp/dock.conf", "dockEnable", true)
    val recentsEnabled = confEnabled("/data/local/tmp/recents.conf", "enabled", true)
    val enabledFeatures = listOf(
        controller.preferences.enabled,   // 小窗
        pickCfg.enabled,                  // 识屏
        dockEnabled,                      // Dock
        recentsEnabled,                   // 多任务
    ).count { it }

    // LSPosed 勾选作用域数：进主页时异步读取一次。
    var scopeCount by remember { mutableIntStateOf(-1) }
    LaunchedEffect(Unit) {
        scopeCount = dev.local.sunwindowdemo.scope.LsposedScopeCount.read(ctx) ?: -1
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)
            .padding(top = 28.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Amadeus", fontSize = 34.sp, color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(start = 4.dp, bottom = 6.dp))
            dev.local.sunwindowdemo.home.AmadeusRestartMenu()
        }

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            // Status card (green when working, neutral otherwise), mirrors Cirno.
            val statusBg = if (working) Color(0xFFC8F2D6) else MaterialTheme.colorScheme.surfaceBright
            val statusFg = if (working) Color(0xFF16A34A) else MaterialTheme.colorScheme.onSurfaceVariant
            Surface(shape = RoundedCornerShape(20.dp), color = statusBg,
                modifier = Modifier.weight(1f).height(180.dp).clickable(onClick = onOpenWindow)) {
                Box(Modifier.fillMaxSize().padding(16.dp)) {
                    Column {
                        val statusText = if (working) Color(0xFF1B5E36) else MaterialTheme.colorScheme.onSurface
                        val statusSub = if (working) Color(0xFF2F6B49) else MaterialTheme.colorScheme.onSurfaceVariant
                        Text(if (working) "工作中" else "未激活", fontSize = 20.sp, fontWeight = FontWeight.Medium,
                            color = statusText)
                        Text("版本: $version", fontSize = 13.sp, color = statusSub)
                    }
                    Canvas(Modifier.size(64.dp).align(Alignment.BottomEnd)) {
                        drawCircle(statusFg, size.minDimension / 2, style = Stroke(width = 6.dp.toPx()))
                        drawLine(statusFg, Offset(size.width * .28f, size.height * .52f),
                            Offset(size.width * .44f, size.height * .68f), 6.dp.toPx())
                        drawLine(statusFg, Offset(size.width * .44f, size.height * .68f),
                            Offset(size.width * .74f, size.height * .36f), 6.dp.toPx())
                    }
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                MiniCountCard("已启用功能", "$enabledFeatures / 4", onOpenSettings)
                MiniCountCard("识屏作用域", if (scopeCount >= 0) "$scopeCount 个应用" else "读取失败", onOpenSettings)
            }
        }

        Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceBright,
            modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(vertical = 6.dp)) {
                InfoRow("管理器版本", version)
                InfoRow("Hook 类型", hook)
                InfoRow("Root 授权", root)
                InfoRow("Android 版本", android)
                InfoRow("Xposed 版本", xposed)
                InfoRow("系统指纹", fingerprint)
            }
        }

        Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceBright,
            modifier = Modifier.fillMaxWidth()) {
            Column {
                ClickRow("热重载", "重新载入当前 hook 配置") { controller.check() }
            }
        }

    }
}

@Composable
private fun MiniCountCard(label: String, value: String, onClick: () -> Unit) {
    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceBright,
        modifier = Modifier.fillMaxWidth().heightIn(min = 84.dp).clickable(onClick = onClick)) {
        Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, fontSize = 20.sp, fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String, valueColor: Color = Color.Unspecified) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, fontSize = 16.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface)
        SelectionContainer { Text(value, fontSize = 13.sp,
            color = if (valueColor != Color.Unspecified) valueColor else MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@Composable
private fun ClickRow(title: String, subtitle: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurface)
        }
        Text("›", fontSize = 24.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// ---------------- Settings ----------------

@Composable
private fun AmadeusSettings(
    controller: WindowController,
    uiPrefs: UiPreferences,
    onDarkFollow: (Boolean) -> Unit,
    onDarkOverride: (Boolean) -> Unit,
    onDynamic: (Boolean) -> Unit,
    onOpenWindow: () -> Unit,
    onOpenPick: () -> Unit,
    onOpenDock: () -> Unit,
    onOpenRecents: () -> Unit,
    onOpenDrawer: () -> Unit,
    onOpenAbout: () -> Unit,
    wallpaperMode: Int = 0,
    onWallpaperModeChange: (Int) -> Unit = {},
    onWallpaperChanged: () -> Unit = {},
) {
    val ctx = LocalContext.current
    var darkFollow by remember { mutableStateOf(uiPrefs.darkFollowSystem) }
    var darkOverride by remember { mutableStateOf(uiPrefs.darkOverride) }
    var dynamic by remember { mutableStateOf(uiPrefs.dynamicColor) }
    var wpMode by remember(wallpaperMode) { mutableIntStateOf(wallpaperMode) }
    // 选壁纸模式时自动关闭动态取色，避免两者冲突（动态取色仅在壁纸模式=0 时可用）。
    fun applyWallpaperMode(mode: Int) {
        wpMode = mode
        onWallpaperModeChange(mode)
        if (mode > 0) {
            // 选壁纸：自动关闭动态取色，避免冲突
            if (dynamic) { dynamic = false; onDynamic(false) }
        } else {
            // 取消壁纸：恢复动态取色作为默认背景
            if (!dynamic) { dynamic = true; onDynamic(true) }
        }
    }
    val pickWallpaper = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            runCatching {
                ctx.contentResolver.openInputStream(uri)?.use { input ->
                    java.io.FileOutputStream(java.io.File(ctx.filesDir, dev.local.sunwindowdemo.core.ui.UiPreferences.CUSTOM_WALLPAPER_FILE)).use { out ->
                        input.copyTo(out)
                    }
                }
                uiPrefs.hasCustomWallpaper = true
                applyWallpaperMode(2)
                onWallpaperChanged()
            }
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)
        .padding(top = 28.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("设置", fontSize = 34.sp, color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(start = 4.dp, bottom = 6.dp))

        GroupTitleSmall("功能")
        Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceBright,
            modifier = Modifier.fillMaxWidth()) {
            Column {
                ClickRow("小窗", "入口、手势、窗口行为、触发限制", onOpenWindow)
                Divider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
                ClickRow("识屏", "长按识别、灵敏度、建议按钮", onOpenPick)
                Divider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
                ClickRow("Dock 栏", "实时毛玻璃、液态玻璃、高度与颜色", onOpenDock)
                Divider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
                ClickRow("多任务", "全部清除按钮位置、底部距离", onOpenRecents)
                Divider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
                ClickRow("桌面", "应用网格铺满桌面、左右滑翻页", onOpenDrawer)
            }
        }

        GroupTitleSmall("外观")
        Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceBright,
            modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(vertical = 4.dp)) {
                ToggleRow("深色模式跟随系统", value = darkFollow) {
                    darkFollow = it; onDarkFollow(it)
                }
                if (!darkFollow) {
                    ToggleRow("使用深色模式", value = darkOverride) {
                        darkOverride = it; onDarkOverride(it)
                    }
                }
                ToggleRow("动态取色", "跟随系统壁纸主题色", value = dynamic) {
                    dynamic = it; onDynamic(it)
                    if (it && wpMode > 0) applyWallpaperMode(0)  // 开启动态取色自动关壁纸背景
                }
                Divider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
                // 模块背景：只列"桌面壁纸/自定义壁纸"两档；都不选即默认动态取色。
                val bgOptions = listOf("桌面壁纸" to 1, "自定义壁纸" to 2)
                bgOptions.forEach { (label, mode) ->
                    SettingRow(title = label, onClick = {
                        if (mode == 2 && !uiPrefs.hasCustomWallpaper) {
                            pickWallpaper.launch("image/*")
                        } else {
                            applyWallpaperMode(if (wpMode == mode) 0 else mode)  // 再点一次取消回到动态取色
                        }
                    }, trailing = {
                        if (wpMode == mode) Text("✓", color = MaterialTheme.colorScheme.primary,
                            fontSize = 18.sp, modifier = Modifier.padding(end = 4.dp))
                    })
                }
                SettingRow(title = if (uiPrefs.hasCustomWallpaper) "更换自定义壁纸" else "选择自定义图片",
                    onClick = { pickWallpaper.launch("image/*") })
                if (uiPrefs.hasCustomWallpaper) {
                    SettingRow(title = "清除自定义壁纸", onClick = {
                        runCatching { java.io.File(ctx.filesDir, dev.local.sunwindowdemo.core.ui.UiPreferences.CUSTOM_WALLPAPER_FILE).delete() }
                        uiPrefs.hasCustomWallpaper = false
                        applyWallpaperMode(0)
                        onWallpaperChanged()
                    })
                }
            }
        }

        GroupTitleSmall("关于")
        Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceBright,
            modifier = Modifier.fillMaxWidth()) {
            ClickRow("关于 Amadeus", "版本 ${ModuleInfo.managerVersion()}", onClick = onOpenAbout)
        }
    }
}

@Composable
private fun GroupTitleSmall(title: String) {
    Text(title, fontSize = 13.sp, fontWeight = FontWeight.Medium,
        color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 6.dp, top = 12.dp, bottom = 2.dp))
}

// ---------------- Detail screens ----------------

@Composable
private fun DetailScreen(
    detail: Detail,
    controller: WindowController,
    uiPrefs: UiPreferences,
    onDarkFollow: (Boolean) -> Unit,
    onDarkOverride: (Boolean) -> Unit,
    onDynamic: (Boolean) -> Unit,
    navigate: (Page) -> Unit,
    appPackage: String?,
    onBack: () -> Unit,
    onOpenBlocked: () -> Unit,
) {
    when (detail) {
        Detail.Window -> WindowDetail(controller, navigate, onBack, onOpenBlocked)
        Detail.Pick -> PickDetail(onBack)
        Detail.Dock -> DockDetail(onBack)
        Detail.Recents -> RecentsDetail(onBack)
        Detail.Drawer -> DrawerDetail(onBack)
        Detail.About -> AboutDetail(onBack)
        Detail.Blocked -> BlockedDetail(controller, onBack)
    }
}

@Composable
private fun WindowDetail(controller: WindowController, navigate: (Page) -> Unit, onBack: () -> Unit,
                         onOpenBlocked: () -> Unit) {
    var section by remember { mutableStateOf<Page?>(null) }
    // 内层返回：小窗二级设置页优先消费手势返回，回到小窗主页（晚注册，优先于外层 detail 的 BackHandler）。
    BackHandler(enabled = section != null) { section = null }
    if (section != null) {
        ShellPage("小窗 · ${pageTitle(section!!)}", onBack = { section = null }) { bottom ->
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp).padding(bottom = 24.dp + bottom)) {
                when (section) {
                    Page.Gestures -> GestureScreen(controller.preferences, controller::boolean, controller::number)
                    Page.Behavior -> BehaviorScreen(controller.preferences, controller::boolean, controller::number)
                    Page.Prevention -> PreventionScreen(controller.preferences, controller::boolean, onOpenBlocked)
                    Page.Diagnostics -> DiagnosticsScreen(controller)
                    else -> Text("该设置暂不可用", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        return
    }
    ShellPage("小窗", onBack = onBack) { bottom ->
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp).padding(bottom = 24.dp + bottom)) {
            SettingsGroup {
                ToggleRow("启用小窗", value = controller.preferences.enabled) { controller.toggleControl() }
            }
            if (controller.enablePrompt != null) AlertDialog(
                onDismissRequest = controller::dismissEnablePrompt,
                title = { Text("开启前提醒") },
                text = { SelectionContainer { Text(controller.enablePrompt!!) } },
                confirmButton = { TextButton(onClick = controller::confirmEnablePrompt) { Text("继续开启") } },
                dismissButton = { TextButton(onClick = controller::dismissEnablePrompt) { Text("取消") } },
            )
            GroupTitle("小窗设置")
            SettingsGroup {
                SettingRow("触发限制", subtitle = "横屏/键盘禁用、指定应用",
                    onClick = { section = Page.Prevention })
                SettingRow("诊断与恢复", subtitle = "后端连接、测试与恢复",
                    onClick = { section = Page.Diagnostics })
            }
        }
    }
}

@Composable
private fun PickDetail(onBack: () -> Unit) {
    ShellPage("识屏", onBack = onBack) { bottom ->
        Box(Modifier.padding(bottom = bottom)) { PickSettingsScreen(onBack = onBack) }
    }
}

@Composable
private fun DockDetail(onBack: () -> Unit) {
    ShellPage("Dock 栏", onBack = onBack) { bottom ->
        // DockSettingsScreen 内部已有 verticalScroll，这里不再嵌套，避免无限高度约束崩溃
        Column(Modifier.padding(bottom = bottom)) {
            DockSettingsScreen()
        }
    }
}

@Composable
private fun RecentsDetail(onBack: () -> Unit) {
    ShellPage("多任务", onBack = onBack) { bottom ->
        Column(Modifier.padding(bottom = bottom)) {
            RecentsSettingsScreen()
        }
    }
}

@Composable
private fun DrawerDetail(onBack: () -> Unit) {
    ShellPage("桌面", onBack = onBack) { bottom ->
        Column(Modifier.padding(bottom = bottom)) {
            DrawerSettingsScreen()
        }
    }
}

@Composable
private fun AboutDetail(onBack: () -> Unit) {
    val ctx = LocalContext.current
    fun open(url: String) {
        runCatching {
            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
    ShellPage("关于 Amadeus", onBack = onBack) { bottom ->
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp).padding(bottom = 24.dp + bottom),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {

            GroupTitleSmall("关于")
            Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceBright,
                modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Amadeus ${ModuleInfo.managerVersion()}", fontSize = 15.sp)
                    Text(ModuleInfo.androidVersion(), fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            GroupTitleSmall("链接")
            Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceBright,
                modifier = Modifier.fillMaxWidth()) {
                Column {
                    ClickRow("GitHub 主页", "https://github.com/abjec125") { open("https://github.com/abjec125") }
                    Divider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
                    ClickRow("项目地址", "https://github.com/abjec125/Amadeus") { open("https://github.com/abjec125/Amadeus") }
                    Divider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
                    ClickRow("酷安主页", "https://www.coolapk.com/u/4279030") { open("https://www.coolapk.com/u/4279030") }
                }
            }
        }
    }
}

@Composable
private fun BlockedDetail(controller: WindowController, onBack: () -> Unit) {
    ShellPage("禁用应用", onBack = onBack) { bottom ->
        AppPickerScreen(controller, bottomInset = bottom)
    }
}

@Composable
private fun ShellPage(title: String, onBack: (() -> Unit)? = null, content: @Composable (bottomInset: androidx.compose.ui.unit.Dp) -> Unit) {
    SettingsPage(title = title, onBack = onBack, expandedTitle = false, content = content)
}

private fun pageTitle(page: Page): String = when (page) {
    Page.Gestures -> "入口与菜单"
    Page.Behavior -> "窗口与多任务"
    Page.Prevention -> "触发限制"
    Page.Diagnostics -> "诊断与恢复"
    else -> page.title
}
