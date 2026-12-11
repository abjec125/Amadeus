package dev.local.sunwindowdemo.navigation

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.local.sunwindowdemo.core.ui.*
import java.io.File

/**
 * 多任务设置：把"全部清除"按钮移到底部。
 * 读写 /data/local/tmp/recents.conf，桌面 hook 每帧热读，保存后立即生效。
 */
private const val RECENTS_CONF = "/data/local/tmp/recents.conf"

private data class RecentsCfg(
    var enabled: Boolean = true,      // 功能总开关
    var useNative: Boolean = false,   // false=只留底部代理按钮；true=保留系统原生按钮(右划显示)+底部按钮并存
    var clearBottom: Boolean = true,
    var bottomMargin: Int = 150,
    var alwaysShow: Boolean = true,
    var centerX: Boolean = true,
    var buttonText: String = "全部清除",
    var buttonWidth: Int = 0,      // 0 = 自适应
    var buttonHeight: Int = 36,
    var buttonBlur: Boolean = true,
    var buttonBlurRadius: Int = 20,
)

private fun readRecentsCfg(): RecentsCfg {
    val c = RecentsCfg()
    try {
        File(RECENTS_CONF).readLines().forEach { line ->
            val eq = line.indexOf('=')
            if (eq < 0 || line.trim().startsWith("#")) return@forEach
            when (line.substring(0, eq).trim()) {
                "enabled" -> c.enabled = line.substring(eq + 1).trim().toBoolean()
                "useNative" -> c.useNative = line.substring(eq + 1).trim().toBoolean()
                "clearBottom" -> c.clearBottom = line.substring(eq + 1).trim().toBoolean()
                "bottomMargin" -> c.bottomMargin = (line.substring(eq + 1).trim().toFloatOrNull() ?: 150f).toInt()
                "alwaysShow" -> c.alwaysShow = line.substring(eq + 1).trim().toBoolean()
                "centerX" -> c.centerX = line.substring(eq + 1).trim().toBoolean()
                "buttonText" -> c.buttonText = line.substring(eq + 1).trim()
                "buttonWidth" -> c.buttonWidth = (line.substring(eq + 1).trim().toFloatOrNull() ?: 0f).toInt()
                "buttonHeight" -> c.buttonHeight = (line.substring(eq + 1).trim().toFloatOrNull() ?: 36f).toInt()
                "buttonBlur" -> c.buttonBlur = line.substring(eq + 1).trim().toBoolean()
                "buttonBlurRadius" -> c.buttonBlurRadius = (line.substring(eq + 1).trim().toFloatOrNull() ?: 20f).toInt()
            }
        }
    } catch (_: Throwable) {}
    return c
}

private fun writeRecentsCfg(c: RecentsCfg) {
    val text = "# Amadeus 多任务配置\nenabled=${c.enabled}\nuseNative=${c.useNative}\nclearBottom=${c.clearBottom}\nbottomMargin=${c.bottomMargin}\nalwaysShow=${c.alwaysShow}\ncenterX=${c.centerX}\nbuttonText=${c.buttonText}\nbuttonWidth=${c.buttonWidth}\nbuttonHeight=${c.buttonHeight}\nbuttonBlur=${c.buttonBlur}\nbuttonBlurRadius=${c.buttonBlurRadius}\n"
    try { File(RECENTS_CONF).writeText(text) } catch (_: Throwable) {}
}

@Composable
fun RecentsSettingsScreen() {
    var cfg by remember { mutableStateOf(readRecentsCfg()) }
    fun commit(mutate: RecentsCfg.() -> Unit) {
        val next = cfg.copy().also(mutate)
        cfg = next
        writeRecentsCfg(next)
    }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        GroupTitle("全部清除按钮")
        SettingsGroup {
            ToggleRow("启用多任务", value = cfg.enabled) {
                commit { enabled = it }
            }
            ToggleRow("保留系统清除按钮", value = cfg.useNative) {
                commit { useNative = it }
            }
            ToggleRow("移到底部", "把卡片堆里的全部清除按钮固定到屏幕底部", value = cfg.clearBottom) {
                commit { clearBottom = it }
            }
            ToggleRow("常驻显示", "不用右划，按钮一直显示", value = cfg.alwaysShow) {
                commit { alwaysShow = it }
            }
            ToggleRow("水平居中", value = cfg.centerX) {
                commit { centerX = it }
            }
        }
        Hint("底部常驻按钮的文字/大小/模糊在两种模式下都可自定义")
        GroupTitle("位置")
        SettingsGroup {
            SliderRow("距底部距离", value = cfg.bottomMargin, range = 40..220, unit = " dp",
                allowedRange = if (cfg.clearBottom) 40..220 else 40..40) {
                commit { bottomMargin = it }
            }
        }
        GroupTitle("按钮文本")
        SettingsGroup {
            OutlinedTextField(
                value = cfg.buttonText,
                onValueChange = { if (it.length <= 12) commit { buttonText = it } },
                label = { Text("按钮上显示的文字") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
        Hint("改完自动生效，留空则恢复默认「全部清除」")
        GroupTitle("按钮大小")
        SettingsGroup {
            SliderRow("宽度", subtitle = "0 = 按文字自适应", value = cfg.buttonWidth, range = 0..240, unit = " dp") {
                commit { buttonWidth = it }
            }
            SliderRow("高度", value = cfg.buttonHeight, range = 24..64, unit = " dp") {
                commit { buttonHeight = it }
            }
        }
        GroupTitle("毛玻璃")
        SettingsGroup {
            ToggleRow("模糊背景", "按钮背后实时毛玻璃", value = cfg.buttonBlur) {
                commit { buttonBlur = it }
            }
            SliderRow("模糊半径", value = cfg.buttonBlurRadius, range = 4..40, unit = " dp",
                allowedRange = if (cfg.buttonBlur) 4..40 else 4..4) {
                commit { buttonBlurRadius = it }
            }
        }
    }
}
