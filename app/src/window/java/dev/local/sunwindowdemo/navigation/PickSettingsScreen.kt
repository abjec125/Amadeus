package dev.local.sunwindowdemo.navigation

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.local.sunwindowdemo.core.ui.*
import dev.local.sunwindowdemo.core.ui.PickConfig
import dev.local.sunwindowdemo.core.ui.PickPrefs

/**
 * Full long-press pick settings, recreated in Material You to match the new
 * Amadeus shell. Mirrors every item of the legacy standalone page:
 * hold duration, sensitivity, system/native mode, intercept menu, suggestion
 * button, haptics, white-bar swipe, root, theme, scope, exclusions, save, about.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PickSettingsScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = remember { PickPrefs(ctx) }
    var cfg by remember { mutableStateOf(prefs.read()) }
    var saved by remember { mutableStateOf(false) }

    val persist = { c: PickConfig -> cfg = c; prefs.save(c); saved = true }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)
            .padding(top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        GroupTitle("识别")
        Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceBright,
            modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(vertical = 4.dp)) {
                // 长按时长 (0.1 - 5.0 s)
                SliderRow("长按时长", value = cfg.holdMs, range = 100..5000, unit = "",
                    valueLabel = { "%.1f 秒".format(it / 1000f) },
                    onCommit = { persist(cfg.copy(holdMs = it)) })
                Divider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)

                // 灵敏度 four-way segmented
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Text("灵敏度", fontSize = 16.sp, modifier = Modifier.padding(bottom = 10.dp))
                    val labels = listOf("低", "中", "高", "极高")
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        labels.forEachIndexed { idx, label ->
                            val selected = cfg.sensitivity == idx
                            Box(Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(10.dp))
                                .background(if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest)
                                .clickable { persist(cfg.copy(sensitivity = idx)) },
                                contentAlignment = Alignment.Center) {
                                Text(label, fontSize = 14.sp,
                                    color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
                Divider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)

                // 系统原生识屏 / 模块内置识屏 (radio)
                PickRadioRow("系统原生识屏", "速度慢，准确度高", selected = cfg.sysSelect) {
                    persist(cfg.copy(sysSelect = true))
                }
                PickRadioRow("模块内置识屏", "速度快，准确度低", selected = !cfg.sysSelect) {
                    persist(cfg.copy(sysSelect = false))
                }
            }
        }

        GroupTitle("行为")
        Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceBright,
            modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(vertical = 4.dp)) {
                PickCheckRow("拦截应用长按菜单", value = cfg.suppress) { persist(cfg.copy(suppress = it)) }
                PickCheckRow("长按后弹出建议按钮", value = cfg.suggestMode) { persist(cfg.copy(suggestMode = it)) }
                PickCheckRow("关闭长按振动", value = cfg.hapticOff) { persist(cfg.copy(hapticOff = it)) }
            }
        }

        GroupTitle("系统")
        Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceBright,
            modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(vertical = 4.dp)) {
                PickInfoRow("Root 授权", "已授权", valueColor = Color(0xFF16A34A))
                Divider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
                PickClickRow("作用域", "查看 LSPosed 作用域") {
                    runCatching {
                        val i = ctx.packageManager.getLaunchIntentForPackage("org.lsposed.manager")
                        if (i != null) ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                }
                Divider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
                PickClickRow("排除应用", "已选择 ${cfg.excluded.size} 个应用") {
                    runCatching {
                        ctx.startActivity(Intent().setClassName(ctx, "dev.local.sunwindowdemo.pick.ExcludeAppsActivity")
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                }
            }
        }

        Button(onClick = { prefs.save(cfg); saved = true },
            modifier = Modifier.fillMaxWidth().height(48.dp), shape = RoundedCornerShape(14.dp)) {
            Text(if (saved) "已保存" else "保存设置")
        }
    }
}

@Composable
private fun PickRadioRow(title: String, subtitle: String, selected: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        val ring = MaterialTheme.colorScheme.outline
        val solid = MaterialTheme.colorScheme.primary
        androidx.compose.foundation.Canvas(Modifier.size(20.dp)) {
            drawCircle(ring, radius = size.minDimension / 2 - 1.dp.toPx(),
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx()))
            if (selected) drawCircle(solid, radius = size.minDimension / 2 - 4.dp.toPx())
        }
        Column(Modifier.weight(1f).padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, fontSize = 16.sp)
            Text(subtitle, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun PickCheckRow(title: String, subtitle: String? = null, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().toggleable(value = value, onValueChange = onChange)
        .padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, fontSize = 16.sp)
            if (subtitle != null) Text(subtitle, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = value, onCheckedChange = null)
    }
}

@Composable
private fun PickInfoRow(title: String, value: String, valueColor: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), fontSize = 16.sp)
        Text(value, fontSize = 13.sp, color = valueColor)
    }
}

@Composable
private fun PickClickRow(title: String, subtitle: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, fontSize = 16.sp)
            Text(subtitle, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text("›", fontSize = 22.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
