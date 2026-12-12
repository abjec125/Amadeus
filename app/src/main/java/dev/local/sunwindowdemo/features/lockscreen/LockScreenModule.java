package dev.local.sunwindowdemo.features.lockscreen;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;
import java.lang.reflect.*;
import java.io.*;

/**
 * Amadeus 锁屏相机快捷方式触发模式切换。
 *
 * PixelOS/AOSP 的锁屏右下角相机磁贴由
 * KeyguardQuickAffordanceInteractor.useLongPress() 决定"长按放大触发"还是"点一下直接开"，
 * 其值来自一个 combine lambda（KeyguardQuickAffordanceInteractor$useLongPress$1）
 * 对 (docked, accessibilityFiltered, anyPointerDevice) 取反。
 *
 * 本模块直接 hook 该 lambda 的 invokeSuspend（返回最终 Boolean），按配置强制覆盖返回值，
 * 从而在设置里提供一个确定的开关，而不依赖"是否连了鼠标/开了 TalkBack/Docked"这种隐性条件。
 *
 * 配置 /data/local/tmp/lockscreen.conf：
 *   enabled=true|false       是否启用覆盖（false=完全跟随系统原逻辑）
 *   longPress=true|false     true=强制长按模式；false=强制点一下直接开
 */
public final class LockScreenModule extends XposedModule {
    private static final String TAG = "AmadeusLockScreen";
    static final String CONF = "/data/local/tmp/lockscreen.conf";

    private boolean eligible, attempted;
    private boolean enabled = false;      // 默认关闭：不干预系统原生行为
    private boolean longPress = true;     // 默认长按（与系统当前表现一致）

    @Override public void onModuleLoaded(ModuleLoadedParam p) {
        eligible = !p.isSystemServer() && "com.android.systemui".equals(p.getProcessName());
        note("MODULE_LOADED " + p.getProcessName() + " eligible=" + eligible);
    }

    @Override public synchronized void onPackageLoaded(PackageLoadedParam p) {
        if (!eligible || attempted) return;
        if (!"com.android.systemui".equals(p.getPackageName())) return;
        attempted = true;
        loadConf();
        ClassLoader cl = p.getDefaultClassLoader();
        try {
            Class<?> lambda = Class.forName(
                    "com.android.systemui.keyguard.domain.interactor.KeyguardQuickAffordanceInteractor$useLongPress$1",
                    false, cl);
            Method invokeSuspend = null;
            for (Method m : lambda.getDeclaredMethods()) {
                if ("invokeSuspend".equals(m.getName()) && m.getParameterCount() == 1
                        && m.getReturnType() == Object.class) {
                    invokeSuspend = m; break;
                }
            }
            if (invokeSuspend == null) { note("NO invokeSuspend"); return; }
            invokeSuspend.setAccessible(true);
            final Method target = invokeSuspend;
            hook(target).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
                Object result = chain.proceed();
                try {
                    loadConf();
                    if (!enabled) return result;              // 未启用：完全跟随系统
                    if (!(result instanceof Boolean)) return result;
                    return Boolean.valueOf(longPress);       // 强制覆盖
                } catch (Throwable t) {
                    return result;
                }
            });
            note("READY lockscreen hook=true enabled=" + enabled + " longPress=" + longPress);
        } catch (Throwable e) {
            note("HOOK_FAILED " + e);
        }
    }

    private void loadConf() {
        // 每次调用都实时读文件：配置由设置 App 写入，mtime 可能是秒级精度，
        // 用 mtime 缓存会漏掉"关掉开关"这类修改（用户反馈关掉重启作用域不生效）。
        boolean prevEnabled = enabled, prevLong = longPress;
        boolean nextEnabled = false, nextLong = true;
        try {
            BufferedReader r = new BufferedReader(new FileReader(CONF));
            String line;
            while ((line = r.readLine()) != null) {
                line = line.trim();
                if (line.isEmpty() || line.startsWith("#")) continue;
                int eq = line.indexOf('=');
                if (eq < 0) continue;
                String k = line.substring(0, eq).trim(), v = line.substring(eq + 1).trim();
                try {
                    if (k.equals("enabled")) nextEnabled = Boolean.parseBoolean(v);
                    else if (k.equals("longPress")) nextLong = Boolean.parseBoolean(v);
                } catch (Throwable ignored) {}
            }
            r.close();
        } catch (Throwable e) { /* no conf = system default */ }
        enabled = nextEnabled;
        longPress = nextLong;
        if (prevEnabled != enabled || prevLong != longPress)
            note("CONF enabled=" + enabled + " longPress=" + longPress);
    }

    private void note(String s) { try { log(4, TAG, s); } catch (Throwable ignored) {} }
}
