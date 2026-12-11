@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package dev.local.sunwindowdemo.home

import android.content.pm.ApplicationInfo
import android.widget.Toast
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import dev.local.sunwindowdemo.core.LauncherTargets
import dev.local.sunwindowdemo.core.RootCommand
import dev.local.sunwindowdemo.core.ui.SettingsMenu
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class RestartKind(val label: String) {
    Recovery("重启到 Recovery"),
    Fastboot("重启到 Fastboot"),
    Soft("软重启（Zygote）"),
    Normal("正常重启"),
    Scope("作用域重启（桌面 + SystemUI）"),
}

/** 主页右上角重启菜单：recovery / fastboot / 软重启 / 正常重启 / 作用域重启。 */
@Composable
fun AmadeusRestartMenu() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var expanded by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }

    fun execute(kind: RestartKind) {
        if (busy) return
        busy = true
        expanded = false
        scope.launch {
            val message = withContext(Dispatchers.IO) {
                try {
                    if (!RootCommand.requestRoot(context)) return@withContext "未获得 Root 权限"
                    when (kind) {
                        RestartKind.Recovery -> RootCommand.run(context, "reboot recovery", 6)
                        RestartKind.Fastboot -> RootCommand.run(context, "reboot bootloader", 6)
                        RestartKind.Soft -> RootCommand.run(context, "setprop ctl.restart zygote", 15)
                        RestartKind.Normal -> RootCommand.run(context, "reboot", 6)
                        RestartKind.Scope -> {
                            val commands = buildList {
                                LauncherTargets.home(context)?.let { pkg ->
                                    runCatching {
                                        val app = context.packageManager.getApplicationInfo(pkg, 0)
                                        check(app.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0)
                                        add(hostRestartScript(pkg, app.uid))
                                    }
                                }
                                runCatching {
                                    val app = context.packageManager.getApplicationInfo("com.android.systemui", 0)
                                    add(hostRestartScript("com.android.systemui", app.uid))
                                }
                            }
                            if (commands.isEmpty()) return@withContext "未找到可重启的作用域宿主"
                            RootCommand.run(context, commands.joinToString("\n"))
                        }
                    }
                    "已发送：${kind.label}"
                } catch (e: Exception) {
                    // reboot 类命令会让 shell 随设备重启而中断，属正常现象。
                    if (kind == RestartKind.Recovery || kind == RestartKind.Fastboot || kind == RestartKind.Normal)
                        "已发送：${kind.label}"
                    else
                        "${kind.label}失败：${e.message ?: "未知错误"}"
                }
            }
            runCatching { Toast.makeText(context, message, Toast.LENGTH_LONG).show() }
            busy = false
        }
    }

    Box {
        IconButton(enabled = !busy, onClick = { expanded = true }) {
            Icon(Icons.Default.MoreVert, contentDescription = "重启选项")
        }
        SettingsMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            RestartKind.entries.forEach { kind ->
                DropdownMenuItem(
                    text = { Text(kind.label) },
                    onClick = { execute(kind) },
                )
            }
        }
    }
}
