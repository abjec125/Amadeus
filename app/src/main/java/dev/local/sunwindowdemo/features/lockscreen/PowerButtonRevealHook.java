package dev.local.sunwindowdemo.features.lockscreen;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.Resources;
import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;
import java.io.BufferedReader;
import java.io.FileReader;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.function.Consumer;

/**
 * 修改 PixelOS/AOSP「按电源键亮屏时从电源键位置向外扩散」的揭示动画起点。
 *
 * AOSP Android 12+ 的亮屏动画由 com.android.systemui.statusbar.PowerButtonReveal 实现，
 * 它只有一个字段 powerButtonY —— 竖屏时是扩散圆心的 Y 坐标（电源键在右侧边缘，
 * 圆心 X 固定在屏幕右缘），横屏时语义变为 X。系统在构造时把
 * dimen/physical_power_button_center_screen_location_y（本机 620px）读入该字段。
 *
 * 本 hook 拦截 setRevealAmountOnScrim(float, LightRevealScrim)，在每次动画帧开始时
 * 按配置百分比覆盖 powerButtonY：target = 屏幕长边px * percent / 100。
 * 因为每帧覆盖，改配置后无需重启 SystemUI，下一次亮屏立即生效。
 *
 * 配置来源：/data/local/tmp/lockscreen.conf（与锁屏相机模块共用，chmod 666）
 *   revealEnabled=true|false   是否启用起点覆盖（false=完全跟随系统）
 *   revealPercent=23           起点位置，屏幕长边百分比 0-100（顶部=0，底部=100）
 * 同时支持广播 io.github.abjec125.amadeus.POWER_REVEAL_CONFIG 立即刷新（extra 同 conf 键）。
 */
public final class PowerButtonRevealHook {
    private static final String TAG = "AmadeusPowerReveal";
    public static final String CONF = "/data/local/tmp/lockscreen.conf";
    public static final String CONFIG_ACTION = "io.github.abjec125.amadeus.POWER_REVEAL_CONFIG";
    public static final String EXTRA_ENABLED = "revealEnabled";
    public static final String EXTRA_PERCENT = "revealPercent";
    public static final int DEFAULT_PERCENT = 23; // 620px / 2670px ≈ 23%，接近系统默认电源键位置

    private static volatile boolean enabled;
    private static volatile int percent = DEFAULT_PERCENT;
    private static Field powerButtonYField;
    private static Consumer<String> logger = ignored -> {};
    private static boolean installed, connected;

    private PowerButtonRevealHook() {}

    public static synchronized void install(XposedModule module, ClassLoader loader, Consumer<String> log) {
        if (installed) return;
        installed = true;
        logger = log;
        loadConf();
        try {
            Class<?> reveal = Class.forName("com.android.systemui.statusbar.PowerButtonReveal", false, loader);
            powerButtonYField = reveal.getDeclaredField("powerButtonY");
            powerButtonYField.setAccessible(true);
            Method apply = reveal.getDeclaredMethod("setRevealAmountOnScrim", float.class,
                    Class.forName("com.android.systemui.statusbar.LightRevealScrim", false, loader));
            apply.setAccessible(true);
            module.hook(apply).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        // 每次动画帧重读 conf：设置页写文件后无需广播、无需重启 SystemUI
                        // 即可在下次亮屏生效（广播只是加速通道，不作为唯一依赖）。
                        loadConf();
                        applyStart(chain.getThisObject());
                        return chain.proceed();
                    });
            note("POWER_REVEAL_READY percent=" + percent + " enabled=" + enabled);
        } catch (Throwable failure) {
            installed = false;
            powerButtonYField = null;
            note("POWER_REVEAL_UNAVAILABLE " + failure);
        }
    }

    public static void connect(android.app.Application app) {
        if (connected) return;
        try {
            Context ctx = app.getApplicationContext();
            ctx.registerReceiver(new BroadcastReceiver() {
                @Override public void onReceive(Context c, Intent intent) {
                    loadConf();
                    note("POWER_REVEAL_CONF enabled=" + enabled + " percent=" + percent);
                }
            }, new IntentFilter(CONFIG_ACTION), Context.RECEIVER_EXPORTED);
            connected = true;
            note("POWER_REVEAL_CONNECTED");
        } catch (Throwable failure) {
            note("POWER_REVEAL_CONNECT_FAILED " + failure);
        }
    }

    private static long lastNoteMs;

    private static void applyStart(Object revealInstance) {
        if (!enabled || powerButtonYField == null) return;
        try {
            Resources res = Resources.getSystem();
            int w = res.getDisplayMetrics().widthPixels;
            int h = res.getDisplayMetrics().heightPixels;
            // 竖屏 Y、横屏 X 都对应屏幕长边；用长边保证横竖一致
            float longSide = Math.max(w, h);
            float target = longSide * percent / 100f;
            float current = powerButtonYField.getFloat(revealInstance);
            if (Float.compare(current, target) != 0f) {
                powerButtonYField.setFloat(revealInstance, target);
                long now = System.currentTimeMillis();
                if (now - lastNoteMs > 400) {
                    lastNoteMs = now;
                    note("POWER_REVEAL_APPLIED cur=" + Math.round(current)
                            + " -> target=" + Math.round(target) + " pct=" + percent);
                }
            }
        } catch (Throwable ignored) {}
    }

    private static int clamp(int p) {
        return Math.max(0, Math.min(100, p));
    }

    private static void loadConf() {
        boolean nextEnabled = false;
        int nextPercent = DEFAULT_PERCENT;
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
                    if (k.equals("revealEnabled")) nextEnabled = Boolean.parseBoolean(v);
                    else if (k.equals("revealPercent")) nextPercent = Integer.parseInt(v);
                } catch (Throwable ignored) {}
            }
            r.close();
        } catch (Throwable ignored) { /* no conf = system default */ }
        enabled = nextEnabled;
        percent = clamp(nextPercent);
    }

    private static void note(String message) {
        try { logger.accept(message); } catch (Throwable ignored) {}
    }
}
