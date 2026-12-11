package dev.local.sunwindowdemo.navigation

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.local.sunwindowdemo.core.ui.*
import java.io.File

/**
 * Dock 栏实时毛玻璃设置。读写 /data/local/tmp/dock.conf，
 * 桌面 hook 侧每次绘制热读，保存后下一帧即可生效（无需重启）。
 */
private const val CONF = "/data/local/tmp/dock.conf"

private data class DockCfg(
    var enable: Boolean = true,
    var colorBase: Int = 0x000000,
    var alpha: Int = 30,
    var radius: Int = 40,
    var height: Int = 34,
    var blur: Boolean = true,
    var blurRadius: Int = 18,
    var glass: Boolean = true,
)

private fun readCfg(): DockCfg {
    val c = DockCfg()
    try {
        File(CONF).readLines().forEach { line ->
            val eq = line.indexOf('=')
            if (eq < 0 || line.trim().startsWith("#")) return@forEach
            val k = line.substring(0, eq).trim()
            val v = line.substring(eq + 1).trim()
            when (k) {
                "dockEnable" -> c.enable = v.toBoolean()
                "dockRadius" -> c.radius = v.toFloatOrNull()?.toInt() ?: c.radius
                "dockBlur" -> c.blur = v.toBoolean()
                "dockBlurRadius" -> c.blurRadius = v.toFloatOrNull()?.toInt() ?: c.blurRadius
                "dockGlass" -> c.glass = v.toBoolean()
                "dockHeightRatio" -> c.height = ((v.toFloatOrNull() ?: 0.34f) * 100f + 0.5f).toInt()
            }
            if (k == "dockColor") {
                runCatching {
                    val argb = v.toLong(16).toInt()
                    c.alpha = ((argb ushr 24) and 0xFF) * 100 / 255
                    c.colorBase = argb and 0xFFFFFF
                }
            }
        }
    } catch (_: Throwable) {}
    return c
}

private fun writeCfg(c: DockCfg) {
    val a255 = (c.alpha * 255f / 100f).toInt() and 0xFF
    val argb = (a255 shl 24) or (c.colorBase and 0xFFFFFF)
    val text = buildString {
        append("# Amadeus Dock 栏配置\n")
        append("dockEnable=${c.enable}\n")
        append("dockColor=${"%08X".format(argb)}\n")
        append("dockRadius=${c.radius}\n")
        append("dockTopRatio=0.03\n")
        append("dockHeightRatio=${"%.2f".format(c.height / 100f)}\n")
        append("dockBlur=${c.blur}\n")
        append("dockBlurRadius=${c.blurRadius}\n")
        append("dockGlass=${c.glass}\n")
    }
    try { File(CONF).writeText(text) } catch (_: Throwable) {}
}

@Composable
fun DockSettingsScreen() {
    var cfg by remember { mutableStateOf(readCfg()) }
    fun commit(mutate: DockCfg.() -> Unit) {
        val next = cfg.copy().also(mutate)
        cfg = next
        writeCfg(next)
    }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        GroupTitle("Dock 栏")
        SettingsGroup {
            ToggleRow("启用 Dock 栏", value = cfg.enable) { commit { enable = it } }
        }
        GroupTitle("外观")
        SettingsGroup {
            SliderRow("托盘高度", value = cfg.height, range = 16..50, unit = "%") {
                commit { height = it }
            }
            SliderRow("圆角", value = cfg.radius, range = 0..80, unit = " dp") {
                commit { radius = it }
            }
            SliderRow("不透明度", value = cfg.alpha, range = 0..80, unit = "%") {
                commit { alpha = it }
            }
        }
        GroupTitle("效果")
        SettingsGroup {
            ToggleRow("高斯模糊（实时）", "壁纸滚动时模糊实时跟随", value = cfg.blur) {
                commit { blur = it }
            }
            SliderRow("模糊半径", value = cfg.blurRadius, range = 0..40, unit = " dp",
                allowedRange = if (cfg.blur) 0..40 else 0..0) {
                commit { blurRadius = it }
            }
            ToggleRow("液态玻璃", "顶部高光 + 边缘描边", value = cfg.glass) {
                commit { glass = it }
            }
        }
        GroupTitle("颜色")
        SettingsGroup {
            val names = listOf("黑", "深灰", "白", "蓝", "紫")
            val colors = listOf(0x000000, 0x212121, 0xFFFFFF, 0x2196F3, 0x6750A4)
            names.indices.forEach { i ->
                val selected = cfg.colorBase == colors[i]
                SettingRow(names[i], if (selected) "已选择" else null,
                    onClick = { commit { colorBase = colors[i] } })
            }
        }
    }
}
