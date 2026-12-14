package dev.local.sunwindowdemo.pick;

import android.app.Activity;
import android.app.Application;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.PopupWindow;

import io.github.libxposed.api.XposedInterface;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * HookMain 的 libxposed 版本。逻辑与 HookMain.java 保持一致，
 * 只是把 XposedHelpers / XC_MethodHook 换成 libxposed API。
 */
public final class HookMainModern {
    private static final String TAG = "FlymeImgPick";

    private static Handler sHandler;
    private static Runnable sPending;
    private static Activity sActivity;
    private static volatile Activity sTopActivity;
    private static float sDownX, sDownY;
    private static int sSlop;
    private static volatile long sSysBusyUntil = 0;
    private static volatile boolean sConsumeNextUp = false;
    private static long sDownWall = 0;
    private static boolean sMovedBeyondSlop = false;
    private static boolean sHeartbeatSent = false;
    private static boolean sInstalled;

    private HookMainModern() {}

    private static Handler handler() {
        if (sHandler == null) sHandler = new Handler(Looper.getMainLooper());
        return sHandler;
    }

    private static void log(String msg) {
        try { android.util.Log.i(TAG, msg); } catch (Throwable ignored) {}
    }

    private static boolean suppressNative() { return Config.enabled() && Config.suppress(); }
    private static boolean systemSelectMode() { return Config.sysSelect(); }
    private static boolean sysBusy() {
        return System.currentTimeMillis() < sSysBusyUntil || SystemSelect.isBusy();
    }

    /** 在目标 App 进程安装全部 hook。loader 用来找 Launcher 的私有类。 */
    public static void install(XposedInterface api, ClassLoader loader, String pkg) {
        if (sInstalled || api == null) return;
        sInstalled = true;
        log("[INIT] modern hooks installed into " + pkg);
        hookAppStart(api);
        hookActivityResume(api);
        hookTouch(api);
        hookViewTouch(api);
        hookLongClickConsume(api);
        hookMenuSuppress(api);
        hookHaptic(api);
        if ("com.android.intentresolver".equals(pkg)
                || "com.google.android.apps.nexuslauncher".equals(pkg)) {
            hookResolverClose(api, loader, pkg);
        }
    }

    // ---------------- hook 安装 ----------------

