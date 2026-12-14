package dev.local.sunwindowdemo.features.idroidhaptic;

import android.os.Build;
import android.os.VibrationEffect;
import android.os.Vibrator;

/**
 * iDroid (github.com/tiann/iDroid) 触觉调法的安卓侧移植核心。
 *
 * 原实现：iOS 把触觉合成成 48kHz 波形，HapticDetector 从波形里检测出
 * tap（轻点，带 strength 与 hz）和 sustain（持续振动），再由 Haptics 用
 * 一套调法在马达上播放。这里没有 iOS 波形作为输入，因此把这套"调法"
 * 反向应用到安卓 App 提交的 VibrationEffect 上：解析出强度与锐利度，
 * 用同一条 felt() 曲线抬升轻触，再用同一套效果选择逻辑重新构造 effect。
 *
 * 关键（来自 iDroid 源码注释与实测）：
 *  - felt(s) = 0.3 + 0.7*sqrt(s)：最轻的点击也要摸得到，且保持强度次序。
 *  - 锐利 tap 8ms、钝 tap 12ms；小米 14 Pro 上 12ms 脉冲会响 39ms，
 *    而预定义 click 只有 15ms —— 优先预定义/composition。
 *  - tap 强度分档 0.45 / 0.85 → TICK / CLICK / HEAVY_CLICK。
 *  - SHARP_HZ = 180：iOS 触觉 80~300Hz，180 以上算锐利。
 */
final class IDroidHaptics {
    static final String TAG = "AmadeusIDroidHaptic";

    private static final float SHARP_HZ = 180f;
    private static final int[] TAP_EFFECTS = {
            VibrationEffect.EFFECT_TICK,
            VibrationEffect.EFFECT_CLICK,
            VibrationEffect.EFFECT_HEAVY_CLICK
    };

    final Vibrator vibrator;
    final boolean amplitude;
    final boolean primitives;
    final int[] tapSupport;

    /** 探测本机马达能力，决定用哪条播放路径。 */
    IDroidHaptics(Vibrator v) {
        this.vibrator = v;
        boolean amp = false, prim = false;
        int[] support = null;
        try { amp = v.hasAmplitudeControl(); } catch (Throwable ignored) {}
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                prim = v.areAllPrimitivesSupported(
                        VibrationEffect.Composition.PRIMITIVE_CLICK,
                        VibrationEffect.Composition.PRIMITIVE_TICK);
            } catch (Throwable ignored) {}
            if (amp && !prim) {
                try { support = v.areEffectsSupported(TAP_EFFECTS); } catch (Throwable ignored) {}
            }
        }
        this.amplitude = amp;
        this.primitives = prim;
        this.tapSupport = support;
    }

    String describe() {
        String sup;
        if (tapSupport == null) sup = "n/a";
        else sup = tapSupport[0] + "," + tapSupport[1] + "," + tapSupport[2];
        return "amplitude=" + amplitude + " primitives=" + primitives + " tapSupport=" + sup;
    }

    /** iDroid 的 felt 曲线：把 0..1 强度抬升到摸得到，并保持次序。 */
    static float felt(float strength) {
        float s = Math.max(0, Math.min(1, strength));
        return 0.3f + 0.7f * (float) Math.sqrt(s);
    }

    private static int amplitude255(float strength) {
        return Math.max(1, Math.min(255, Math.round(255 * felt(strength))));
    }

    /**
     * 按 iDroid 调法重放一次 tap。
     * @param strength 归一强度 0..1
     * @param hz       锐利度频率；<=0 视为未知，按钝的处理
     * @param gain     用户可调增益（配置），最终强度再乘这个系数
     */
    VibrationEffect tap(float strength, float hz, float gain) {
        float s = Math.max(0, Math.min(1, strength * gain));
        boolean sharp = hz >= SHARP_HZ;
        if (primitives) {
            int prim = (sharp && s < 0.5f)
                    ? VibrationEffect.Composition.PRIMITIVE_TICK
                    : VibrationEffect.Composition.PRIMITIVE_CLICK;
            float scale = felt(s);
            return VibrationEffect.startComposition().addPrimitive(prim, scale).compose();
        }
        if (Build.VERSION.SDK_INT >= 29) {
            int tap = s < 0.45f ? 0 : s < 0.85f ? 1 : 2;
            if (!amplitude || (tapSupport != null && tapSupport[tap] == Vibrator.VIBRATION_EFFECT_SUPPORT_YES)) {
                return VibrationEffect.createPredefined(TAP_EFFECTS[tap]);
            }
        }
        if (amplitude) {
            return VibrationEffect.createOneShot(sharp ? 8 : 12, amplitude255(s));
        }
        return VibrationEffect.createOneShot(Math.round(8 + 14 * s), VibrationEffect.DEFAULT_AMPLITUDE);
    }

    /**
     * 把系统提交的 VibrationEffect 解析成一次 tap 的 (强度, 频率)。
     * 无法解析（波形/composition）时返回 null，调用方保持原 effect 不动。
     */
    static Parsed parse(VibrationEffect e) {
        if (e == null) return null;
        // 1) OneShot：读私有字段 mDuration / mAmplitude
        Integer dur = getInt(e, "mDuration");
        if (dur != null && dur > 0) {
            Integer amp = getInt(e, "mAmplitude");
            int a = amp == null ? VibrationEffect.DEFAULT_AMPLITUDE : amp;
            float strength = (a == VibrationEffect.DEFAULT_AMPLITUDE) ? 0.7f : a / 255f;
            long d = dur;
            // 短振动用时长反推锐利度：越短越锐利（8ms≈300Hz，30ms≈80Hz）
            float hz = d <= 40 ? 300f - (d - 8) * 7f : 80f;
            return new Parsed(strength, hz);
        }
        // 2) Predefined：读 mEffectId（Android 11+）
        Integer effId = getInt(e, "mEffectId");
        if (effId != null) {
            float s = predefinedStrength(effId);
            if (s >= 0) {
                float hz = effId == VibrationEffect.EFFECT_TICK ? 260f : 90f;
                return new Parsed(s, hz);
            }
        }
        // 3) Composition / Waveform：保守放行，不动
        return null;
    }

    /** 由 Predefined 的 effect id 反推强度（iDroid 的分档语义） */
    private static float predefinedStrength(int id) {
        if (Build.VERSION.SDK_INT >= 29) {
            if (id == VibrationEffect.EFFECT_TICK) return 0.25f;
            if (id == VibrationEffect.EFFECT_CLICK) return 0.65f;
            if (id == VibrationEffect.EFFECT_HEAVY_CLICK) return 0.95f;
        }
        return -1;
    }

    static final class Parsed {
        final float strength, hz;
        Parsed(float strength, float hz) { this.strength = strength; this.hz = hz; }
    }

    private static Integer getInt(Object o, String field) {
        try {
            java.lang.reflect.Field f = findField(o.getClass(), field);
            if (f == null) return null;
            f.setAccessible(true);
            Object v = f.get(o);
            return v instanceof Integer ? (Integer) v : null;
        } catch (Throwable t) { return null; }
    }

    private static java.lang.reflect.Field findField(Class<?> c, String name) {
        for (Class<?> k = c; k != null; k = k.getSuperclass()) {
            try { return k.getDeclaredField(name); } catch (Throwable ignored) {}
        }
        return null;
    }
}
