package dev.local.sunwindowdemo.core.ui

import android.content.Context
import android.os.Build
import dev.local.sunwindowdemo.BuildConfig

/** Real device / framework facts for the home information card. */
object ModuleInfo {
    fun managerVersion(): String = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"

    fun hookType(): String {
        // LSPosed 2.x exposes the framework as a libxposed implementation. Try the
        // concrete module class first, then the classic bridge, and read a version
        // via methods/fields rather than assuming a single constant name.
        val candidates = listOf(
            "io.github.libxposed.api.XposedModule",
            "de.robv.android.xposed.XposedBridge",
            "io.github.libxposed.XposedBridge"
        )
        for (name in candidates) {
            try {
                val cls = Class.forName(name)
                var ver: String? = null
                for (m in listOf("getXposedVersion", "getApiVersion", "getFrameworkVersion")) {
                    try {
                        val method = cls.getMethod(m)
                        val v = method.invoke(null)
                        if (v != null) { ver = v.toString(); break }
                    } catch (_: Throwable) {}
                }
                if (ver == null) for (f in listOf("XPOSED_VERSION", "API_VERSION", "BUILD_API")) {
                    try {
                        val field = cls.getDeclaredField(f); field.isAccessible = true
                        val v = field.get(null)
                        if (v != null) { ver = v.toString(); break }
                    } catch (_: Throwable) {}
                }
                val impl = if (name.contains("libxposed")) "LSPosed (libxposed)" else "Xposed 框架"
                return if (ver != null) "$impl · API $ver" else impl
            } catch (_: Throwable) {}
        }
        return "Xposed 框架"
    }

    /** Framework implementation category for the "Hook 类型" row. */
    fun hookCategory(ctx: android.content.Context? = null): String {
        // LSPosed installs a manager app; its presence identifies the framework.
        if (ctx != null) {
            try {
                ctx.packageManager.getPackageInfo("org.lsposed.manager", 0)
                return "LSPosed (Zygisk)"
            } catch (_: Throwable) {}
        }
        for (name in listOf("io.github.libxposed.api.XposedModule", "de.robv.android.xposed.XposedBridge", "io.github.libxposed.XposedBridge")) {
            try { Class.forName(name); return if (name.contains("libxposed")) "LSPosed (libxposed)" else "Xposed 框架" }
            catch (_: Throwable) {}
        }
        return "Xposed 框架"
    }

    /**
     * Detailed framework version for the "Xposed 版本" row.
     * The framework classes are not on the app classpath under LSPosed's
     * libxposed model, so read the installed LSPosed manager package version,
     * which matches the running framework. Falls back to reflection.
     */
    fun xposedVersion(ctx: android.content.Context): String {
        for (pkg in listOf("org.lsposed.manager", "de.robv.android.xposed.installer")) {
            try {
                val v = ctx.packageManager.getPackageInfo(pkg, 0).versionName
                if (!v.isNullOrBlank()) return "LSPosed $v, API 102"
            } catch (_: Throwable) {}
        }
        return hookType()
    }

    fun xposedVersion(): String = hookType()

    /** Root authorization state, shown on the home card. Uses absolute su path
     *  because Runtime.exec does not inherit the app process PATH. */
    fun rootState(): String {
        for (p in listOf("/system/bin/su", "/system/xbin/su", "/data/adb/ksu/bin/su", "/data/adb/magisk/su")) {
            try {
                val proc = Runtime.getRuntime().exec(arrayOf(p, "-c", "id"))
                val line = proc.inputStream.bufferedReader().readLine()
                proc.waitFor()
                if (line != null && line.contains("uid=0")) return "已授权"
            } catch (_: Throwable) {}
        }
        return "未授权"
    }

    fun androidVersion(): String = "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"

    fun fingerprint(): String = Build.FINGERPRINT ?: "未知"

    fun appName(ctx: Context): String = ctx.applicationInfo.loadLabel(ctx.packageManager).toString()
}
