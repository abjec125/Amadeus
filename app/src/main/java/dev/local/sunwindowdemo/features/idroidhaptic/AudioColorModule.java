package dev.local.sunwindowdemo.features.idroidhaptic;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.media.audiofx.DynamicsProcessing;
import android.os.Build;
import android.util.Log;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;

import java.lang.reflect.Method;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * "iOS 风格"音色调校（对标模拟，非搬运 iOS 闭源混音）。
 *
 * iOS 音质优势里唯一在安卓可复现的是软件层动态处理：多段 EQ + 轻度压缩 + 限幅。
 * 安卓对应官方 API 是 DynamicsProcessing（API 29+，本机已确认 libdynproc.so 存在）。
 *
 * 做法：hook AudioTrack 构造，拿到每个播放源的 audioSessionId；
 * 首次出现的 session 挂一条 DynamicsProcessing 链，按配置里的曲线参数下发。
 * 全局输出组合（session 0）在安卓上已废弃，因此按会话逐个挂（HXAudio 同路线）。
 *
 * 不碰：解码器、SRC（系统锁 48kHz）、DAC —— 这些无法用 LSP 改变。
 *
 * 配置 /data/local/tmp/idroid_audio.conf：
 *   enabled=true        是否启用
 *   preset=ios          ios|warm|bright|flat
 *   treble=2.0          高频增益 dB（ios 预设默认）
 *   bass=1.0            低频增益 dB
 *   compress=0.15       压缩量 0~1
 *   log=true
 */
public final class AudioColorModule extends XposedModule {
    static final String TAG = "AmadeusIDroidAudio";
    static final String MODULE_PKG = "io.github.abjec125.amadeus";
    static final String FULL_PKG = "dev.nativecomplements.module";
    static final String CONF = "/data/local/tmp/idroid_audio.conf";

    private boolean eligible, attempted;
    private final AudioConf conf = new AudioConf();
    private final Set<Integer> hookedSessions = ConcurrentHashMap.newKeySet();

    @Override
    public void onModuleLoaded(ModuleLoadedParam p) {
        String proc = p.getProcessName();
        eligible = !p.isSystemServer() && proc != null
                && !proc.equals(MODULE_PKG) && !proc.equals(FULL_PKG);
        note("MODULE_LOADED proc=" + proc + " eligible=" + eligible);
    }

    @Override
    public synchronized void onPackageLoaded(PackageLoadedParam p) {
        if (!eligible || attempted || Build.VERSION.SDK_INT < 29) return;
        String pkg = p.getPackageName();
        if (pkg == null || pkg.equals(MODULE_PKG) || pkg.equals(FULL_PKG)) return;
        attempted = true;
        conf.reload();
        try {
            hookAudioTrackBuilder(p);
            hookAudioTrackCtor(p);
            note("HOOKS_INSTALLED pkg=" + pkg + " enabled=" + conf.enabled + " preset=" + conf.preset);
        } catch (Throwable t) {
            note("HOOK_FAILED " + t);
        }
    }

