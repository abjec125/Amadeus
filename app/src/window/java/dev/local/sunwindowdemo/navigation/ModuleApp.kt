package dev.local.sunwindowdemo.navigation

import android.content.Intent
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.net.Uri
import android.widget.ImageView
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
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.local.sunwindowdemo.*
import dev.local.sunwindowdemo.core.ui.*
import dev.local.sunwindowdemo.features.floatingwindow.ui.*

/** Bottom navigation destinations. */
enum class Tab { Home, Settings }

/** 主页随机展示的名师名句。每次进入主页随机取一条。 */
private const val QUOTES = "不积跬步，无以至千里；不积小流，无以成江海。|荀子\n" +
        "天行健，君子以自强不息；地势坤，君子以厚德载物。|《周易》\n" +
        "路漫漫其修远兮，吾将上下而求索。|屈原\n" +
        "三人行，必有我师焉；择其善者而从之，其不善者而改之。|孔子\n" +
        "千里之行，始于足下。|老子\n" +
        "宝剑锋从磨砺出，梅花香自苦寒来。|佚名\n" +
        "业精于勤，荒于嬉；行成于思，毁于随。|韩愈\n" +
        "老骥伏枥，志在千里；烈士暮年，壮心不已。|曹操\n" +
        "长风破浪会有时，直挂云帆济沧海。|李白\n" +
        "穷则独善其身，达则兼济天下。|孟子\n" +
        "勿以恶小而为之，勿以善小而不为。|刘备\n" +
        "纸上得来终觉浅，绝知此事要躬行。|陆游\n" +
        "问渠那得清如许？为有源头活水来。|朱熹\n" +
        "不识庐山真面目，只缘身在此山中。|苏轼\n" +
        "天生我材必有用，千金散尽还复来。|李白\n" +
        "静以修身，俭以养德。|诸葛亮\n" +
        "过而能改，善莫大焉。|《左传》\n" +
        "知之为知之，不知为不知，是知也。|孔子\n" +
        "锲而不舍，金石可镂。|荀子\n" +
        "海纳百川，有容乃大；壁立千仞，无欲则刚。|林则徐"

private data class Quote(val text: String, val author: String)