    private static void hookAppStart(XposedInterface api) {
        try {
            Method m = Application.class.getDeclaredMethod("onCreate");
            api.hook(m).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
                try {
                    Application app = (Application) chain.getThisObject();
                    sHeartbeatSent = false;
                    sendHeartbeat(app);
                } catch (Throwable t) { log("[HB] " + t); }
                return chain.proceed();
            });
        } catch (Throwable t) { log("hook Application.onCreate failed: " + t); }
    }

    private static void hookActivityResume(XposedInterface api) {
        try {
            Method m = Activity.class.getDeclaredMethod("onResume");
            api.hook(m).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
                sTopActivity = (Activity) chain.getThisObject();
                return chain.proceed();
            });
        } catch (Throwable t) { log("hook onResume failed: " + t); }
    }

    private static void hookTouch(XposedInterface api) {
        try {
            Method m = Activity.class.getDeclaredMethod("dispatchTouchEvent", MotionEvent.class);
            api.hook(m).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
                MotionEvent ev = (MotionEvent) chain.getArg(0);
                handleTouch((Activity) chain.getThisObject(), ev, null);
                if (shouldConsumeUp(ev)) return true;
                return chain.proceed();
            });
        } catch (Throwable t) { log("hook Activity.dispatchTouchEvent failed: " + t); }
    }

    private static void hookViewTouch(XposedInterface api) {
        try {
            Method m = View.class.getDeclaredMethod("dispatchTouchEvent", MotionEvent.class);
            api.hook(m).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
                View v = (View) chain.getThisObject();
                MotionEvent ev = (MotionEvent) chain.getArg(0);
                if (v == null) return chain.proceed();
                Activity act = findActivity(v.getContext());
                if (act == null) act = sTopActivity;
                if (act != null) handleTouch(act, ev, v);
                if (shouldConsumeUp(ev)) return true;
                return chain.proceed();
            });
        } catch (Throwable t) { log("hook View.dispatchTouchEvent failed: " + t); }
    }

    private static void hookLongClickConsume(XposedInterface api) {
        boolean done = false;
        try {
            Method m = View.class.getDeclaredMethod("performLongClickInternal",
                    float.class, float.class);
            m.setAccessible(true);
            api.hook(m).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
                if (suppressNative() && (sysBusy() || ImagePicker.isShowing())) return true;
                return chain.proceed();
            });
            done = true;
        } catch (Throwable ignored) {}
        if (!done) {
            try {
                Method m = View.class.getDeclaredMethod("performLongClick");
                api.hook(m).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
                    if (suppressNative() && (sysBusy() || ImagePicker.isShowing())) return true;
                    return chain.proceed();
                });
            } catch (Throwable t) { log("hook performLongClick failed: " + t); }
        }
    }

    private static void hookMenuSuppress(XposedInterface api) {
        try {
            Method m = Dialog.class.getDeclaredMethod("show");
            api.hook(m).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
                if (suppressNative() && sysBusy()) {
                    log("[MENU] suppressed Dialog " + chain.getThisObject().getClass().getName());
                    return null;
                }
                return chain.proceed();
            });
        } catch (Throwable t) { log("[MENU] Dialog.show hook failed: " + t); }

        hookPopup(api, "showAtLocation", View.class, int.class, int.class, int.class);
        hookPopup(api, "showAsDropDown", View.class, int.class, int.class, int.class);
        hookPopup(api, "showAsDropDown", View.class, int.class, int.class);
        hookPopup(api, "showAsDropDown", View.class);
    }

    private static void hookPopup(XposedInterface api, String name, Class<?>... types) {
        try {
            Method m = PopupWindow.class.getDeclaredMethod(name, types);
            api.hook(m).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
                if (suppressNative() && sysBusy()) {
                    log("[MENU] suppressed PopupWindow." + name);
                    return null;
                }
                return chain.proceed();
            });
        } catch (Throwable ignored) {}
    }

    private static void hookHaptic(XposedInterface api) {
        try {
            Method m = View.class.getDeclaredMethod("performHapticFeedback", int.class);
            api.hook(m).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
                if (sysBusy() && Config.hapticOff()) return false;
                return chain.proceed();
            });
        } catch (Throwable ignored) {}
        try {
            Method m = View.class.getDeclaredMethod("performHapticFeedback",
                    int.class, boolean.class);
            api.hook(m).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
                if (sysBusy() && Config.hapticOff()) return false;
                return chain.proceed();
            });
        } catch (Throwable ignored) {}
    }

    private static void hookResolverClose(XposedInterface api, ClassLoader loader, String pkg) {
        if ("com.google.android.apps.nexuslauncher".equals(pkg)) {
            try {
                Class<?> e1 = Class.forName(
                        "com.google.android.apps.miphone.aiai.matchmaker.overview.ui.e1",
                        false, loader);
                Method a = e1.getDeclaredMethod("a");
                a.setAccessible(true);
                api.hook(a).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
                    try {
                        boolean wasShowing = getBoolean(chain.getThisObject(), "u");
                        if (!wasShowing) return chain.proceed();
                        Object ctx = getObject(chain.getThisObject(), "a");
                        if (ctx instanceof Context) returnToApp((Context) ctx);
                    } catch (Throwable ignored) {}
                    return chain.proceed();
                });
                log("[CLOSE] launcher hook installed");
            } catch (Throwable t) { log("[CLOSE] launcher hook failed " + t); }
        } else {
            try {
                Method m = Activity.class.getDeclaredMethod("onDestroy");
                api.hook(m).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
                    Object r = chain.proceed();
                    Activity act = (Activity) chain.getThisObject();
                    log("[CLOSE] resolver " + act.getClass().getName());
                    returnToApp(act);
                    return r;
                });
            } catch (Throwable t) { log("[CLOSE] resolver hook failed " + t); }
        }
    }

    private static boolean getBoolean(Object o, String name) throws Exception {
        Class<?> c = o.getClass();
        while (c != null) {
            try {
                Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                return f.getBoolean(o);
            } catch (NoSuchFieldException e) { c = c.getSuperclass(); }
        }
        return false;
    }

    private static Object getObject(Object o, String name) throws Exception {
        Class<?> c = o.getClass();
        while (c != null) {
            try {
                Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                return f.get(o);
            } catch (NoSuchFieldException e) { c = c.getSuperclass(); }
        }
        return null;
    }

    // ---------------- 触摸状态机 ----------------

    private static boolean shouldConsumeUp(MotionEvent ev) {
        if (ev == null || ev.getActionMasked() != MotionEvent.ACTION_UP) return false;
        if (!sConsumeNextUp) return false;
        sConsumeNextUp = false;
        log("[TOUCH] consume UP");
        return true;
    }

    private static Activity findActivity(Context c) {
        int guard = 0;
        while (c != null && guard++ < 12) {
            if (c instanceof Activity) return (Activity) c;
            if (c instanceof android.content.ContextWrapper) {
                c = ((android.content.ContextWrapper) c).getBaseContext();
            } else break;
        }
        return null;
    }

    private static void sendHeartbeat(Context ctx) {
        if (sHeartbeatSent) return;
        sHeartbeatSent = true;
        try {
            ctx.getContentResolver().call(ConfigProvider.URI, "heartbeat", null, null);
        } catch (Throwable ignored) {}
    }

    private static void handleTouch(Activity activity, MotionEvent ev, View source) {
        if (activity == null || ev == null) return;
        Config.refresh(activity);
        if (!Config.enabled()) { cancelPending(); return; }  // 总开关关闭：识屏触摸逻辑完全不生效
        sendHeartbeat(activity);
        int actionNow = ev.getActionMasked();
        if (skip(activity) && actionNow == MotionEvent.ACTION_DOWN) return;
        if (ev.getPointerCount() != 1) { cancelPending(); return; }
        int action = actionNow;
        if (action == MotionEvent.ACTION_DOWN) {
            cancelPending();
            // 排除屏幕底部导航手势区：上划小窗等系统手势的 DOWN 起点在这里，
            // 若启动长按检测，MOVE 被系统手势拦截后定时器会误触发识屏。
            if (inNavigationGestureZone(activity, ev)) return;
            sActivity = activity;
            sConsumeNextUp = false;
            sDownWall = System.currentTimeMillis();
            sMovedBeyondSlop = false;
            float[] p = coords(ev, source, activity);
            sDownX = p[0];
            sDownY = p[1];
            float[] factors = {1.5f, 2.5f, 4.0f, 6.0f};
            int sen = Config.sensitivity();
            if (sen < 0) sen = 0;
            if (sen > 3) sen = 3;
            sSlop = Math.round(ViewConfiguration.get(activity).getScaledTouchSlop()
                    * factors[sen]);
            int timeout = Config.holdMs();
            if (Config.suggestMode()) {
                sSysBusyUntil = System.currentTimeMillis() + timeout + 8500;
            } else if (systemSelectMode() && suppressNative()) {
                sSysBusyUntil = System.currentTimeMillis() + timeout + 2500;
            }
            sPending = HookMainModern::firePending;
            handler().postDelayed(sPending, timeout);
        } else if (action == MotionEvent.ACTION_MOVE && sPending != null) {
            if (Config.sensitivity() >= 3) return;
            float[] p = coords(ev, source, activity);
            float dx = p[0] - sDownX, dy = p[1] - sDownY;
            if (dx * dx + dy * dy > sSlop * sSlop) {
                sMovedBeyondSlop = true;
                cancelPending();
            }
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            long held = ev.getEventTime() - ev.getDownTime();
            // 滑动（位移超过 slop）时绝不触发识屏，避免与小窗上划手势冲突。
            if (sPending != null && action == MotionEvent.ACTION_UP && !sMovedBeyondSlop
                    && held >= Config.holdMs()) {
                firePending();
            } else if (action == MotionEvent.ACTION_CANCEL && sPending != null
                    && !sMovedBeyondSlop) {
                log("[TOUCH] CANCEL 忽略");
            } else {
                cancelPending();
            }
        }
    }

    /** 判断 DOWN 点是否落在屏幕底部/侧边导航手势区（系统手势栏），避免与小窗上划冲突。 */
    private static boolean inNavigationGestureZone(Activity activity, MotionEvent ev) {
        try {
            android.graphics.Point size = new android.graphics.Point();
            activity.getWindowManager().getDefaultDisplay().getRealSize(size);
            int h = size.y, w = size.x;
            float rawY = ev.getRawY(), rawX = ev.getRawX();
            // 底部手势区约 10% 屏高，左右边缘手势区约 4% 屏宽（导航栏/侧滑返回）。
            float bottomZone = h * 0.10f;
            float edgeZone = w * 0.04f;
            boolean bottom = rawY > h - bottomZone;
            boolean leftEdge = rawX < edgeZone;
            boolean rightEdge = rawX > w - edgeZone;
            if (bottom || leftEdge || rightEdge) {
                log("[TOUCH] DOWN 在导航手势区，忽略 (raw=" + rawX + "," + rawY + ")");
                return true;
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private static float[] coords(MotionEvent ev, View source, Activity activity) {
        if (source == null) return new float[]{ev.getX(), ev.getY()};
        try {
            int[] sl = new int[2];
            source.getLocationOnScreen(sl);
            float sx = sl[0] + ev.getX(), sy = sl[1] + ev.getY();
            View decor = activity.getWindow() == null ? null : activity.getWindow().getDecorView();
            if (decor != null) {
                int[] dl = new int[2];
                decor.getLocationOnScreen(dl);
                return new float[]{sx - dl[0], sy - dl[1]};
            }
            return new float[]{sx, sy};
        } catch (Throwable t) {
            return new float[]{ev.getX(), ev.getY()};
        }
    }

    private static void firePending() {
        Runnable task = sPending;
        Activity act = sActivity;
        float x = sDownX, y = sDownY;
        sPending = null;
        sActivity = null;
        if (task != null) handler().removeCallbacks(task);
        if (act == null || act.isFinishing() || act.isDestroyed()) return;
        if (Config.suggestMode()) sConsumeNextUp = true;
        try {
            if (Config.suggestMode()) sSysBusyUntil = System.currentTimeMillis() + 8500;
            if (systemSelectMode()) {
                if (!Config.suggestMode()) sSysBusyUntil = System.currentTimeMillis() + 3500;
                Bundle args = new Bundle();
                args.putFloat("x", x);
                args.putFloat("y", y);
                args.putString("pkg", act.getPackageName());
                act.getContentResolver().call(ConfigProvider.URI, "trigger_select", null, args);
            } else {
                if (!Config.suggestMode()) sSysBusyUntil = System.currentTimeMillis() + 2500;
                final float fx = x, fy = y;
                final int fslop = sSlop;
                Runnable pick = () -> ImagePicker.onLongPress(act, fx, fy, fslop);
                if (Config.suggestMode()) {
                    SuggestionButton.showOnActivity(act, pick);
                } else {
                    pick.run();
                }
            }
        } catch (Throwable t) { log("long press failed: " + t); }
    }

    private static void cancelPending() {
        if (sPending != null) handler().removeCallbacks(sPending);
        sPending = null;
        sActivity = null;
    }

    private static boolean skip(Activity activity) {
        String pkg = activity.getPackageName();
        if (pkg == null || pkg.equals(Consts.ID)) return true;
        if (Config.isExcluded(pkg)) return true;
        if (pkg.equals("com.android.systemui")) return true;
        if (pkg.equals("com.google.android.apps.nexuslauncher")) return true;
        if (pkg.equals("com.android.launcher3")) return true;
        if (pkg.equals("com.android.intentresolver")) return true;
        return ImagePicker.isShowing();
    }

    /** 面板关闭后拉回原应用并恢复自动旋转。 */
    private static void returnToApp(Context ctx) {
        try {
            Uri uri = Uri.parse("content://io.github.abjec125.amadeus.pickconfig/config");
            Bundle b = ctx.getContentResolver().call(uri, "get_return_pkg", null, null);
            String pkg = b == null ? "" : b.getString("pkg", "");
            try {
                ctx.getContentResolver().call(ConfigProvider.URI, "restore_rotation", null, null);
            } catch (Throwable ignored) {}
            if (pkg != null && pkg.length() > 0) {
                Intent i = ctx.getPackageManager().getLaunchIntentForPackage(pkg);
                if (i != null) {
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                    ctx.startActivity(i);
                    log("[RETURN] -> " + pkg);
                }
            }
        } catch (Throwable t) { log("[RETURN] " + t); }
    }
}
