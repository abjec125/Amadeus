package dev.local.sunwindowdemo.features.dock;

import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.*;
import java.io.*;
import java.util.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.view.ViewGroup;

/**
 * Amadeus Dock 实时毛玻璃模块。
 * 从 /data/local/tmp/dock.conf 热读配置，hook 桌面 Hotseat.dispatchDraw，
 * 用系统级 BackgroundBlurDrawable（ViewRootImpl.createBackgroundBlurDrawable）
 * 在 dock 区域做 SurfaceFlinger 每帧实时模糊，并叠加液态玻璃高光。
 * 独立的 Xposed 入口（java_init.list 注册），作用域 = nexuslauncher / launcher3。
 */
public final class DockModule extends XposedModule {
    private static final String TAG = "AmadeusDock";
    static final String CONF = "/data/local/tmp/dock.conf";

    private boolean eligible, attempted;

    // 配置
    private boolean dockEnable = false;
    private int dockColor = 0x33000000;
    private float dockRadius = 40f;
    private float dockTopRatio = 0.03f;
    private float dockHeightRatio = 0.34f;
    private boolean dockBlur = true;
    private float dockBlurRadius = 18f;
    private boolean dockGlass = true;

    private DockGlassView realtimeView = null;
    private boolean realtimeBlurEnabled = false;
    private int realtimeCfgKey = 0;
    private View hotseatRef = null;
    private boolean visSyncRunning = false;
    private boolean dockCapturing = false;
    private boolean dockCallerDumped = false;

    @Override public void onModuleLoaded(ModuleLoadedParam p) {
        eligible = !p.isSystemServer() && "com.google.android.apps.nexuslauncher".equals(p.getProcessName());
        note("MODULE_LOADED " + p.getProcessName() + " eligible=" + eligible);
    }

