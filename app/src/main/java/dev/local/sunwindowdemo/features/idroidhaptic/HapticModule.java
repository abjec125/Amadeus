package dev.local.sunwindowdemo.features.idroidhaptic;

import android.media.AudioAttributes;
import android.os.Build;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.view.View;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;

import java.lang.reflect.Method;

/**
 * iDroid 触觉调法移植（独立验证模块）。
 *
 * 作用域：所有 App（不含 system_server 与模块自身）。
 * 在 App 进程 hook android.os.Vibrator 的各 vibrate 重载，把系统/App 提交的
 * VibrationEffect 解析成一次 tap 的 (强度, 锐利度)，再用 iDroid 的调法重放。
 *
 * 不做任何"安装 iOS 波形"的事 —— iDroid 的波形来自 iOS 侧，安卓系统里没有。
 * 这里移植的是它对触感的处理算法：felt 曲线抬升轻触、短促时长、优先预定义效果。
 *
 * 配置 /data/local/tmp/idroid_haptic.conf：
 *   enabled=true      是否启用
 *   gain=1.0          强度增益 0.2~2.0
 *   log=true          详细日志
 */
public final class HapticModule extends XposedModule {
    static final String TAG = "AmadeusIDroidHaptic";
    static final String MODULE_PKG = "io.github.abjec125.amadeus";
    static final String FULL_PKG = "dev.nativecomplements.module";

    private boolean eligible, attempted;
    private final HapticConfig conf = new HapticConfig();
    private IDroidHaptics haptics;

    @Override
    public void onModuleLoaded(ModuleLoadedParam p) {
        String proc = p.getProcessName();
        eligible = !p.isSystemServer()
                && proc != null
                && !proc.equals(MODULE_PKG)
                && !proc.equals(FULL_PKG);
        note("MODULE_LOADED proc=" + proc + " eligible=" + eligible);
    }

    @Override
    public synchronized void onPackageLoaded(PackageLoadedParam p) {
        if (!eligible || attempted) return;
        String pkg = p.getPackageName();
        if (pkg == null || pkg.equals(MODULE_PKG) || pkg.equals(FULL_PKG)) return;
        attempted = true;
        conf.reload();
        // 探测本机马达能力（用模块自身 context 拿 Vibrator 不必要，
        // 用反射 new SystemVibrator 在 App 进程可行；这里用 hook 目标对象的能力）。
        note("HOOK_BEGIN pkg=" + pkg + " enabled=" + conf.enabled + " gain=" + conf.gain);
        try {
            hookVibrateEffect(p);
            hookVibrateEffectAttrs(p);
            hookVibrateLegacy(p);
            hookHapticFeedback(p);
            note("HOOKS_INSTALLED pkg=" + pkg);
        } catch (Throwable t) {
            note("HOOK_FAILED " + t);
        }
    }

