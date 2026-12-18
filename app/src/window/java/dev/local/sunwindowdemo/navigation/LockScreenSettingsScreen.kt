package dev.local.sunwindowdemo.navigation

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.local.sunwindowdemo.core.ui.*
import java.io.File

private const val LOCKSCREEN_CONF = "/data/local/tmp/lockscreen.conf"

private fun readLockConf(): LinkedHashMap<String, String> {
    val map = LinkedHashMap<String, String>()
    try {
        File(LOCKSCREEN_CONF).readLines().forEach { line ->
            val t = line.trim()
            if (t.isEmpty() || t.startsWith("#")) return@forEach
            val i = t.indexOf('=')
            if (i > 0) map[t.substring(0, i).trim()] = t.substring(i + 1).trim()
        }
    } catch (_: Throwable) {}
    return map
}

private fun readLockConf(key: String, default: Boolean): Boolean =
    readLockConf()[key]?.toBoolean() ?: default

private fun writeLockConf(key: String, value: Boolean) {
    val map = readLockConf()
    map[key] = value.toString()
    val sb = StringBuilder("# Amadeus 锁屏相机配置\n")
    map.forEach { (k, v) -> sb.append(k).append('=').append(v).append('\n') }
    try {
        val f = File(LOCKSCREEN_CONF)
        f.writeText(sb.toString())
        // 与其他 *.conf 保持一致：必须 666，否则 hook 进程(不同 uid)读得到但重试写入会失败
        try { Runtime.getRuntime().exec(arrayOf("chmod", "666", LOCKSCREEN_CONF)).waitFor() } catch (_: Throwable) {}
    } catch (_: Throwable) {}
}

// ---- 电源键亮屏动画起点（纯追加，不影响上方锁屏相机原有逻辑）----
private fun readLockConf(key: String, default: Int): Int =
    readLockConf()[key]?.toIntOrNull() ?: default

private fun writeLockConfInt(key: String, value: Int) {
    val map = readLockConf()
    map[key] = value.toString()
    val sb = StringBuilder("# Amadeus 锁屏相机配置\n")
    map.forEach { (k, v) -> sb.append(k).append('=').append(v).append('\n') }
    try {
        val f = File(LOCKSCREEN_CONF)
        f.writeText(sb.toString())
        try { Runtime.getRuntime().exec(arrayOf("chmod", "666", LOCKSCREEN_CONF)).waitFor() } catch (_: Throwable) {}
    } catch (_: Throwable) {}
}

private fun pushRevealConf(context: android.content.Context, enabled: Boolean, percent: Int) {
    try {
        context.sendBroadcast(
            android.content.Intent("io.github.abjec125.amadeus.POWER_REVEAL_CONFIG")
                .setPackage("com.android.systemui")
                .putExtra("revealEnabled", enabled)
                .putExtra("revealPercent", percent)
        )
    } catch (_: Throwable) {}
}

/** 动画起点预览：画一个竖屏手机轮廓，在长边对应百分比处标出扩散原点与扩散波纹。 */
@Composable
private fun RevealOriginPreview(percent: Int) {
    val primary = MaterialTheme.colorScheme.primary
    val outline = MaterialTheme.colorScheme.outlineVariant
    val surface = MaterialTheme.colorScheme.surfaceBright
    val onSurface = MaterialTheme.colorScheme.onSurface
    val w = 132.dp
    val h = 264.dp
    Box(Modifier.size(w, h).clip(RoundedCornerShape(18.dp)).background(surface),
        contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val pw = size.width
            val ph = size.height
            val pad = 14.dp.toPx()
            // 手机屏幕轮廓（竖屏）
            drawRoundRect(
                color = outline,
                topLeft = Offset(pad, pad),
                size = Size(pw - pad * 2, ph - pad * 2),
                cornerRadius = CornerRadius(10.dp.toPx()),
                style = Stroke(width = 1.5.dp.toPx())
            )
            // 起点：竖屏时长边=高，X 固定在右侧（电源键侧），Y = percent% 高度
            val cx = pw - pad - 2.dp.toPx()
            val cy = pad + (ph - pad * 2) * (percent / 100f)
            // 扩散波纹（从起点向外）
            for (i in 3 downTo 1) {
                drawCircle(
                    color = primary.copy(alpha = 0.12f * (4 - i)),
                    radius = (10.dp.toPx()) * i,
                    center = Offset(cx, cy)
                )
            }
            // 原点实心点
            drawCircle(color = primary, radius = 6.dp.toPx(), center = Offset(cx, cy))
            drawCircle(color = surface, radius = 2.dp.toPx(), center = Offset(cx, cy))
        }
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text("起点位置：$percent%（距屏幕顶部）", style = MaterialTheme.typography.bodyMedium)
        Text("0%=顶部 · 100%=底部 · 默认23%=电源键原位",
            style = MaterialTheme.typography.bodySmall, color = onSurface.copy(0.6f))
    }
}

@Composable
private fun RevealPreviewDialog(percent: Int, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("知道了") } },
        title = { Text("亮屏动画起点预览") },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                RevealOriginPreview(percent)
            }
        }
    )
}

@Composable
fun LockScreenSettingsScreen() {
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(readLockConf("enabled", false)) }
    var longPress by remember { mutableStateOf(readLockConf("longPress", true)) }
    var revealEnabled by remember { mutableStateOf(readLockConf("revealEnabled", false)) }
    var revealPercent by remember { mutableStateOf(readLockConf("revealPercent", 23)) }
    var showPreview by remember { mutableStateOf(false) }
    if (showPreview) RevealPreviewDialog(revealPercent) { showPreview = false }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        GroupTitle("锁屏快捷方式")
        SettingsGroup {
            ToggleRow("覆盖系统触发方式", value = enabled) {
                enabled = it
                writeLockConf("enabled", it)
                toastRestart(context)
            }
            ToggleRow("长按触发（关闭则点一下直接开）", value = longPress, enabled = enabled) {
                longPress = it
                writeLockConf("longPress", it)
                toastRestart(context)
            }
        }
        // ==== 以下为新增：电源键亮屏动画起点 ====
        GroupTitle("亮屏动画")
        SettingsGroup {
            ToggleRow("自定义电源键亮屏位置", "改变从电源键向外扩散动画的起点", revealEnabled) {
                revealEnabled = it
                writeLockConf("revealEnabled", it)
                pushRevealConf(context, it, revealPercent)
            }
        }
        SliderRow(
            title = "扩散起点位置",
            subtitle = "屏幕长边百分比（顶部0 / 底部100）",
            value = revealPercent,
            range = 0..100,
            unit = "%",
            valueLabel = { "$it%" }
        ) { p ->
            revealPercent = p
            writeLockConfInt("revealPercent", p)
            pushRevealConf(context, revealEnabled, p)
        }
        Spacer(Modifier.padding(top = 2.dp))
        SettingsGroup {
            SettingRow(title = "预览动画起点", subtitle = "查看当前起点在屏幕上的位置",
                onClick = { showPreview = true },
                trailing = {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null,
                        Modifier.size(24.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                })
        }
        Hint("改完按电源键熄屏再亮屏即可看到新起点，无需重启。")
    }
}