private fun randomQuote(): Quote {
    val lines = QUOTES.lines().filter { it.contains('|') }
    val parts = lines.random().split('|', limit = 2)
    return Quote(parts[0], parts.getOrElse(1) { "" })
}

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
        // 切 tab 时清空二级菜单：否则在设置的二级页点"主页"只换了 tab，
        // detail 仍非空导致 target 优先显示二级页，必须点左上角返回才回主页。
        bottomBar = { AmadeusBottomBar(tab) { tab = it; detail = null } },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            // Which page is currently shown; drives the cross-fade transition.
            val target = when {
                detail is Detail.Window -> "window"
                detail is Detail.Pick -> "pick"
                detail is Detail.Dock -> "dock"
                detail is Detail.Recents -> "recents"
                detail is Detail.Drawer -> "drawer"
                detail is Detail.LockScreen -> "lockscreen"
                detail is Detail.Share -> "share"
                detail is Detail.SystemUi -> "systemUi"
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
                    "lockscreen" -> DetailScreen(Detail.LockScreen, controller, uiPrefs, onDarkFollow, onDarkOverride,
                        onDynamic, navigate, appPackage, onBack = { detail = null },
                        onOpenBlocked = { detail = Detail.Blocked })
                    "share" -> dev.local.sunwindowdemo.navigation.ShareDetail(onBack = { detail = null })
                    "systemUi" -> DetailScreen(Detail.SystemUi, controller, uiPrefs, onDarkFollow, onDarkOverride,
                        onDynamic, navigate, appPackage, onBack = { detail = null },
                        onOpenBlocked = { detail = Detail.Blocked })
                    "about" -> DetailScreen(Detail.About, controller, uiPrefs, onDarkFollow, onDarkOverride,
                        onDynamic, navigate, appPackage, onBack = { detail = null },
                        onOpenBlocked = { detail = Detail.Blocked })
                    "blocked" -> DetailScreen(Detail.Blocked, controller, uiPrefs, onDarkFollow, onDarkOverride,
                        onDynamic, navigate, appPackage, onBack = { detail = null },
                        onOpenBlocked = { detail = Detail.Blocked })
                    "home" -> AmadeusHome(controller)
                    else -> AmadeusSettings(controller, uiPrefs, onDarkFollow, onDarkOverride, onDynamic,
                        onOpenWindow = { detail = Detail.Window }, onOpenPick = { detail = Detail.Pick },
                        onOpenDock = { detail = Detail.Dock },
                        onOpenRecents = { detail = Detail.Recents },
                        onOpenDrawer = { detail = Detail.Drawer },
                        onOpenLockScreen = { detail = Detail.LockScreen },
                        onOpenShare = { detail = Detail.Share },
                        onOpenSystemUi = { detail = Detail.SystemUi },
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
    data object LockScreen : Detail()
    data object About : Detail()
    data object Blocked : Detail()
    data object Share : Detail()
    data object SystemUi : Detail()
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
private fun AmadeusHome(controller: WindowController) {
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
            // Status card：激活时铺动态 GIF 背景（透明角色图），未激活用中性纯色。
            val statusBg = if (working) Color(0xFFC8F2D6) else MaterialTheme.colorScheme.surfaceBright
            Surface(shape = RoundedCornerShape(20.dp), color = statusBg,
                modifier = Modifier.weight(1f).height(180.dp).clip(RoundedCornerShape(20.dp))) {
                Box(Modifier.fillMaxSize()) {
                    if (working) {
                        // 原生 ImageDecoder 播放 raw GIF，无第三方依赖
                        AndroidView(
                            factory = { c ->
                                ImageView(c).apply {
                                    scaleType = ImageView.ScaleType.FIT_END
                                    adjustViewBounds = true
                                    try {
                                        val src = ImageDecoder.createSource(c.resources,
                                            dev.local.sunwindowdemo.R.raw.status_working)
                                        val drawable = ImageDecoder.decodeDrawable(src)
                                        setImageDrawable(drawable)
                                        if (drawable is AnimatedImageDrawable) {
                                            drawable.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
                                            drawable.start()
                                        }
                                    } catch (_: Throwable) {}
                                }
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    // 文字放左上，加深色半透明底衬保证在 GIF 上可读
                    Column(Modifier.padding(14.dp).background(
                        Color(0x99000000), RoundedCornerShape(10.dp)).padding(horizontal = 10.dp, vertical = 6.dp)) {
                        Text(if (working) "工作中" else "未激活", fontSize = 20.sp, fontWeight = FontWeight.Medium,
                            color = Color.White)
                    }
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val quote = remember { randomQuote() }
                Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceBright,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 84.dp)) {
                    Column(Modifier.fillMaxSize().padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(quote.text, fontSize = 13.sp, lineHeight = 18.sp,
                            color = MaterialTheme.colorScheme.onSurface, maxLines = 3)
                        Text("—— ${quote.author}", fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.align(Alignment.End))
                    }
                }
                MiniCountCard("识屏作用域", if (scopeCount >= 0) "$scopeCount 个应用" else "读取失败")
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
private fun MiniCountCard(label: String, value: String) {
    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceBright,
        modifier = Modifier.fillMaxWidth().heightIn(min = 84.dp)) {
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
    onOpenLockScreen: () -> Unit,
    onOpenShare: () -> Unit,
    onOpenSystemUi: () -> Unit,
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
                Divider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
                ClickRow("锁屏", "相机快捷方式长按/点一下切换", onOpenLockScreen)
                Divider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
                ClickRow("互传", "发送/接收文件 · 与小米互传等互通", onClick = onOpenShare)
                Divider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
                ClickRow("系统界面", "音量条高度等系统元素调整", onClick = onOpenSystemUi)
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
        Detail.LockScreen -> LockScreenDetail(onBack)
        Detail.About -> AboutDetail(onBack)
        Detail.Blocked -> BlockedDetail(controller, onBack)
        Detail.Share -> ShareDetail(onBack)
        Detail.SystemUi -> SystemUiDetail(onBack)
    }
}

@Composable
private fun WindowDetail(controller: WindowController, navigate: (Page) -> Unit, onBack: () -> Unit,
                         onOpenBlocked: () -> Unit) {
    val context = LocalContext.current
    // 小窗设置改动后统一提示需重启作用域；包一层回调，不改各 Screen 内部。
    val bool2: (String, Boolean) -> Unit = { k, v -> controller.boolean(k, v); toastRestart(context) }
    val num2: (String, Int) -> Unit = { k, v -> controller.number(k, v); toastRestart(context) }
    var section by remember { mutableStateOf<Page?>(null) }
    // 内层返回：小窗二级设置页优先消费手势返回，回到小窗主页（晚注册，优先于外层 detail 的 BackHandler）。
    BackHandler(enabled = section != null) { section = null }
    if (section != null) {
        ShellPage("小窗 · ${pageTitle(section!!)}", onBack = { section = null }) { bottom ->
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp).padding(bottom = 24.dp + bottom)) {
                when (section) {
                    Page.Gestures -> GestureScreen(controller.preferences, bool2, num2)
                    Page.Behavior -> BehaviorScreen(controller.preferences, bool2, num2)
                    Page.Prevention -> PreventionScreen(controller.preferences, bool2, onOpenBlocked)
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
                SliderRow("拖拽热区", value = controller.preferences.heat, range = 36..72,
                    unit = " dp") { num2("heat", it) }
                SettingRow("小窗入口与菜单", subtitle = "手势、热区、菜单外观",
                    onClick = { section = Page.Gestures })
                SettingRow("窗口与多任务", subtitle = "窗口行为、上滑挂起小窗",
                    onClick = { section = Page.Behavior })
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
private fun LockScreenDetail(onBack: () -> Unit) {
    ShellPage("锁屏", onBack = onBack) { bottom ->
        Column(Modifier.padding(bottom = bottom)) {
            LockScreenSettingsScreen()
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

/** 系统界面二级页：音量条高度调整（开关 + 自由滑块）。 */
@Composable
private fun SystemUiDetail(onBack: () -> Unit) {
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(dev.local.sunwindowdemo.features.shade.ShadeStore.volumeOffsetEnabled(context)) }
    var offset by remember { mutableIntStateOf(dev.local.sunwindowdemo.features.shade.ShadeStore.volumeOffset(context)) }
    ShellPage("系统界面", onBack = onBack) { bottom ->
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp).padding(bottom = 24.dp + bottom)) {
            GroupTitle("音量条")
            SettingsGroup {
                ToggleRow("调整音量条高度", value = enabled) { value ->
                    enabled = value
                    dev.local.sunwindowdemo.features.shade.ShadeStore.setVolumeOffset(context, value, offset)
                }
                if (enabled) {
                    SliderRow("高度偏移", subtitle = "负值为上移，正值为下移",
                        value = offset, range = -240..240, unit = " dp") { value ->
                        offset = value
                        dev.local.sunwindowdemo.features.shade.ShadeStore.setVolumeOffset(context, enabled, value)
                    }
                }
                Hint("调整后按一次音量键即可看到效果。")
            }
        }
    }
}

/** 互传二级页：复用 Amadeus 的 SettingsPage（壁纸背景 + 顶栏返回 + 底部导航），只嵌入互传内容。 */
@Composable
fun ShareDetail(onBack: () -> Unit) {
    ShellPage("Amadeus share", onBack = onBack) { bottom ->
        Column(Modifier.fillMaxSize().padding(bottom = bottom)) {
            io.github.abjec125.amadeus.share.MainScreen(embedded = true)
        }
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