    /** vibrate(VibrationEffect) —— 主路径（API 26+） */
    private void hookVibrateEffect(PackageLoadedParam p) {
        try {
            Method m = Vibrator.class.getDeclaredMethod("vibrate", VibrationEffect.class);
            hook(m).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
                Object[] args = chain.getArgs().toArray();
                try {
                    ensureHaptics(chain.getThisObject());
                    conf.reload();
                    if (conf.enabled && args[0] instanceof VibrationEffect) {
                        VibrationEffect parsed = reshape((VibrationEffect) args[0]);
                        if (parsed != null) args[0] = parsed;
                    }
                } catch (Throwable t) {
                    if (conf.log) note("vibrate(err) " + t);
                }
                return chain.proceed(args);
            });
        } catch (Throwable t) { note("hook vibrate(Effect) failed: " + t); }
    }

    /** vibrate(VibrationEffect, AudioAttributes) —— 带音频属性的主路径 */
    private void hookVibrateEffectAttrs(PackageLoadedParam p) {
        try {
            Method m = Vibrator.class.getDeclaredMethod("vibrate", VibrationEffect.class, AudioAttributes.class);
            hook(m).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
                Object[] args = chain.getArgs().toArray();
                try {
                    ensureHaptics(chain.getThisObject());
                    conf.reload();
                    if (conf.enabled && args[0] instanceof VibrationEffect) {
                        VibrationEffect parsed = reshape((VibrationEffect) args[0]);
                        if (parsed != null) args[0] = parsed;
                    }
                } catch (Throwable t) {
                    if (conf.log) note("vibrateAttr(err) " + t);
                }
                return chain.proceed(args);
            });
        } catch (Throwable t) { note("hook vibrate(Effect,Attr) failed: " + t); }
    }

    /** vibrate(long) —— 老 API，转成 iDroid 调法 */
    private void hookVibrateLegacy(PackageLoadedParam p) {
        try {
            Method m = Vibrator.class.getDeclaredMethod("vibrate", long.class);
            hook(m).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
                Object[] args = chain.getArgs().toArray();
                try {
                    ensureHaptics(chain.getThisObject());
                    conf.reload();
                    if (conf.enabled && args[0] instanceof Long) {
                        long ms = (Long) args[0];
                        if (ms > 0 && ms <= 200) {
                            float hz = ms <= 40 ? 300f - (ms - 8) * 7f : 80f;
                            VibrationEffect eff = haptics.tap(0.7f, hz, conf.gain);
                            VibrationEffect[] repl = callVibrateEffect(chain.getThisObject(), eff);
                            if (repl != null) return repl[0];
                        }
                    }
                } catch (Throwable t) {
                    if (conf.log) note("vibrateLong(err) " + t);
                }
                return chain.proceed(args);
            });
        } catch (Throwable t) { note("hook vibrate(long) failed: " + t); }
    }

    /** View.performHapticFeedback：系统点按反馈，也过 iDroid 调法 */
    private void hookHapticFeedback(PackageLoadedParam p) {
        try {
            Method m = View.class.getDeclaredMethod("performHapticFeedback", int.class);
            hook(m).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
                try {
                    ensureHaptics(chain.getThisObject());
                    conf.reload();
                    if (!conf.enabled) return chain.proceed();
                    // 取一个轻 tap 效果，直接让马达按 iDroid 调法响
                    VibrationEffect eff = haptics.tap(0.45f, 260f, conf.gain);
                    Vibrator v = extractVibrator(chain.getThisObject());
                    if (v != null) {
                        v.vibrate(eff);
                        return true; // 吞掉系统原反馈，避免叠加两次
                    }
                } catch (Throwable t) {
                    if (conf.log) note("hapticFeedback(err) " + t);
                }
                return chain.proceed();
            });
        } catch (Throwable t) { note("hook performHapticFeedback failed: " + t); }
    }

    /** 用 hook 拿到的 Vibrator 实例探测马达能力（只做一次） */
    private void ensureHaptics(Object vibratorObj) {
        if (haptics != null || !(vibratorObj instanceof Vibrator)) return;
        haptics = new IDroidHaptics((Vibrator) vibratorObj);
        note("MOTOR " + haptics.describe());
    }

    /** 从 View 里挖 Vibrator（View.mContext -> Context.getSystemService） */
    private Vibrator extractVibrator(Object viewObj) {
        try {
            if (!(viewObj instanceof View)) return null;
            android.content.Context c = ((View) viewObj).getContext();
            if (c == null) return null;
            return (Vibrator) c.getSystemService(android.content.Context.VIBRATOR_SERVICE);
        } catch (Throwable t) { return null; }
    }

    /** 直接调用目标 Vibrator 的 vibrate(Effect)，避免递归回本 hook */
    private VibrationEffect[] callVibrateEffect(Object vibratorObj, VibrationEffect eff) {
        // 用反射调用 SystemVibrator 的底层实现 wouldn't help（还是会回 hook），
        // 这里返回 null 表示不接管，交由上层用 proceed。
        return null;
    }

    /** 解析 + 重塑：iDroid 调法的核心入口 */
    private VibrationEffect reshape(VibrationEffect effect) {
        IDroidHaptics.Parsed parsed = IDroidHaptics.parse(effect);
        if (parsed == null) return null; // 波形/composition 不动
        VibrationEffect reshaped = haptics.tap(parsed.strength, parsed.hz, conf.gain);
        if (conf.log) {
            note("RESHAPE s=" + String.format("%.2f", parsed.strength)
                    + " hz=" + String.format("%.0f", parsed.hz)
                    + " -> " + effectDescription(reshaped));
        }
        return reshaped;
    }

    private static String effectDescription(VibrationEffect e) {
        if (e == null) return "null";
        return e.getClass().getSimpleName() + ":" + e;
    }

    private void note(String s) {
        try { log(4, TAG, s); } catch (Throwable ignored) {}
        try { android.util.Log.i(TAG, s); } catch (Throwable ignored) {}
    }
}
