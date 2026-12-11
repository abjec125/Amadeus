package dev.local.sunwindowdemo.features.recents;

import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.*;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.graphics.Color;
import android.graphics.drawable.*;
import android.util.TypedValue;
import android.view.Gravity;
import java.io.*;

/**
 * Amadeus 多任务增强：屏幕底部中间一个常驻的"全部清除"按钮。
 *
 * ★ 最终架构（v9.0）：只用自建代理 TextView（挂 DecorView，固定底部），
 *   点击时调原生 ClearAllButton.performClick() 触发系统清除逻辑。
 *
 *   keepNative 开关（配置文件 useNative，兼容旧字段名）：
 *     false（默认）= 隐藏系统原生清除按钮，只显示底部代理按钮；
 *     true         = 系统原生按钮保持系统原样（右划到尽头才显示），底部代理按钮也常驻 —— 两个按钮并存。
 *
 *   代理按钮不绑在卡片堆里，所以：卡片不多位、滑动不跟跑、不消失、点击有效。
 *   改参数不崩：blur drawable 全局只 create 一次，参数变化只调 setter 原地更新。
 */
public final class RecentsModule extends XposedModule {
    private static final String TAG = "AmadeusRecents";
    static final String CONF = "/data/local/tmp/recents.conf";

    private boolean eligible, attempted;
    private boolean moduleEnabled = true;    // 功能总开关（recents.conf enabled），false 时完全不干预系统
    private boolean keepNative = false;      // 是否保留系统原生按钮（false=隐藏，只留代理；true=两个按钮并存）
    private boolean clearBottom = true;
    private float bottomMarginDp = 150f;
    private boolean alwaysShow = true;
    private boolean centerX = true;
    private String buttonText = "全部清除";
    private float buttonWidthDp = 0f;
    private float buttonHeightDp = 36f;
    private boolean buttonBlur = true;
    private float buttonBlurRadius = 20f;
    private int buttonColor = 0x66FFFFFF;

    private View cabRef = null;              // 原生 ClearAllButton（仅用于 performClick + 判断是否在多任务）
    private View actionsRef = null;          // 截图/选择按钮容器（显隐信号）
    private TextView proxy = null;           // 自建底部代理按钮
    private boolean syncRunning = false;
    private boolean lastKeepNative = false;  // 检测开关切换

    // blur drawable 全局只创建一次（反复 create 会耗尽系统 blur 资源 → dock 一起失效）
    private Object cachedBlur = null;
    private GradientDrawable cachedColor = null;
    private LayerDrawable cachedLayer = null;
    private int appliedKey = Integer.MIN_VALUE;
    private long confModified = -1;

    @Override public void onModuleLoaded(ModuleLoadedParam p) {
        eligible = !p.isSystemServer() && "com.google.android.apps.nexuslauncher".equals(p.getProcessName());
        note("MODULE_LOADED eligible=" + eligible);
    }