    /** AudioTrack.Builder.build() —— 现代构造路径 */
    private void hookAudioTrackBuilder(PackageLoadedParam p) {
        try {
            Class<?> builder = Class.forName("android.media.AudioTrack$Builder");
            Method build = builder.getDeclaredMethod("build");
            hook(build).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
                Object track = chain.proceed();
                try {
                    conf.reload();
                    if (conf.enabled && track instanceof AudioTrack) {
                        applyOnSession(((AudioTrack) track).getAudioSessionId(), "builder");
                    }
                } catch (Throwable t) {
                    if (conf.log) note("builder(err) " + t);
                }
                return track;
            });
        } catch (Throwable t) { note("hook Builder.build failed: " + t); }
    }

    /** AudioTrack 传统构造器（多个重载） */
    private void hookAudioTrackCtor(PackageLoadedParam p) {
        java.lang.reflect.Constructor<?>[] ctors = AudioTrack.class.getDeclaredConstructors();
        for (java.lang.reflect.Constructor<?> c : ctors) {
            try {
                hook(c).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
                    Object track = chain.proceed();
                    try {
                        conf.reload();
                        if (conf.enabled && track instanceof AudioTrack) {
                            applyOnSession(((AudioTrack) track).getAudioSessionId(), "ctor");
                        }
                    } catch (Throwable t) {
                        if (conf.log) note("ctor(err) " + t);
                    }
                    return track;
                });
            } catch (Throwable ignored) {}
        }
    }

    private static final int EQ_BANDS = 8;
    private static final int MBC_BANDS = 2;

    /** 给一个 audio session 挂 DynamicsProcessing（只挂一次） */
    private void applyOnSession(int session, String from) {
        if (session <= 0 || !hookedSessions.add(session)) return;
        DynamicsProcessing dp = null;
        try {
            DynamicsProcessing.Eq eq = buildEq();
            DynamicsProcessing.Mbc mbc = buildMbc();
            DynamicsProcessing.Limiter limiter = buildLimiter();
            DynamicsProcessing.Config cfg = new DynamicsProcessing.Config.Builder(
                    DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                    1,                       // channel count
                    true, EQ_BANDS,          // pre EQ on
                    true, MBC_BANDS,         // MBC on
                    true, 0,                 // post EQ off
                    true)                    // limiter on
                    .setPreEqAllChannelsTo(eq)
                    .setMbcAllChannelsTo(mbc)
                    .setLimiterAllChannelsTo(limiter)
                    .build();
            dp = new DynamicsProcessing(0, session, cfg);
            dp.setEnabled(true);
            note("ATTACH session=" + session + " preset=" + conf.preset + " via=" + from);
        } catch (Throwable t) {
            hookedSessions.remove(session);
            if (dp != null) try { dp.release(); } catch (Throwable ignored) {}
            if (conf.log) note("attach(err) session=" + session + " " + t);
        }
    }

    /** 按预设配置 EQ：ios 风格 = 微抬低频 + 中频略收 + 高频提亮 */
    private DynamicsProcessing.Eq buildEq() {
        float bass = conf.bass, treble = conf.treble;
        float mid;
        switch (conf.preset) {
            case "warm": bass = conf.bass + 2; mid = -0.5f; treble = conf.treble - 0.5f; break;
            case "bright": bass = conf.bass - 0.5f; mid = -0.5f; treble = conf.treble + 2; break;
            case "flat": bass = 0; mid = 0; treble = 0; break;
            case "ios":
            default: mid = -1.0f; break; // iOS 风格：中频稍收，两头微抬，听感更开阔
        }
        float[] bandGain = { bass, bass * 0.6f, mid, mid, mid * 0.6f, treble * 0.6f, treble, treble * 1.2f };
        float[] freqs = { 60, 170, 450, 1000, 2500, 5000, 9000, 14000 };
        DynamicsProcessing.Eq eq = new DynamicsProcessing.Eq(true, false, EQ_BANDS);
        for (int i = 0; i < EQ_BANDS; i++) {
            DynamicsProcessing.EqBand band = new DynamicsProcessing.EqBand(true, freqs[i], bandGain[i]);
            eq.setBand(i, band);
        }
        return eq;
    }

    /** 轻度压缩：让响度更紧实（iOS 听感的一部分） */
    private DynamicsProcessing.Mbc buildMbc() {
        float c = Math.max(0, Math.min(1, conf.compress));
        DynamicsProcessing.Mbc mbc = new DynamicsProcessing.Mbc(c > 0, false, MBC_BANDS);
        // MbcBand(enabled, threshold, knee, ratio, attack, release, preGain, postGain, ...)
        DynamicsProcessing.MbcBand low = new DynamicsProcessing.MbcBand(
                c > 0, -24f + c * 6f, 6f, 1f + c * 3f, 30f, 200f, 0f, 0f,
                0f, 0f, 0f);
        DynamicsProcessing.MbcBand high = new DynamicsProcessing.MbcBand(
                c > 0, -18f + c * 6f, 6f, 1f + c * 2f, 20f, 150f, 0f, 0f,
                0f, 0f, 0f);
        mbc.setBand(0, low);
        mbc.setBand(1, high);
        return mbc;
    }

    /** 限幅：防破音 */
    private DynamicsProcessing.Limiter buildLimiter() {
        return new DynamicsProcessing.Limiter(true, false, 0, -1.5f, 1f, 0f, 0f, 60f);
    }

    private static final class AudioConf {
        boolean enabled = false, log = true;
        String preset = "ios";
        float treble = 2.0f, bass = 1.0f, compress = 0.15f;
        void reload() {
            boolean en = false, lg = true;
            String pr = "ios";
            float tr = 2.0f, bs = 1.0f, cp = 0.15f;
            try (java.io.BufferedReader r = new java.io.BufferedReader(new java.io.FileReader(CONF))) {
                String line;
                while ((line = r.readLine()) != null) {
                    line = line.trim();
                    if (line.isEmpty() || line.startsWith("#")) continue;
                    int eq = line.indexOf('=');
                    if (eq < 0) continue;
                    String k = line.substring(0, eq).trim();
                    String v = line.substring(eq + 1).trim();
                    try {
                        if (k.equals("enabled")) en = Boolean.parseBoolean(v);
                        else if (k.equals("preset")) pr = v;
                        else if (k.equals("treble")) tr = Float.parseFloat(v);
                        else if (k.equals("bass")) bs = Float.parseFloat(v);
                        else if (k.equals("compress")) cp = Float.parseFloat(v);
                        else if (k.equals("log")) lg = Boolean.parseBoolean(v);
                    } catch (Throwable ignored) {}
                }
            } catch (Throwable e) { /* 默认关闭 */ }
            enabled = en; log = lg; preset = pr;
            treble = Math.max(-10, Math.min(10, tr));
            bass = Math.max(-10, Math.min(10, bs));
            compress = Math.max(0, Math.min(1, cp));
        }
    }

    private void note(String s) {
        try { log(4, TAG, s); } catch (Throwable ignored) {}
        try { Log.i(TAG, s); } catch (Throwable ignored) {}
    }
}
