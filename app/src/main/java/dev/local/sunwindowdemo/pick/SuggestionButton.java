package dev.local.sunwindowdemo.pick;

import dev.local.sunwindowdemo.R;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.PorterDuff;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;

/**
 * Aicy 风格「快捷建议」圆形按钮：长按图片后在屏幕右下角弹出，用户点它才触发识别。
 *
 * 两种宿主：
 *   1) 方案一（系统原生识屏）：运行在模块 :bg 进程，有 root，用 TYPE_APPLICATION_OVERLAY 悬浮窗。
 *   2) 方案二（模块内置识屏）：运行在目标 App 进程（无 root、无悬浮窗权限），
 *      直接把按钮 View 加到当前 Activity 的 DecorView 上，同样贴右下角。
 * 两个方案共用同一个按钮外观与出现动画，点击或超时后自动移除。
 */
public final class SuggestionButton {
    private static final String TAG = "FlymeImgPick";
    private static final long AUTO_DISMISS_MS = 8000;

    private SuggestionButton() {}

    // ---------- 方案一：模块进程悬浮窗 ----------
    private static View sView;
    private static WindowManager sWM;

    static void show(final Context ctx, final Runnable onClick) {
        new Handler(Looper.getMainLooper()).post(() -> {
            dismiss(ctx);
            try {
                // 用 root 自动授予悬浮窗权限（模块进程已获 root）
                ensureOverlayPermission(ctx);

                sWM = (WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE);
                int type = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                        ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                        : WindowManager.LayoutParams.TYPE_PHONE;

                int iconSize = dp(ctx, 62); // 固定正方形，OVAL 才是正圆
                WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                        iconSize,
                        iconSize,
                        type,
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                                | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                        android.graphics.PixelFormat.TRANSLUCENT);
                // 用 TOP|START + 绝对像素坐标定位到右下角，避免某些 ROM 上
                // BOTTOM|END + 负偏移被算到屏幕外。
                android.util.DisplayMetrics dm = ctx.getResources().getDisplayMetrics();
                lp.gravity = Gravity.TOP | Gravity.START;
                // 紧贴右下角边缘（仿参考图：离右 24dp、离底 56dp，在导航栏上方）
                lp.x = dm.widthPixels - dp(ctx, 24) - iconSize;
                lp.y = dm.heightPixels - dp(ctx, 56) - iconSize;
                lp.windowAnimations = android.R.style.Animation_Dialog;

                sView = buildButton(ctx, () -> {
                    dismiss(ctx);
                    if (onClick != null) onClick.run();
                });
                sWM.addView(sView, lp);
                android.util.Log.i(TAG, "[SUGGEST] shown (overlay)");
                new Handler(Looper.getMainLooper()).postDelayed(() -> dismiss(ctx), AUTO_DISMISS_MS);
            } catch (Throwable t) {
                android.util.Log.e(TAG, "[SUGGEST] show failed: " + t);
                // 悬浮窗显示失败：降级为直接识屏，保证功能可用
                dismiss(ctx);
                if (onClick != null) onClick.run();
            }
        });
    }

    static void dismiss(Context ctx) {
        try {
            if (sView != null && sWM != null) {
                sWM.removeView(sView);
                android.util.Log.i(TAG, "[SUGGEST] dismissed (overlay)");
            }
        } catch (Throwable ignored) {
        }
        sView = null;
    }

    // ---------- 方案二：目标 App 进程挂在 Activity 窗口上 ----------
    private static View sActView;
    private static FrameLayout sActDecor;

    /**
     * 在目标 App 进程里显示建议按钮：加到当前 Activity 的 DecorView（FrameLayout 覆盖层），
     * 不需要悬浮窗权限。点击后从窗口移除并回调 onClick（由调用方执行 ImagePicker 提取）。
     */
    static void showOnActivity(final Activity act, final Runnable onClick) {
        new Handler(Looper.getMainLooper()).post(() -> {
            dismissOnActivity();
            try {
                if (act == null || act.isFinishing() || act.getWindow() == null) return;
                View decor = act.getWindow().getDecorView();
                if (!(decor instanceof FrameLayout)) return;

                sActDecor = (FrameLayout) decor;
                sActView = buildButton(act, () -> {
                    dismissOnActivity();
                    if (onClick != null) onClick.run();
                });
                FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                        dp(act, 62), dp(act, 62), Gravity.BOTTOM | Gravity.END);
                // 与方案一完全一致的右下角位置
                lp.rightMargin = dp(act, 24);
                lp.bottomMargin = dp(act, 56);
                sActDecor.addView(sActView, lp);
                android.util.Log.i(TAG, "[SUGGEST] shown (activity) " + act.getLocalClassName());
                new Handler(Looper.getMainLooper())
                        .postDelayed(() -> dismissOnActivity(), AUTO_DISMISS_MS);
            } catch (Throwable t) {
                android.util.Log.e(TAG, "[SUGGEST] showOnActivity failed: " + t);
                dismissOnActivity();
                // 按钮显示失败：降级为直接提取，保证功能可用
                if (onClick != null) onClick.run();
            }
        });
    }

    static void dismissOnActivity() {
        try {
            if (sActView != null && sActDecor != null) {
                sActDecor.removeView(sActView);
                android.util.Log.i(TAG, "[SUGGEST] dismissed (activity)");
            }
        } catch (Throwable ignored) {
        }
        sActView = null;
        sActDecor = null;
    }

    // ---------- 共用按钮外观 ----------

    /** 构造 Aicy 风格圆形磁贴：深色圆底 + 白色扫描图标 + 缩放淡入动画。 */
    private static View buildButton(Context ctx, Runnable onClick) {
        // 纯正圆磁贴：单个 ImageView 作圆底，图标用 scaleType 居中，天然正圆、不会歪。
        // （之前 LinearLayout 里图标+文字叠放在固定 62dp 里被挤压，文字才歪掉。）
        ImageView box = new ImageView(ctx);
        Drawable icon = scanIcon(ctx);
        box.setImageDrawable(icon);
        if (icon != null) {
            icon.setColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN);
        }
        box.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        box.setPadding(dp(ctx, 16), dp(ctx, 16), dp(ctx, 16), dp(ctx, 16));
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(Color.rgb(32, 34, 38));
        box.setBackground(bg);
        box.setElevation(dp(ctx, 6));
        box.setOnClickListener(v -> onClick.run());
        // 出现动画：从小放大 + 淡入（仿系统建议磁贴的弹出感）
        box.setAlpha(0f);
        box.setScaleX(0.7f);
        box.setScaleY(0.7f);
        box.animate().alpha(1f).scaleX(1f).scaleY(1f)
                .setDuration(220)
                .setInterpolator(new android.view.animation.DecelerateInterpolator())
                .start();
        return box;
    }

    /**
     * 扫描图标：优先从模块 APK 取 ic_scan（方案一/二图标完全一致）。
     * 目标 App 进程里 R.drawable.ic_scan 的整数 id 不属于宿主资源表，直接用会
     * NotFoundException，所以这里通过 getResourcesForApplication(模块包名) + getIdentifier 获取。
     * 万一失败，用代码画出同样的「四角框 + 中横线」作为兜底。
     */
    private static Drawable scanIcon(Context ctx) {
        try {
            android.content.res.Resources res = ctx.getPackageManager()
                    .getResourcesForApplication(Consts.ID);
            int id = res.getIdentifier("ic_scan", "drawable", Consts.ID);
            if (id != 0) {
                Drawable d = res.getDrawable(id, ctx.getTheme());
                if (d != null) return d.mutate();
            }
        } catch (Throwable t) {
            android.util.Log.i(TAG, "[SUGGEST] load module icon failed, fallback draw: " + t);
        }
        return drawnScanIcon(ctx);
    }

    /** 代码绘制的扫描图标兜底：四个取景角 + 中间一条横线。 */
    private static Drawable drawnScanIcon(Context ctx) {
        final float stroke = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP,
                1.6f, ctx.getResources().getDisplayMetrics());
        return new Drawable() {
            private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            {
                p.setColor(Color.WHITE);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(stroke);
                p.setStrokeCap(Paint.Cap.ROUND);
            }
            @Override public void draw(Canvas c) {
                android.graphics.Rect b = getBounds();
                float w = b.width(), h = b.height();
                float m = Math.max(stroke, w * 0.06f);
                float arm = w * 0.26f;
                // 左上
                c.drawLine(b.left + m, b.top + m + arm, b.left + m, b.top + m, p);
                c.drawLine(b.left + m, b.top + m, b.left + m + arm, b.top + m, p);
                // 右上
                c.drawLine(b.right - m - arm, b.top + m, b.right - m, b.top + m, p);
                c.drawLine(b.right - m, b.top + m, b.right - m, b.top + m + arm, p);
                // 左下
                c.drawLine(b.left + m, b.bottom - m - arm, b.left + m, b.bottom - m, p);
                c.drawLine(b.left + m, b.bottom - m, b.left + m + arm, b.bottom - m, p);
                // 右下
                c.drawLine(b.right - m - arm, b.bottom - m, b.right - m, b.bottom - m, p);
                c.drawLine(b.right - m, b.bottom - m - arm, b.right - m, b.bottom - m, p);
                // 中横线
                float cy = b.centerY();
                c.drawLine(b.left + m, cy, b.right - m, cy, p);
            }
            @Override public void setAlpha(int a) { p.setAlpha(a); }
            @Override public void setColorFilter(ColorFilter cf) { p.setColorFilter(cf); }
            @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
        };
    }

    /** 用 root 授予悬浮窗权限（仅方案一的模块进程已有 root）。 */
    private static void ensureOverlayPermission(Context ctx) {
        try {
            String pkg = ctx.getPackageName();
            Process p = Su.exec("appops set " + pkg + " SYSTEM_ALERT_WINDOW allow");
            p.waitFor();
        } catch (Throwable ignored) {
        }
    }

    private static int dp(Context ctx, float v) {
        return Math.round(v * ctx.getResources().getDisplayMetrics().density);
    }
}