    @Override public synchronized void onPackageLoaded(PackageLoadedParam p) {
        if (!eligible || attempted) return;
        if (!"com.google.android.apps.nexuslauncher".equals(p.getPackageName())) return;
        attempted = true;
        loadConf();
        ClassLoader cl = p.getDefaultClassLoader();
        try {
            Class<?> cab = Class.forName("com.android.quickstep.views.ClearAllButton", false, cl);
            Method onLayout = findMethod(cab, "onLayout");
            if (onLayout == null) { note("NO onLayout"); return; }
            onLayout.setAccessible(true);
            hook(onLayout).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
                Object result = chain.proceed();
                try {
                    Object self = chain.getThisObject();
                    if ("com.android.quickstep.views.ClearAllButton".equals(self.getClass().getName())) {
                        cabRef = (View) self;
                        startSync();
                    }
                } catch (Throwable e) { note("hook ERR " + e); }
                return result;
            });
            note("READY recents hook=true keepNative=" + keepNative);
        } catch (Throwable e) { note("FAILED " + e); }
    }

    private void startSync() {
        if (syncRunning) return;
        syncRunning = true;
        try {
            lastKeepNative = keepNative;
            android.view.Choreographer.getInstance().postFrameCallback(new android.view.Choreographer.FrameCallback() {
                @Override public void doFrame(long frameTimeNanos) {
                    try {
                        loadConf();
                        if (!moduleEnabled) {
                            // 总开关关闭：隐藏代理、恢复系统原生按钮原样，完全不干预。
                            if (proxy != null && proxy.getVisibility() != View.GONE)
                                proxy.setVisibility(View.GONE);
                            if (cabRef != null && cabRef.isAttachedToWindow()
                                    && (cabRef.getAlpha() != 1f || cabRef.getVisibility() != View.VISIBLE)) {
                                cabRef.setAlpha(1f);
                                cabRef.setVisibility(View.VISIBLE);
                            }
                            lastKeepNative = true;  // 下次开启时强制走一次 restore
                            return;
                        }
                        if (keepNative != lastKeepNative) {
                            note("MODE_SWITCH " + (lastKeepNative ? "keepNative" : "hideNative")
                                    + " -> " + (keepNative ? "keepNative" : "hideNative"));
                            restoreCabState();
                            lastKeepNative = keepNative;
                        }
                        if (cabRef != null && cabRef.isAttachedToWindow()) {
                            if (actionsRef == null || !actionsRef.isAttachedToWindow())
                                actionsRef = findActionsView(cabRef.getRootView());
                            // ★ 保持系统原生按钮原样：完全不碰它的 alpha/visibility/translation/parent。
                            //   只在 hideNative 模式下隐藏它（点击逻辑仍保留，供代理 performClick 转发）。
                            if (!keepNative) {
                                if (cabRef.getAlpha() != 0f) cabRef.setAlpha(0f);
                                if (cabRef.getVisibility() != View.INVISIBLE) cabRef.setVisibility(View.INVISIBLE);
                            }
                            ensureProxy();
                            syncProxyFrame();
                        } else {
                            if (proxy != null && proxy.getVisibility() != View.GONE)
                                proxy.setVisibility(View.GONE);
                        }
                    } catch (Throwable ignored) {}
                    android.view.Choreographer.getInstance().postFrameCallback(this);
                }
            });
            note("sync started keepNative=" + keepNative);
        } catch (Throwable e) { note("sync ERR " + e); syncRunning = false; }
    }

    /** 开关切换时：把系统原生按钮恢复到它本来的状态（不再被我们隐藏），或重新隐藏。 */
    private void restoreCabState() {
        if (cabRef == null) return;
        try {
            cabRef.setX(0f); cabRef.setY(0f);
            cabRef.setTranslationX(0f); cabRef.setTranslationY(0f);
            if (keepNative) {
                cabRef.setAlpha(1f);
                cabRef.setVisibility(View.VISIBLE);
            } else {
                cabRef.setAlpha(0f);
                cabRef.setVisibility(View.INVISIBLE);
            }
        } catch (Throwable ignored) {}
    }

    /** 递归查找截图/选择按钮容器 OverviewActionsView（Pixel 上类名 NexusOverviewActionsView） */
    private View findActionsView(View v) {
        if (v == null) return null;
        if (v.getClass().getName().contains("OverviewActionsView")) return v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                View found = findActionsView(g.getChildAt(i));
                if (found != null) return found;
            }
        }
        return null;
    }

    // ==================== 底部代理按钮 ====================

    private void ensureProxy() {
        if (proxy != null && proxy.getParent() != null) return;
        if (proxy != null && proxy.getParent() instanceof ViewGroup)
            ((ViewGroup) proxy.getParent()).removeView(proxy);
        View root = cabRef.getRootView();
        if (!(root instanceof ViewGroup)) return;
        ViewGroup host = (ViewGroup) root;

        TextView tv = new TextView(cabRef.getContext());
        tv.setText(buttonText);
        tv.setTextColor(Color.rgb(28, 28, 30));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f);
        tv.setGravity(Gravity.CENTER);
        float density = cabRef.getResources().getDisplayMetrics().density;
        int padX = Math.round(16 * density);
        tv.setPadding(padX, 0, padX, 0);
        GradientDrawable init = new GradientDrawable();
        init.setShape(GradientDrawable.RECTANGLE);
        init.setCornerRadius(Math.round(20 * density));
        init.setColor(buttonColor);
        tv.setBackground(init);
        tv.setClickable(true);
        tv.setVisibility(View.GONE);
        tv.setOnClickListener(v -> {
            try { if (cabRef != null) cabRef.performClick(); }
            catch (Throwable e) { note("proxy click ERR " + e); }
        });
        tv.setMinWidth(Math.round(80 * density));
        int w = buttonWidthDp > 0 ? Math.round(buttonWidthDp * density) : ViewGroup.LayoutParams.WRAP_CONTENT;
        host.addView(tv, new ViewGroup.LayoutParams(w, Math.round(buttonHeightDp * density)));
        proxy = tv;
        cachedBlur = null; cachedColor = null; cachedLayer = null; appliedKey = Integer.MIN_VALUE;
        note("proxy added");
    }

    /** 是否真在多任务界面：截图/选择子按钮至少一个 VISIBLE（只看可见性，不看 alpha，避免滑动时 alpha 波动误判）。 */
    private boolean inRecentsByVisibility() {
        if (actionsRef == null || !actionsRef.isAttachedToWindow()) return false;
        if (actionsRef.getVisibility() != View.VISIBLE || actionsRef.getWindowVisibility() != View.VISIBLE) return false;
        if (actionsRef instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) actionsRef;
            for (int i = 0; i < g.getChildCount(); i++) {
                if (g.getChildAt(i).getVisibility() == View.VISIBLE) return true;
            }
            return false;  // 桌面态：子按钮全 GONE
        }
        return true;
    }

    /** 读取截图按钮容器里子按钮的最小 alpha —— 代理按钮显隐信号 */
    private float actionsAlpha() {
        if (actionsRef == null || !actionsRef.isAttachedToWindow()) return 0f;
        float min = actionsRef.getAlpha();
        if (actionsRef instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) actionsRef;
            boolean anyVisibleChild = false;
            float childMin = 1f;
            for (int i = 0; i < g.getChildCount(); i++) {
                View c = g.getChildAt(i);
                if (c.getVisibility() == View.VISIBLE) {
                    anyVisibleChild = true;
                    childMin = Math.min(childMin, c.getAlpha());
                }
            }
            if (anyVisibleChild) min = Math.min(min, childMin);
            else return 0f;
        }
        return min;
    }

    private void syncProxyFrame() {
        if (proxy == null || proxy.getParent() == null) return;

        // 显隐：跟随截图按钮，但用 visibility 而非 alpha（滑动时 alpha 会波动导致误隐藏）。
        // 桌面兜底：截图子按钮全 GONE → 隐藏，防止代理残留桌面。
        boolean inRecents = inRecentsByVisibility();
        float signal = actionsAlpha();
        if (!clearBottom || !inRecents || signal < 0.9f) {
            if (proxy.getVisibility() != View.GONE) proxy.setVisibility(View.GONE);
            return;
        }
        if (proxy.getVisibility() == View.GONE) proxy.setVisibility(View.VISIBLE);
        if (proxy.getAlpha() < 1f) proxy.setAlpha(1f);

        if (!buttonText.equals(proxy.getText().toString())) proxy.setText(buttonText);
        refreshBackgroundIfNeeded();

        float density = proxy.getResources().getDisplayMetrics().density;
        int screenW = proxy.getResources().getDisplayMetrics().widthPixels;
        int screenH = proxy.getResources().getDisplayMetrics().heightPixels;
        int[] hostLoc = new int[2];
        ((View) proxy.getParent()).getRootView().getLocationOnScreen(hostLoc);
        int w = proxy.getWidth(), h = proxy.getHeight();
        float left = centerX ? (screenW - w) / 2f - hostLoc[0] : -hostLoc[0];
        float top = screenH - bottomMarginDp * density - h - hostLoc[1];
        if (Math.abs(proxy.getX() - left) > 1f) proxy.setX(left);
        if (Math.abs(proxy.getY() - top) > 1f) proxy.setY(top);
    }

    /**
     * 模糊 drawable 全局只创建一次，参数变化只调 setter 原地更新。
     * 反复 createBackgroundBlurDrawable 会耗尽系统 blur 资源，导致 dock 一起失效。
     */
    private void applyBackground() {
        if (proxy == null) return;
        float density = proxy.getResources().getDisplayMetrics().density;
        int corner = Math.round(20 * density);
        if (cachedColor == null) {
            cachedColor = new GradientDrawable();
            cachedColor.setShape(GradientDrawable.RECTANGLE);
        }
        cachedColor.setCornerRadius(corner);
        cachedColor.setColor(buttonColor);
        android.graphics.drawable.Drawable bg = cachedColor;
        if (buttonBlur && buttonBlurRadius > 0) {
            if (cachedBlur == null) {
                try {
                    Object vri = getViewRootImpl(proxy);
                    if (vri != null) {
                        Method create = vri.getClass().getDeclaredMethod("createBackgroundBlurDrawable");
                        create.setAccessible(true);
                        cachedBlur = create.invoke(vri);
                        note("BLUR created once");
                    }
                } catch (Throwable e) { note("BLUR create fail " + e); }
            }
            if (cachedBlur != null) {
                try {
                    cachedBlur.getClass().getMethod("setBlurRadius", float.class)
                            .invoke(cachedBlur, buttonBlurRadius * density);
                } catch (Throwable ignored) {}
                try {
                    cachedBlur.getClass().getMethod("setCornerRadius", float.class)
                            .invoke(cachedBlur, (float) corner);
                } catch (Throwable ignored) {}
                if (cachedLayer == null || cachedLayer.getNumberOfLayers() != 2) {
                    cachedLayer = new LayerDrawable(new android.graphics.drawable.Drawable[]{
                            (android.graphics.drawable.Drawable) cachedBlur, cachedColor});
                }
                bg = cachedLayer;
            }
        }
        proxy.setBackground(bg);
    }

    private void refreshBackgroundIfNeeded() {
        if (proxy == null) return;
        int key = (buttonBlur ? 1 : 0) ^ Float.floatToIntBits(buttonBlurRadius) ^ buttonColor
                ^ Float.floatToIntBits(buttonWidthDp) ^ Float.floatToIntBits(buttonHeightDp);
        if (key == appliedKey) return;
        appliedKey = key;
        applyBackground();
        float density = proxy.getResources().getDisplayMetrics().density;
        ViewGroup.LayoutParams lp = proxy.getLayoutParams();
        if (lp != null) {
            lp.height = Math.round(buttonHeightDp * density);
            lp.width = buttonWidthDp > 0 ? Math.round(buttonWidthDp * density) : ViewGroup.LayoutParams.WRAP_CONTENT;
            proxy.setLayoutParams(lp);
        }
    }

    private Object getViewRootImpl(View v) {
        try {
            Field af = View.class.getDeclaredField("mAttachInfo"); af.setAccessible(true);
            Object ai = af.get(v); if (ai == null) return null;
            Field vf = ai.getClass().getDeclaredField("mViewRootImpl"); vf.setAccessible(true);
            return vf.get(ai);
        } catch (Throwable e) { return null; }
    }

    private void loadConf() {
        boolean c_enabled = true, c_keepNative = false, c_clear = true, c_always = true, c_center = true, c_blur = true;
        float c_margin = 150f, c_w = 0f, c_h = 36f, c_r = 20f;
        int c_color = 0x66FFFFFF;
        String c_text = "全部清除";
        try {
            File f = new File(CONF);
            long mt = f.lastModified();
            if (mt == confModified) return;
            BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(f), "UTF-8"));
            String line;
            int lines = 0;
            while ((line = r.readLine()) != null) {
                line = line.trim();
                int eq = line.indexOf('=');
                if (eq < 0 || line.startsWith("#")) continue;
                String k = line.substring(0, eq).trim(), v = line.substring(eq + 1).trim();
                if (v.isEmpty()) continue;
                try {
                    if (k.equals("enabled")) c_enabled = Boolean.parseBoolean(v);
                    // useNative 是旧字段名，这里复用为 keepNative（是否保留系统原生按钮）
                    else if (k.equals("useNative") || k.equals("keepNative")) c_keepNative = Boolean.parseBoolean(v);
                    else if (k.equals("clearBottom")) c_clear = Boolean.parseBoolean(v);
                    else if (k.equals("bottomMargin")) c_margin = Float.parseFloat(v);
                    else if (k.equals("alwaysShow")) c_always = Boolean.parseBoolean(v);
                    else if (k.equals("centerX")) c_center = Boolean.parseBoolean(v);
                    else if (k.equals("buttonText")) c_text = v;
                    else if (k.equals("buttonWidth")) c_w = Float.parseFloat(v);
                    else if (k.equals("buttonHeight")) c_h = Float.parseFloat(v);
                    else if (k.equals("buttonBlur")) c_blur = Boolean.parseBoolean(v);
                    else if (k.equals("buttonBlurRadius")) c_r = Float.parseFloat(v);
                    else if (k.equals("buttonColor")) c_color = (int) Long.parseLong(v, 16);
                } catch (Throwable ignored) {}
                lines++;
            }
            r.close();
            if (lines < 4) return;   // 半成品文件，保留上次值
            confModified = mt;
            moduleEnabled = c_enabled;
            keepNative = c_keepNative;
            clearBottom = c_clear; alwaysShow = c_always; centerX = c_center; buttonBlur = c_blur;
            bottomMarginDp = c_margin; buttonText = c_text;
            buttonWidthDp = c_w; buttonHeightDp = c_h;
            buttonBlurRadius = c_r; buttonColor = c_color;
        } catch (Throwable ignored) {}
    }

    private static Method findMethod(Class<?> c, String name) {
        Class<?> cur = c;
        while (cur != null) {
            for (Method m : cur.getDeclaredMethods())
                if (m.getName().equals(name)) return m;
            cur = cur.getSuperclass();
        }
        return null;
    }
    private void note(String s) {
        try { log(4, TAG, s); } catch (Throwable ignored) {}
        try { android.util.Log.i(TAG, s); } catch (Throwable ignored) {}
    }
}
