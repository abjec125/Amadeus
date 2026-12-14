package dev.local.sunwindowdemo.pick;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.Bundle;
import android.util.Xml;

import org.xmlpull.v1.XmlPullParser;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;

/**
 * 运行在【模块自身进程】的跨进程配置中心。
 *
 * hook 代码被注入到目标 App 进程（UID 不同、无 root），读不到模块私有目录，
 * 也无法直接用 su 注入输入事件。因此把两件事都集中到本 provider：
 *   1) query()  —— 提供配置（hold_ms / sys_select / suppress）
 *   2) call("trigger_select") —— 由模块进程执行 root 注入，模拟系统识屏
 * 模块进程可在 KernelSU/APatch/Magisk 里单独授予 root。
 */
public class ConfigProvider extends ContentProvider {
    public static final String AUTH = "io.github.abjec125.amadeus.pickconfig";
    public static final Uri URI = Uri.parse("content://" + AUTH + "/config");
    private static final String TAG = "FlymeImgPick";
    /** 方案一触发时记住目标包名与时间，识屏面板关闭后由 hook 读回并拉起。 */
    private static volatile String sReturnPkg = "";
    private static volatile long sReturnTime = 0;
    /** 触发前的自动旋转状态（-1 表示未记录），识屏期间守护恢复，避免识屏把自动旋转打开。 */
    private static volatile int sRotationBefore = -1;
    /** 旋转守护窗口结束时刻：窗口内持续把 rotation 纠正回触发前的值。 */
    private static volatile long sRotationGuardUntil = 0;
    /** hook 注入心跳：任意目标 App 被注入时更新，设置页据此判断模块是否真的生效。 */
    private static volatile long sLastHookTime = 0;
    /** 建议按钮模式：长按后先弹圆形按钮，用户点它才识屏。 */
    private static volatile float sPendingX = -1, sPendingY = -1;
    private static volatile String sPendingPkg = "";

    @Override public boolean onCreate() {
        return true;
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection,
                        String[] selectionArgs, String sortOrder) {
        // 不能直接用 SharedPreferences：本 Provider 跑在 :bg 独立进程，
        // SharedPreferences 会缓存首次读入的值，设置页保存后这里读到的仍是旧配置，
        // 导致切换方案无效。这里每次直接解析磁盘上的 xml 文件。
        int hold = 500, sensitivity = 1;
        boolean enabled = true, sys = true, sup = false, suggest = true, hapticOff = false;
        String excluded = "";
        try {
            File f = new File(getContext().getApplicationInfo().dataDir,
                    "shared_prefs/settings.xml");
            if (f.exists()) {
                XmlPullParser parser = Xml.newPullParser();
                FileInputStream in = new FileInputStream(f);
                try {
                    parser.setInput(in, "utf-8");
                    int type;
                    while ((type = parser.next()) != XmlPullParser.END_DOCUMENT) {
                        if (type != XmlPullParser.START_TAG) continue;
                        String tag = parser.getName();
                        if ("int".equals(tag)) {
                            String key = parser.getAttributeValue(null, "name");
                            String value = parser.getAttributeValue(null, "value");
                            if (key == null || value == null) continue;
                            if ("hold_ms".equals(key)) hold = Integer.parseInt(value);
                            else if ("sensitivity".equals(key)) sensitivity = Integer.parseInt(value);
                        } else if ("boolean".equals(tag)) {
                            String key = parser.getAttributeValue(null, "name");
                            String value = parser.getAttributeValue(null, "value");
                            if (key == null || value == null) continue;
                            if ("pick_enabled".equals(key)) enabled = Boolean.parseBoolean(value);
                            else if ("sys_select".equals(key)) sys = Boolean.parseBoolean(value);
                            else if ("suppress".equals(key)) sup = Boolean.parseBoolean(value);
                            else if ("suggest_mode".equals(key)) suggest = Boolean.parseBoolean(value);
                            else if ("haptic_off".equals(key)) hapticOff = Boolean.parseBoolean(value);
                        } else if ("string".equals(tag)) {
                            String key = parser.getAttributeValue(null, "name");
                            if ("excluded_pkgs".equals(key)) {
                                excluded = parser.nextText();
                            }
                        }
                    }
                } finally {
                    in.close();
                }
            }
        } catch (Throwable ignored) {
        }
        MatrixCursor c = new MatrixCursor(new String[]{
                "pick_enabled", "hold_ms", "sys_select", "suppress", "excluded_pkgs", "suggest_mode",
                "sensitivity", "haptic_off"});
        c.addRow(new Object[]{enabled ? 1 : 0, hold, sys ? 1 : 0, sup ? 1 : 0, excluded, suggest ? 1 : 0,
                sensitivity, hapticOff ? 1 : 0});
        return c;
    }

