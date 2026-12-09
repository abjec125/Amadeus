package dev.local.sunwindowdemo.pick;

import io.github.libxposed.api.XposedModule;

/**
 * 长按识屏入口（功能合并进补全工程的独立模块）。
 *
 * 只负责在目标 App 进程安装识屏 hook；小窗逻辑由补全工程自己的
 * SunWindowModule / LauncherGuard / BackBridge 负责，互不干扰。
 */
public final class PickModule extends XposedModule {
    private boolean eligible;

    @Override
    public void onModuleLoaded(ModuleLoadedParam p) {
        eligible = !p.isSystemServer();
        note("PICK_MODULE_LOADED process=" + p.getProcessName() + " eligible=" + eligible);
    }

    @Override
    public void onPackageLoaded(PackageLoadedParam p) {
        if (!eligible) return;
        String pkg = p.getPackageName();
        // 跳过模块自身、系统进程（识屏只针对普通 App 的长按图片）
        if (pkg == null || Consts.ID.equals(pkg)
                || "android".equals(pkg)
                || "com.android.systemui".equals(pkg)) return;
        try {
            HookMainModern.install(this, p.getDefaultClassLoader(), pkg);
            note("PICK_HOOKS_INSTALLED " + pkg);
        } catch (Throwable t) {
            note("PICK_HOOKS_FAILED " + pkg + " " + android.util.Log.getStackTraceString(t));
        }
    }

    private void note(String msg) {
        try { android.util.Log.i("AmadeusPick", msg); } catch (Throwable ignored) {}
        try { log(4, "AmadeusPick", msg); } catch (Throwable ignored) {}
    }
}
