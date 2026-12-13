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

private const val DRAWER_CONF = "/data/local/tmp/drawer.conf"

private fun readConfMap(): LinkedHashMap<String, String> {
    val map = LinkedHashMap<String, String>()
    try {
        File(DRAWER_CONF).readLines().forEach { line ->
            val t = line.trim()
            if (t.isEmpty() || t.startsWith("#")) return@forEach
            val i = t.indexOf('=')
            if (i > 0) map[t.substring(0, i).trim()] = t.substring(i + 1).trim()
        }
    } catch (_: Throwable) {}
    return map
}

private fun readConf(key: String, default: Boolean): Boolean =
    readConfMap()[key]?.toBoolean() ?: default

private fun writeConf(key: String, value: Boolean) {
    val map = readConfMap()
    val out = LinkedHashMap<String, String>(map)
    out["enabled"] = (map["enabled"] ?: "true")
    out["longedit"] = (map["longedit"] ?: "true")
    out["columns"] = (map["columns"] ?: "4")
    out["rows"] = (map["rows"] ?: "5")
    out[key] = value.toString()
    val text = buildString {
        append("# Amadeus 桌面配置\n")
        out.forEach { (k, v) -> append(k).append('=').append(v).append('\n') }
    }
    try { File(DRAWER_CONF).writeText(text) } catch (_: Throwable) {}
}

@Composable
fun DrawerSettingsScreen() {
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(readConf("enabled", false)) }
    var longEdit by remember { mutableStateOf(readConf("longedit", true)) }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        GroupTitle("桌面")
        SettingsGroup {
            ToggleRow("关闭抽屉模式", value = enabled) {
                enabled = it
                writeConf("enabled", it)
                toastRestart(context)
            }
            ToggleRow("长按编辑", value = longEdit) {
                longEdit = it
                writeConf("longedit", it)
                toastRestart(context)
            }
        }
    }
}
