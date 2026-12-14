package dev.local.sunwindowdemo.scope

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import dev.local.sunwindowdemo.core.RootCommand
import java.io.File

/** 读取 LSPosed 数据库中本模块勾选的作用域数量。root 复制 db 后用只读方式查询。 */
object LsposedScopeCount {
    private const val MODULE_PKG = "io.github.abjec125.amadeus"

    fun read(context: Context): Int? = runCatching {
        val dir = File(context.filesDir, "lspd")
        if (!dir.exists()) dir.mkdirs()
        val dbFile = File(dir, "modules_config.db")
        // 连同 -wal/-shm 一起复制，避免漏掉未 checkpoint 的改动。
        val cmd = buildString {
            append("cp /data/adb/lspd/config/modules_config.db '${dbFile.absolutePath}' 2>/dev/null; ")
            append("cp /data/adb/lspd/config/modules_config.db-wal '${dbFile.absolutePath}-wal' 2>/dev/null; ")
            append("cp /data/adb/lspd/config/modules_config.db-shm '${dbFile.absolutePath}-shm' 2>/dev/null; ")
            append("chmod 666 '${dbFile.absolutePath}' '${dbFile.absolutePath}-wal' '${dbFile.absolutePath}-shm' 2>/dev/null; ")
            append("test -s '${dbFile.absolutePath}' && echo ok")
        }
        val out = RootCommand.run(context, cmd, 12)
        if (!out.contains("ok")) return@runCatching null
        val db = SQLiteDatabase.openDatabase(dbFile.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
        try {
            // 识屏作用域：排除框架级推荐项（android / system / systemui），只统计真正的应用作用域。
            val excluded = listOf(
                "android", "system", "com.android.systemui",
                "com.google.android.apps.nexuslauncher", "com.android.launcher3",
                "com.android.settings", "com.android.phone",
            )
            val placeholders = excluded.joinToString(",") { "?" }
            val args = (listOf(MODULE_PKG) + excluded).toTypedArray()
            val cursor = db.rawQuery(
                "select count(*) from scope where module_pkg_name=? and user_id=0 and app_pkg_name not in ($placeholders)",
                args,
            )
            cursor.use { if (it.moveToFirst()) it.getInt(0) else null }
        } finally {
            db.close()
        }
    }.getOrNull()
}