    @Override
    public Bundle call(String method, String arg, Bundle extras) {
        Bundle out = new Bundle();
        if ("check_root".equals(method)) {
            out.putBoolean("root", hasRoot());
        } else if ("heartbeat".equals(method)) {
            // 由被注入的目标 App 进程调用，证明模块 hook 真实生效。
            // 写到文件：:bg 进程被 force-stop 后内存变量会丢，文件不会。
            sLastHookTime = System.currentTimeMillis();
            writeHeartbeat(getContext(), sLastHookTime);
            out.putBoolean("ok", true);
        } else if ("hook_status".equals(method)) {
            long last = sLastHookTime > 0 ? sLastHookTime : readHeartbeat(getContext());
            long age = System.currentTimeMillis() - last;
            out.putBoolean("active", last > 0 && age < 300000); // 5 分钟内有心跳算运行中
            out.putLong("last", last);
        } else if ("trigger_select".equals(method) && extras != null) {
            final float x = extras.getFloat("x", -1);
            final float y = extras.getFloat("y", -1);
            final String pkg = extras.getString("pkg");
            final Context ctx = getContext();
            if (isSuggestMode(ctx)) {
                // 建议按钮模式：先记住参数，弹出圆形按钮让用户确认，不立即识屏
                sPendingX = x;
                sPendingY = y;
                sPendingPkg = pkg;
                SuggestionButton.show(ctx, () -> doSysSelect(ctx, sPendingX, sPendingY, sPendingPkg));
                android.util.Log.i(TAG, "[SUGGEST] pending trigger from " + pkg);
            } else {
                doSysSelect(ctx, x, y, pkg);
            }
            out.putBoolean("ok", true);
        } else if ("suggest_click".equals(method)) {
            // 保留入口，供将来外部直接调用；正常由按钮的 Runnable 直接触发
            doSysSelect(getContext(), sPendingX, sPendingY, sPendingPkg);
            out.putBoolean("ok", true);
        } else if ("restore_rotation".equals(method)) {
            // 面板关闭时恢复一次，并把守护窗口缩短到关闭后 1.5s：
            // 覆盖系统关闭面板时的异步改动后即结束，不长时间限制用户主动切换自动旋转。
            restoreOnce();
            sRotationGuardUntil = System.currentTimeMillis() + 1500;
            out.putBoolean("ok", true);
        } else if ("get_return_pkg".equals(method)) {
            // 面板关闭时读取；触发后 2.5 秒内的 clear 是触发阶段的，忽略（一次性消费）
            String pkg = "";
            if (sReturnPkg != null && sReturnPkg.length() > 0
                    && System.currentTimeMillis() - sReturnTime > 2500) {
                pkg = sReturnPkg;
                sReturnPkg = "";
            }
            out.putString("pkg", pkg);
        }
        return out;
    }

    /** 心跳落盘文件（:bg 进程被杀后仍能读到最近一次 hook 时间）。 */
    private static void writeHeartbeat(Context context, long t) {
        try {
            java.io.FileWriter w = new java.io.FileWriter(
                    new java.io.File(context.getFilesDir(), "last_hook"));
            try { w.write(String.valueOf(t)); } finally { w.close(); }
        } catch (Throwable ignored) {}
    }

    private static long readHeartbeat(Context context) {
        try {
            java.io.File f = new java.io.File(context.getFilesDir(), "last_hook");
            if (!f.exists()) return 0;
            String s = readFile(f).trim();
            return s.length() > 0 ? Long.parseLong(s) : 0;
        } catch (Throwable t) {
            return 0;
        }
    }

    /** 是否处于「建议按钮」模式（默认开）。 */
    private static boolean isSuggestMode(Context context) {
        try {
            File f = new File(context.getApplicationInfo().dataDir,
                    "shared_prefs/settings.xml");
            if (!f.exists()) return true;
            String s = readFile(f);
            int i = s.indexOf("name=\"suggest_mode\"");
            if (i < 0) return true;
            int v = s.indexOf("value=\"", i);
            if (v < 0) return true;
            return !s.substring(v + 7, Math.min(s.indexOf('"', v + 7), s.length()))
                    .equals("false");
        } catch (Throwable t) {
            return true;
        }
    }

