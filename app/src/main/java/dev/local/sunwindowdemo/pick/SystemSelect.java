package dev.local.sunwindowdemo.pick;

import android.content.Context;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.WindowManager;

import java.io.BufferedReader;
import java.io.InputStreamReader;

/**
 * 「系统识屏」模式：在【模块自身进程】用 root 模拟——
 *   长按目标 App 图片 → 直接进最近任务 → 在卡片对应位置长按图片 → 弹出系统原生识屏面板。
 *
 * 要点（实测 2026-12-06）：
 *   1. 不需要点「选择」、不需要进选择模式：在普通最近任务卡片上长按图片就能弹面板。
 *   2. 触摸用内核级 sendevent 注入（/dev/input/event7），绕过框架 untrusted-touch 拦截。
 *   3. 不用遮罩：用户要看到进多任务的过程，只要最后弹出原生面板即可。
 *
 * 通过 ConfigProvider.call("trigger_select") 触发，因为目标 App 进程无 root。
 */
final class SystemSelect {
    private static volatile boolean busy;
    private static final String TOUCH_DEV = "/dev/input/event7";

    private SystemSelect() {}

    static boolean isBusy() { return busy; }

    /** 供 ConfigProvider 在模块进程调用。x/y 是目标 App 内的长按坐标。 */
    static void doTrigger(final Context ctx, final float x, final float y, final String pkg) {
        if (busy) return;
        busy = true;
        try {
            DisplayMetrics dm = new DisplayMetrics();
            WindowManager wm = (WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE);
            if (wm != null) wm.getDefaultDisplay().getRealMetrics(dm);
            int w = dm.widthPixels > 0 ? dm.widthPixels : 1200;
            int h = dm.heightPixels > 0 ? dm.heightPixels : 2670;

            // 普通最近任务卡片里，聚焦卡片的 App 画面区域（1200x2670 实测）：
            //   左≈192 上≈336 宽≈807 高≈1749 —— 即整屏缩略图。
            // 把 App 内长按点 (x,y) 线性映射到卡片内位置。
            float cardL = w * 0.160f, cardT = h * 0.126f;
            float cardW = w * 0.6725f, cardH = h * 0.655f;
            int cx = clamp(Math.round(cardL + (x / w) * cardW), 0, w - 1);
            int cy = clamp(Math.round(cardT + (y / h) * cardH), 0, h - 1);

            log("trigger w/h=" + w + "x" + h + " from=" + (int) x + "," + (int) y
                    + " -> card=" + cx + "," + cy + " root=" + ConfigProvider.hasRoot());

            // 0) 确保最近任务聚焦目标 App。若它已在前台，不要 monkey —— monkey 启动的是
            //    LAUNCHER 根 Activity，会把详情页切回列表页，导致卡片缩略图与长按坐标不匹配。
            //    只有目标不在前台时才用 monkey 把它提到前台（避免识别到上一个 App 的卡片）。
            if (pkg != null && pkg.length() > 0 && !isForeground(pkg)) {
                sh("monkey -p " + pkg + " -c android.intent.category.LAUNCHER 1");
                sleep(500);
            }

            // 1) 进最近任务（按键，不受触摸遮挡影响）
            sh("input keyevent 187");
            sleep(700);                                     // 等卡片动画/布局稳定

            // 2) 直接在卡片图片位置长按 → 系统原生识屏面板
            //    内核 sendevent 坐标 ×100（设备触摸轴 0-119999/0-266999）
            kernelLongPress(cx, cy, 600);
            sleep(200);
            // 面板关闭后自动回原应用：pkg 已在 ConfigProvider.call("trigger_select") 里记住，
            // 由 HookMain hook 面板关闭时读回并拉起。
        } catch (Throwable t) {
            log("doTrigger failed: " + t);
        } finally {
            new android.os.Handler(android.os.Looper.getMainLooper())
                    .postDelayed(() -> busy = false, 1500);
        }
    }

    /** 内核级注入一次长按（按住 holdMs 后抬起）。 */
    private static void kernelLongPress(int x, int y, long holdMs) {
        kernelDown(x, y);
        sleep(holdMs);
        kernelUp();
    }

    private static void kernelDown(int x, int y) {
        int tx = x * 100, ty = y * 100;   // 屏幕 1200x2670 → 触摸轴 0-119999/0-266999
        sh("sendevent " + TOUCH_DEV + " 3 47 0;"
                + "sendevent " + TOUCH_DEV + " 3 53 " + tx + ";"
                + "sendevent " + TOUCH_DEV + " 3 54 " + ty + ";"
                + "sendevent " + TOUCH_DEV + " 3 57 1;"
                + "sendevent " + TOUCH_DEV + " 1 330 1;"
                + "sendevent " + TOUCH_DEV + " 0 0 0");
    }

    private static void kernelUp() {
        sh("sendevent " + TOUCH_DEV + " 3 57 -1;"
                + "sendevent " + TOUCH_DEV + " 1 330 0;"
                + "sendevent " + TOUCH_DEV + " 0 0 0");
    }

    /** 目标 App 是否已是前台（避免 monkey 把详情页切回根 Activity）。 */
    private static boolean isForeground(String pkg) {
        try {
            // 2026-12-07 修复：这台 ROM 的 dumpsys 只输出 topResumedActivity，
            // 旧代码只 grep mResumedActivity → 永远判定不在前台 → 每次都跑 monkey
            // 把根 Activity 重新拉起，最近任务卡片错位（识别到微信等上一个 App 的图）。
            Process p = Su.exec(
                    "dumpsys activity activities | grep -E 'topResumedActivity|mResumedActivity' | head -1");
            BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()));
            String line = r.readLine();
            r.close();
            p.waitFor();
            return line != null && line.contains(pkg);
        } catch (Throwable t) {
            return false;
        }
    }

    private static void sh(String cmd) {
        try {
            Process p = Su.exec(cmd);
            p.waitFor();
        } catch (Throwable t) {
            log("exec failed: " + cmd + " -> " + t);
        }
    }

    private static void sleep(long ms) {
        try { Thread.sleep(ms); } catch (Throwable ignored) {}
    }

    private static int clamp(int v, int lo, int hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    private static void log(String s) {
        Log.i("FlymeImgPick", "[SysSelect] " + s);
    }
}
