package dev.local.sunwindowdemo.pick;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.os.Build;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.ImageView;

/**
 * 静默遮罩：把触发瞬间的屏幕画面冻成静态图盖在最上层，
 * 让「切最近任务 → 点选择」的整个过程看不见。面板出现后 remove。
 *
 * 注意：Android 会对 FLAG_NOT_TOUCHABLE 且 alpha > 0.8 的窗口强制
 * 把 alpha 压到 0.8（日志里会写 "setting alpha to 0.80"），
 * 所以单层 alpha=1.0 根本盖不住。这里叠 LAYERS 层 alpha=0.78 的
 * 同一张图：合成后剩余透明度 = (1-0.78)^5 ≈ 0.05%，肉眼完全不透明，
 * 同时每层仍 NOT_TOUCHABLE，输入注入照常穿透到 Launcher。
 * 不修改任何系统设置。
 */
final class FrozenOverlay {
    private static final int LAYERS = 5;
    private static final float LAYER_ALPHA = 0.78f;

    private static final View[] sViews = new View[LAYERS];
    private static WindowManager sWm;
    private static Bitmap sBm;

    private FrozenOverlay() {}

    static void show(Context ctx, String pngPath) {
        hide(ctx);
        try {
            sBm = BitmapFactory.decodeFile(pngPath);
            if (sBm == null) {
                Log.e("FlymeImgPick", "[Frozen] decode failed: " + pngPath);
                return;
            }
            sWm = (WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE);
            int type = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                    ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                    : WindowManager.LayoutParams.TYPE_PHONE;

            for (int i = 0; i < LAYERS; i++) {
                ImageView iv = new ImageView(ctx);
                iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                iv.setImageBitmap(sBm);
                iv.setBackgroundColor(Color.BLACK);

                WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                        WindowManager.LayoutParams.MATCH_PARENT,
                        WindowManager.LayoutParams.MATCH_PARENT, type,
                        WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                                | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                                | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                                | WindowManager.LayoutParams.FLAG_FULLSCREEN,
                        PixelFormat.TRANSLUCENT);
                lp.alpha = LAYER_ALPHA;   // 必须 <= 0.8，否则被系统强制改写
                lp.dimAmount = 0f;
                lp.gravity = Gravity.FILL;
                sWm.addView(iv, lp);
                sViews[i] = iv;
            }
            Log.i("FlymeImgPick", "[Frozen] overlay shown layers=" + LAYERS
                    + " alpha=" + LAYER_ALPHA);
        } catch (Throwable t) {
            Log.e("FlymeImgPick", "[Frozen] show failed: " + t);
        }
    }

    static void hide(Context ctx) {
        if (sWm != null) {
            for (int i = 0; i < LAYERS; i++) {
                if (sViews[i] != null) {
                    try {
                        sWm.removeView(sViews[i]);
                    } catch (Throwable ignored) {
                    }
                    sViews[i] = null;
                }
            }
        }
        sWm = null;
        if (sBm != null) {
            try {
                sBm.recycle();
            } catch (Throwable ignored) {
            }
            sBm = null;
        }
    }
}