    private static String readFile(File f) throws Exception {
        FileInputStream in = new FileInputStream(f);
        try {
            byte[] buf = new byte[in.available()];
            int n = 0;
            while (n < buf.length) {
                int r = in.read(buf, n, buf.length - n);
                if (r <= 0) break;
                n += r;
            }
            return new String(buf, 0, n, "utf-8");
        } finally {
            in.close();
        }
    }

    /** 真正执行系统识屏（记录返回包、旋转状态，root 注入）。 */
    private static void doSysSelect(final Context ctx, final float x, final float y, final String pkg) {
        sReturnPkg = pkg == null ? "" : pkg;
        sReturnTime = System.currentTimeMillis();
        int before = readAutoRotate();
        sRotationBefore = before;
        // 守护窗口：识屏面板由系统进程异步改 rotation，时机不确定（可能在 9s 之后）。
        // 之前用「一次性恢复 + 9s 兜底」会在系统延迟改动时失效（标志已被清成 -1）。
        // 现在窗口内每 600ms 检查一次，只要偏离 before 就纠正，覆盖任何异步改动。
        sRotationGuardUntil = System.currentTimeMillis() + 30000;
        startRotationGuard();
        new Thread(() -> SystemSelect.doTrigger(ctx, x, y, pkg), "flyme-sysselect").start();
    }

    /** 旋转守护线程：窗口内持续把 accelerometer_rotation 维持为触发前的值。 */
    private static void startRotationGuard() {
        new Thread(() -> {
            while (System.currentTimeMillis() < sRotationGuardUntil) {
                try { Thread.sleep(600); } catch (Throwable ignored) {}
                int before = sRotationBefore;
                if (before < 0) break;              // 已被 returnToApp 正常恢复并结束
                int now = readAutoRotate();
                if (now >= 0 && now != before) {
                    sh("settings put system accelerometer_rotation " + before);
                    android.util.Log.i(TAG, "[ROTATION] guard corrected " + now + " -> " + before);
                }
            }
            // 窗口结束前最后兜底一次，确保系统后续不再改动。
            restoreAutoRotate();
        }, "flyme-rotation-guard").start();
    }

    /** 读取系统自动旋转开关（1=开 0=关，-1=失败）。 */
    private static int readAutoRotate() {
        try {
            Process p = Su.exec("settings get system accelerometer_rotation");
            BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()));
            String line = r.readLine();
            r.close();
            p.waitFor();
            if (line != null) return Integer.parseInt(line.trim());
        } catch (Throwable t) {
            android.util.Log.e(TAG, "readAutoRotate: " + t);
        }
        return -1;
    }

    /** 恢复一次（不清标志，守护窗口继续）。 */
    private static void restoreOnce() {
        int before = sRotationBefore;
        if (before < 0) return;
        try {
            int now = readAutoRotate();
            if (now >= 0 && now != before) {
                sh("settings put system accelerometer_rotation " + before);
                android.util.Log.i(TAG, "[ROTATION] restored " + now + " -> " + before);
            }
        } catch (Throwable t) {
            android.util.Log.e(TAG, "restoreOnce: " + t);
        }
    }

    /** 守护窗口结束：最后恢复一次并清标志，结束守护。 */
    private static void restoreAutoRotate() {
        restoreOnce();
        sRotationBefore = -1;
    }

    private static void sh(String cmd) {
        try {
            Process p = Su.exec(cmd);
            p.waitFor();
        } catch (Throwable t) {
            android.util.Log.e(TAG, "sh failed: " + cmd + " -> " + t);
        }
    }

    /** 模块进程是否有 root（供设置页自检显示）。 */
    static boolean hasRoot() {
        return Su.available();
    }

    @Override public String getType(Uri uri) { return "vnd.android.cursor.item/config"; }
    @Override public Uri insert(Uri uri, ContentValues values) { return null; }
    @Override public int delete(Uri uri, String s, String[] sa) { return 0; }
    @Override public int update(Uri uri, ContentValues v, String s, String[] sa) { return 0; }
}
