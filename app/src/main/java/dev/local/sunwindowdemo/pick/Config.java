package dev.local.sunwindowdemo.pick;

import android.content.Context;
import android.database.Cursor;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/**
 * 跨进程配置读取：通过模块的 ConfigProvider（运行在模块自身进程）读配置。
 * hook 运行在目标 App 进程，UID 不同且无 root，直接读 shared_prefs 或 su 都不可行。
 * 用 ContentProvider 是绕开 SELinux / UID 隔离的标准方式。
 */
final class Config {
    private static volatile long lastRead = 0;
    private static volatile boolean enabled = true;
    private static volatile int hold = 500;
    private static volatile boolean sysSelect = true;
    private static volatile boolean suppress = true;
    private static volatile boolean suggestMode = true;
    private static volatile boolean hapticOff = true;
    private static volatile int sensitivity = 1;
    private static volatile Set<String> excluded = Collections.emptySet();
    private static final long CACHE_MS = 800;

    private Config() {}

    static boolean enabled() { refresh(null); return enabled; }
    static int holdMs() { refresh(null); return Math.max(100, Math.min(5000, hold)); }
    static boolean sysSelect() { return sysSelect; }
    static boolean suppress() { return suppress; }
    static boolean suggestMode() { return suggestMode; }
    static boolean hapticOff() { return hapticOff; }
    static int sensitivity() { return sensitivity; }

    /** 用户在设置页勾选的「不触发」应用包名。 */
    static boolean isExcluded(String pkg) {
        if (pkg == null) return false;
        return excluded.contains(pkg);
    }

    static void refresh(Context ctx) {
        long now = System.currentTimeMillis();
        if (now - lastRead < CACHE_MS) return;
        lastRead = now;
        if (ctx == null) return;
        Cursor c = null;
        try {
            c = ctx.getContentResolver().query(ConfigProvider.URI, null, null, null, null);
            if (c != null && c.moveToFirst()) {
                int idxEn = c.getColumnIndex("pick_enabled");
                int idxH = c.getColumnIndex("hold_ms");
                int idxS = c.getColumnIndex("sys_select");
                int idxP = c.getColumnIndex("suppress");
                int idxE = c.getColumnIndex("excluded_pkgs");
                int idxG = c.getColumnIndex("suggest_mode");
                int idxSen = c.getColumnIndex("sensitivity");
                int idxHap = c.getColumnIndex("haptic_off");
                if (idxEn >= 0) enabled = c.getInt(idxEn) == 1;
                if (idxH >= 0) hold = c.getInt(idxH);
                if (idxS >= 0) sysSelect = c.getInt(idxS) == 1;
                if (idxP >= 0) suppress = c.getInt(idxP) == 1;
                if (idxG >= 0) suggestMode = c.getInt(idxG) == 1;
                if (idxSen >= 0) sensitivity = c.getInt(idxSen);
                if (idxHap >= 0) hapticOff = c.getInt(idxHap) == 1;
                if (idxE >= 0) {
                    String raw = c.getString(idxE);
                    Set<String> set = new HashSet<String>();
                    if (raw != null && raw.length() > 0) {
                        for (String p : raw.split(",")) {
                            String t = p.trim();
                            if (t.length() > 0) set.add(t);
                        }
                    }
                    excluded = set;
                }
            }
        } catch (Throwable ignored) {
        } finally {
            if (c != null) try { c.close(); } catch (Throwable ignored) {}
        }
    }
}
