package dev.local.sunwindowdemo.features.drawer;

import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.Method;
import android.view.View;
import android.view.ViewGroup;

/**
 * Amadeus 全铺桌面（iOS 式）：app 网格常驻铺满桌面，左右滑动翻页。
 * 作用域 = nexuslauncher / launcher3。
 * 不改动 Launcher 原生 model/binder：在 DragLayer 上挂自建 app 网格覆盖层，
 * 打开时自己的 View 消费触摸（翻页/点击 app），关闭时触摸原样透传给 Launcher。
 */
public final class DrawerModule extends XposedModule {
    private static final String TAG = "AmadeusDrawer";
    private boolean eligible, attempted;
    private DrawerRootView rootView;
    private long lastConfMod = -1;
    private boolean lastEnabled = false;

    @Override
    public void onModuleLoaded(ModuleLoadedParam p) {
        eligible = !p.isSystemServer()
                && ("com.google.android.apps.nexuslauncher".equals(p.getProcessName())
                    || "com.android.launcher3".equals(p.getProcessName()));
        note("MODULE_LOADED " + p.getProcessName() + " eligible=" + eligible);
    }

    @Override
    public synchronized void onPackageLoaded(PackageLoadedParam p) {
        if (!eligible || attempted) return;
        String pkg = p.getPackageName();
        if (!"com.google.android.apps.nexuslauncher".equals(pkg)
                && !"com.android.launcher3".equals(pkg)) return;
        attempted = true;
        ClassLoader cl = p.getDefaultClassLoader();
        try {
            Class<?> dragLayer = Class.forName("com.android.launcher3.dragndrop.DragLayer", false, cl);

            // 挂覆盖层：hook DragLayer.dispatchDraw + 热读配置
            Method dispatchDraw = null;
            for (Method m : dragLayer.getMethods()) {
                if ("dispatchDraw".equals(m.getName()) && m.getParameterCount() == 1
                        && m.getParameterTypes()[0].getName().equals("android.graphics.Canvas")) {
                    dispatchDraw = m; break;
                }
            }
            if (dispatchDraw == null) { note("NO dispatchDraw"); return; }
            dispatchDraw.setAccessible(true);
            hook(dispatchDraw).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
                try {
                    View self = (View) chain.getThisObject();
                    if (rootView == null || rootView.getParent() != self) attachRoot((ViewGroup) self);
                    syncConfig();
                } catch (Throwable t) { note("draw hook err " + t); }
                return chain.proceed();
            });

            // 开启时拦截 DragLayer 触摸：翻页/点击 app 自己处理，避免 Launcher 手势抢走。
            Method dispatchTouch = null;
            for (Method m : dragLayer.getMethods()) {
                if ("dispatchTouchEvent".equals(m.getName()) && m.getParameterCount() == 1
                        && m.getParameterTypes()[0].getName().equals("android.view.MotionEvent")) {
                    dispatchTouch = m; break;
                }
            }
            if (dispatchTouch != null) {
                dispatchTouch.setAccessible(true);
                hook(dispatchTouch).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
                    try {
                        if (rootView != null && rootView.isActive()) {
                            android.view.MotionEvent ev = (android.view.MotionEvent) chain.getArg(0);
                            if (rootView.onDrawerTouch(ev)) return true;   // 消费
                        }
                    } catch (Throwable t) { note("touch hook err " + t); }
                    return chain.proceed();
                });
                note("TOUCH hook installed");
            } else note("NO dispatchTouchEvent");

            note("READY fullscreen-desk enabled=" + DrawerConfig.read().enabled);
        } catch (Throwable e) { note("HOOK_FAILED " + e); }
    }

    private void attachRoot(ViewGroup dragLayer) {
        rootView = new DrawerRootView(dragLayer.getContext());
        dragLayer.addView(rootView, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        applyConfig();
        note("ROOT attached");
    }

    private void syncConfig() {
        if (rootView == null) return;
        try {
            java.io.File f = new java.io.File(DrawerConfig.CONF);
            long mt = f.exists() ? f.lastModified() : -1;
            boolean enabled = DrawerConfig.read().enabled;
            if (mt != lastConfMod || enabled != lastEnabled) {
                lastConfMod = mt; lastEnabled = enabled;
                applyConfig();
            }
        } catch (Throwable ignored) {}
    }

    private void applyConfig() {
        if (rootView == null) return;
        DrawerConfig c = DrawerConfig.read();
        rootView.setConfig(c);
        if (c.enabled) rootView.show();
        else rootView.hide();
        lastEnabled = c.enabled;
        note("APPLY enabled=" + c.enabled + " cols=" + c.columns + " rows=" + c.rows);
    }

    private void note(String s) { try { log(4, TAG, s); } catch (Throwable ignored) {} }
}