    @Override public synchronized void onPackageLoaded(PackageLoadedParam p) {
        if (!eligible || attempted) return;
        if (!"com.google.android.apps.nexuslauncher".equals(p.getPackageName())) return;
        attempted = true;
        loadConf();
        ClassLoader cl = p.getDefaultClassLoader();
        try {
            Class<?> hotseat = Class.forName("com.android.launcher3.Hotseat", false, cl);
            Method dispatchDraw = null;
            for (Method m : hotseat.getMethods()) {
                if ("dispatchDraw".equals(m.getName()) && m.getParameterCount() == 1
                        && m.getParameterTypes()[0].getName().equals("android.graphics.Canvas")) {
                    dispatchDraw = m; break;
                }
            }
            if (dispatchDraw == null) { note("NO dispatchDraw"); return; }
            dispatchDraw.setAccessible(true);
            Method finalRef = dispatchDraw;
            hook(finalRef).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
                loadConf();
                Object self = chain.getThisObject();
                boolean isHotseat = "com.android.launcher3.Hotseat".equals(self.getClass().getName());
                if (!dockCallerDumped) {
                    note("dispatchDraw caller=" + self.getClass().getName() + " isHotseat=" + isHotseat);
                    dockCallerDumped = true;
                }
                if (dockEnable && isHotseat && !dockCapturing) {
                    String cfg = dockBlur + "|" + dockBlurRadius + "|" + dockGlass + "|" + dockColor + "|"
                            + dockRadius + "|" + dockTopRatio + "|" + dockHeightRatio;
                    int cfgKey = cfg.hashCode();
                    if (realtimeView == null || realtimeCfgKey != cfgKey) {
                        realtimeCfgKey = cfgKey;
                        syncRealtimeView((View) self);
                    }
                    if (realtimeBlurEnabled) {
                        placeRealtimeView((View) self);
                    } else {
                        drawDockBackground(self, chain.getArg(0));
                    }
                }
                return chain.proceed();
            });
            note("READY dock hook=true");
        } catch (Throwable e) { note("HOOK_FAILED " + e); }
    }

    private void loadConf() {
        dockEnable = false; dockBlur = true; dockGlass = true;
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
                    if (k.equals("dockEnable")) dockEnable = Boolean.parseBoolean(v);
                    else if (k.equals("dockColor")) dockColor = (int) Long.parseLong(v, 16);
                    else if (k.equals("dockRadius")) dockRadius = Float.parseFloat(v);
                    else if (k.equals("dockTopRatio")) dockTopRatio = Float.parseFloat(v);
                    else if (k.equals("dockHeightRatio")) dockHeightRatio = Float.parseFloat(v);
                    else if (k.equals("dockBlur")) dockBlur = Boolean.parseBoolean(v);
                    else if (k.equals("dockBlurRadius")) dockBlurRadius = Float.parseFloat(v);
                    else if (k.equals("dockGlass")) dockGlass = Boolean.parseBoolean(v);
                } catch (Throwable ignored) {}
            }
            r.close();
        } catch (Throwable e) { /* no conf = disabled */ }
    }

    /** 挂玻璃 View 到 DragLayer，放在 Hotseat 之前（图标盖在玻璃上） */
    private void syncRealtimeView(final View hotseat) {
        try {
            ViewGroup parent = (ViewGroup) hotseat.getParent();
            if (parent == null) { note("RT no parent"); return; }
            float density = hotseat.getResources().getDisplayMetrics().density;
            int radiusPx = Math.round(dockBlurRadius * density);
            int cornerPx = Math.round(dockRadius * density);
            if (realtimeView == null || realtimeView.getParent() != parent) {
                if (realtimeView != null && realtimeView.getParent() instanceof ViewGroup)
                    ((ViewGroup) realtimeView.getParent()).removeView(realtimeView);
                realtimeView = new DockGlassView(hotseat.getContext());
                RectF r = dockRect(hotseat);
                ViewGroup.LayoutParams lp = new ViewGroup.LayoutParams(
                        Math.round(r.width()), Math.round(r.height()));
                int idx = parent.indexOfChild(hotseat);
                if (idx < 0) idx = 0;
                parent.addView(realtimeView, idx, lp);
                note("RT added to " + parent.getClass().getSimpleName() + " idx=" + idx);
            }
            hotseatRef = hotseat;
            realtimeBlurEnabled = realtimeView.configure(TAG, dockColor, cornerPx,
                    dockGlass, radiusPx, dockBlur);
            placeRealtimeView(hotseat);
            startVisibilitySync();
        } catch (Throwable e) { note("RT sync ERR " + e); realtimeBlurEnabled = false; }
    }

    private void placeRealtimeView(View hotseat) {
        if (realtimeView == null) return;
        try {
            RectF r = dockRect(hotseat);
            int l = hotseat.getLeft() + Math.round(r.left);
            int t = hotseat.getTop() + Math.round(r.top);
            int w = Math.round(r.width()), h = Math.round(r.height());
            if (realtimeView.getWidth() != w || realtimeView.getHeight() != h) {
                ViewGroup.LayoutParams lp = realtimeView.getLayoutParams();
                if (lp != null) { lp.width = w; lp.height = h; realtimeView.setLayoutParams(lp); }
            }
            realtimeView.setX(l);
            realtimeView.setY(t);
        } catch (Throwable e) { note("RT place ERR " + e); }
    }

    /** 独立帧回调：多任务时 Hotseat 不 dispatchDraw，靠这里同步显隐 */
    private void startVisibilitySync() {
        if (visSyncRunning) return;
        visSyncRunning = true;
        try {
            android.view.Choreographer.getInstance().postFrameCallback(new android.view.Choreographer.FrameCallback() {
                @Override public void doFrame(long frameTimeNanos) {
                    try {
                        if (realtimeView == null || hotseatRef == null) return;
                        float alpha = hotseatRef.getAlpha();
                        int vis = hotseatRef.getVisibility();
                        boolean show = vis == View.VISIBLE && alpha > 0.01f;
                        int want = show ? View.VISIBLE : View.GONE;
                        if (realtimeView.getVisibility() != want) realtimeView.setVisibility(want);
                        if (show && Math.abs(realtimeView.getAlpha() - alpha) > 0.01f)
                            realtimeView.setAlpha(alpha);
                    } catch (Throwable ignored) {}
                    if (realtimeView != null && realtimeView.getParent() != null)
                        android.view.Choreographer.getInstance().postFrameCallback(this);
                    else visSyncRunning = false;
                }
            });
            note("RT vis-sync started");
        } catch (Throwable e) { note("RT vis-sync ERR " + e); visSyncRunning = false; }
    }

    private RectF dockRect(View hotseat) {
        float density = hotseat.getResources().getDisplayMetrics().density;
        int w = hotseat.getWidth(), h = hotseat.getHeight();
        return new RectF(16 * density, h * dockTopRatio, w - 16 * density, h * (dockTopRatio + dockHeightRatio));
    }

    /** 降级方案：系统模糊不可用时的静态 Canvas 绘制 */
    private void drawDockBackground(Object obj, Object canvasObj) {
        try {
            ViewGroup v = (ViewGroup) obj;
            Canvas c = (Canvas) canvasObj;
            int w = v.getWidth(), h = v.getHeight();
            if (w <= 0 || h <= 0) return;
            float density = v.getResources().getDisplayMetrics().density;
            float left = 16 * density, right = w - 16 * density;
            float top = h * dockTopRatio, bottom = top + h * dockHeightRatio;
            float r = dockRadius * density;
            RectF rect = new RectF(left, top, right, bottom);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setColor(dockColor); p.setStyle(Paint.Style.FILL);
            c.drawRoundRect(rect, r, r, p);
            if (dockGlass) {
                Path clip = new Path(); clip.addRoundRect(rect, r, r, Path.Direction.CW);
                c.save(); c.clipPath(clip);
                LinearGradient hi = new LinearGradient(rect.left, rect.top, rect.left,
                        rect.top + rect.height() * 0.55f,
                        new int[]{0x45FFFFFF, 0x05FFFFFF, 0x00000000},
                        new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP);
                Paint gp = new Paint(Paint.ANTI_ALIAS_FLAG); gp.setShader(hi);
                c.drawRoundRect(rect, r, r, gp);
                c.restore();
                Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
                stroke.setStyle(Paint.Style.STROKE);
                stroke.setStrokeWidth(Math.max(1f, 1.2f * density));
                stroke.setColor(0x59FFFFFF);
                c.drawRoundRect(new RectF(rect.left + 1, rect.top + 1, rect.right - 1, rect.bottom - 1),
                        Math.max(0, r - 1), Math.max(0, r - 1), stroke);
            }
        } catch (Throwable e) { note("dock draw ERR " + e); }
    }

    /** 实时毛玻璃 View：系统 BackgroundBlurDrawable 模糊 + 液态玻璃前景 */
    public static class DockGlassView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float cornerPx = 0;
        private boolean glass = false;
        public DockGlassView(android.content.Context c) { super(c); }

        private Object getViewRootImpl() {
            try {
                Field af = View.class.getDeclaredField("mAttachInfo"); af.setAccessible(true);
                Object ai = af.get(this); if (ai == null) return null;
                Field vf = ai.getClass().getDeclaredField("mViewRootImpl"); vf.setAccessible(true);
                return vf.get(ai);
            } catch (Throwable e) { return null; }
        }

        /** 返回 true 表示系统实时模糊启用成功 */
        public boolean configure(String tag, int color, float cornerPx, boolean glass,
                                 int blurRadiusPx, boolean blurOn) {
            this.cornerPx = cornerPx;
            this.glass = glass;
            GradientDrawable gd = new GradientDrawable();
            gd.setShape(GradientDrawable.RECTANGLE);
            gd.setColor(color);
            gd.setCornerRadius(cornerPx);
            boolean ok = false;
            if (blurOn && blurRadiusPx > 0) {
                try {
                    Object vri = getViewRootImpl();
                    if (vri != null) {
                        Method create = vri.getClass().getDeclaredMethod("createBackgroundBlurDrawable");
                        create.setAccessible(true);
                        Object blurDrawable = create.invoke(vri);
                        if (blurDrawable != null) {
                            try {
                                Method sr = blurDrawable.getClass().getMethod("setBlurRadius", float.class);
                                sr.invoke(blurDrawable, (float) blurRadiusPx);
                            } catch (Throwable ignored) {}
                            try {
                                Method sc = blurDrawable.getClass().getMethod("setCornerRadius", float.class);
                                sc.invoke(blurDrawable, cornerPx);
                            } catch (Throwable ignored) {}
                            setBackground(new android.graphics.drawable.LayerDrawable(
                                    new android.graphics.drawable.Drawable[]{
                                            (android.graphics.drawable.Drawable) blurDrawable, gd}));
                            ok = true;
                            android.util.Log.i(tag, "BG_BLUR ok r=" + blurRadiusPx);
                        }
                    }
                } catch (Throwable e) { android.util.Log.i(tag, "BG_BLUR fail " + e); }
            }
            if (!ok) setBackground(gd);
            invalidate();
            return ok;
        }

        @Override protected void onDraw(Canvas c) {
            super.onDraw(c);
            if (!glass) return;
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            RectF rect = new RectF(0, 0, w, h);
            c.save();
            Path clip = new Path(); clip.addRoundRect(rect, cornerPx, cornerPx, Path.Direction.CW);
            c.clipPath(clip);
            LinearGradient hi = new LinearGradient(0, 0, 0, h * 0.55f,
                    new int[]{0x45FFFFFF, 0x05FFFFFF, 0x00000000},
                    new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP);
            paint.setShader(hi); c.drawRect(rect, paint);
            LinearGradient sh = new LinearGradient(0, h * 0.65f, 0, h,
                    new int[]{0x00000000, 0x2A000000}, new float[]{0f, 1f}, Shader.TileMode.CLAMP);
            paint.setShader(sh); c.drawRect(rect, paint);
            c.restore();
            paint.setShader(null);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Math.max(1f, 1.2f * getResources().getDisplayMetrics().density));
            paint.setColor(0x59FFFFFF);
            c.drawRoundRect(new RectF(1, 1, w - 1, h - 1),
                    Math.max(0, cornerPx - 1), Math.max(0, cornerPx - 1), paint);
            paint.setStyle(Paint.Style.FILL);
        }
    }

    private void note(String s) { try { log(4, TAG, s); } catch (Throwable ignored) {} }
}
