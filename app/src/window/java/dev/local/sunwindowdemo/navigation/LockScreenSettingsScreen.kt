package dev.local.sunwindowdemo.navigation

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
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

@Composable
fun LockScreenSettingsScreen() {
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(readLockConf("enabled", false)) }
    var longPress by remember { mutableStateOf(readLockConf("longPress", true)) }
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
    }
}
