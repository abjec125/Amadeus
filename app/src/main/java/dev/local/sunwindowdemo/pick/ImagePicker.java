package dev.local.sunwindowdemo.pick;

import android.app.Activity;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.view.PixelCopy;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.OutputStream;
import java.lang.reflect.Method;



/** 提取面板：ImageView 取原图，自绘界面（浏览器 / Chromium）抓窗口后自动裁剪。 */
final class ImagePicker {

    private static Handler sHandler;

    private static Handler handler() {
        if (sHandler == null) sHandler = new Handler(Looper.getMainLooper());
        return sHandler;
    }
    /** 提取面板由系统 Sharesheet 承担，这里只标记“刚触发过提取”，用于抑制原生长按菜单。 */
    private static volatile boolean sActive;

    private ImagePicker() {}

    static boolean isShowing() {
        return sActive;
    }

    static void onLongPress(Activity activity, float x, float y, int slop) {
        if (!handler().getLooper().isCurrentThread()) {
            handler().post(() -> onLongPress(activity, x, y, slop));
            return;
        }
        if (activity == null || activity.isFinishing() || isShowing()) return;

        View decor = activity.getWindow() == null ? null : activity.getWindow().getDecorView();
        if (decor == null) return;

        int[] loc = new int[2];
        decor.getLocationOnScreen(loc);
        View hit = findViewAt(decor, loc[0] + x, loc[1] + y);
        log("onLongPress hit=" + (hit == null ? "null" : hit.getClass().getName()));
        Bitmap exact = extractFromView(hit);
        if (exact != null) {
            log("ImageView 原图提取: " + hit.getClass().getName()
                    + " " + exact.getWidth() + "x" + exact.getHeight());
            showPanel(activity, exact);
            return;
        }
        captureWindow(activity, x, y);
    }

    /** 从当前 View 找可提取的 Drawable；支持 Fresco 等自定义图片 View。 */
    private static Bitmap extractFromView(View view) {
        if (view == null) return null;
        Drawable drawable = null;
        if (view instanceof ImageView) {
            drawable = ((ImageView) view).getDrawable();
        }
        if (drawable == null) drawable = callDrawable(view, "getDrawable");
        if (drawable == null) drawable = callDrawable(view, "getTopLevelDrawable");
        if (drawable == null) drawable = callDrawable(view, "getImageDrawable");
        return toBitmap(drawable);
    }

    private static Drawable callDrawable(View view, String name) {
        try {
            Method m = view.getClass().getMethod(name);
            Object o = m.invoke(view);
            return o instanceof Drawable ? (Drawable) o : null;
        } catch (Throwable t) {
            return null;
        }
    }

    private static Bitmap toBitmap(Drawable drawable) {
        if (drawable == null) return null;
        try {
            if (drawable instanceof BitmapDrawable) {
                Bitmap b = ((BitmapDrawable) drawable).getBitmap();
                if (b != null && !b.isRecycled() && b.getWidth() >= 96 && b.getHeight() >= 96) return b;
            }
            int w = drawable.getIntrinsicWidth();
            int h = drawable.getIntrinsicHeight();
            if (w < 96 || h < 96) return null;
            float scale = Math.min(1f, 4096f / Math.max(w, h));
            w = Math.max(96, (int) (w * scale));
            h = Math.max(96, (int) (h * scale));
            Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            drawable.setBounds(0, 0, w, h);
            drawable.draw(new Canvas(b));
            return b;
        } catch (Throwable t) {
            return null;
        }
    }

    private static View findViewAt(View view, float absX, float absY) {
        if (view == null || view.getVisibility() != View.VISIBLE || !view.isShown()) return null;
        int[] loc = new int[2];
        view.getLocationOnScreen(loc);
        if (absX < loc[0] || absX > loc[0] + view.getWidth()
                || absY < loc[1] || absY > loc[1] + view.getHeight()) return null;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = group.getChildCount() - 1; i >= 0; i--) {
                View hit = findViewAt(group.getChildAt(i), absX, absY);
                if (hit != null) return hit;
            }
        }
        return view;
    }

    private static void captureWindow(final Activity activity, final float x, final float y) {
        try {
            Window window = activity.getWindow();
            View decor = window == null ? null : window.getDecorView();
            if (decor == null || decor.getWidth() <= 0 || decor.getHeight() <= 0) return;
            final Bitmap full = Bitmap.createBitmap(decor.getWidth(), decor.getHeight(),
                    Bitmap.Config.ARGB_8888);
            PixelCopy.request(window, full, result -> {
                if (result == PixelCopy.SUCCESS) {
                    showPanel(activity, autoCrop(full, x, y));
                } else {
                    log("PixelCopy 失败: " + result + "，改用 View 绘制");
                    fallbackDraw(activity, decor, x, y);
                }
            }, handler());
        } catch (Throwable t) {
            log("PixelCopy 异常: " + t);
            View decor = activity.getWindow() == null ? null : activity.getWindow().getDecorView();
            if (decor != null) fallbackDraw(activity, decor, x, y);
        }
    }

    private static void fallbackDraw(Activity activity, View decor, float x, float y) {
        try {
            Bitmap full = Bitmap.createBitmap(decor.getWidth(), decor.getHeight(), Bitmap.Config.ARGB_8888);
            decor.draw(new Canvas(full));
            showPanel(activity, autoCrop(full, x, y));
        } catch (Throwable t) {
            log("View 绘制失败: " + t);
        }
    }

    /**
     * 以长按点为锚点，用“行/列颜色波动”估算图片边界。
     * 浏览器里白色网页背景 + 黑白漫画效果很好；照片等场景会退化为长按点附近的居中裁剪。
     */
    /**
     * 以长按点为锚点，按“与页面背景色的差异”找内容块边界。
     * 漫画/网页：格子外围是纯色背景，能切出单个格子；
     * 全屏看图：整屏都是内容，直接返回原图不裁。
     */
    private static Bitmap autoCrop(Bitmap full, float x, float y) {
        int fw = full.getWidth();
        int fh = full.getHeight();
        int sw = Math.min(400, fw);
        int sh = Math.max(1, (int) (fh * (sw / (float) fw)));
        Bitmap small = Bitmap.createScaledBitmap(full, sw, sh, true);
        int[] px = new int[sw * sh];
        small.getPixels(px, 0, sw, 0, 0, sw, sh);

        // 1) 四角取众数作为页面背景色
        int[] corners = {px[0], px[sw - 1], px[(sh - 1) * sw], px[sh * sw - 1]};
        int bg = corners[0], best = 0;
        for (int i = 0; i < 4; i++) {
            int cnt = 0;
            for (int j = 0; j < 4; j++) if (closeColor(corners[i], corners[j])) cnt++;
            if (cnt > best) { best = cnt; bg = corners[i]; }
        }
        int br = Color.red(bg), bgc = Color.green(bg), bb = Color.blue(bg);

        // 2) 内容像素：与背景色差异明显
        boolean[] content = new boolean[sw * sh];
        for (int i = 0; i < px.length; i++) {
            int c = px[i];
            int d = Math.abs(Color.red(c) - br)
                    + Math.abs(Color.green(c) - bgc)
                    + Math.abs(Color.blue(c) - bb);
            content[i] = d > 100;
        }

        // 3) 行/列内容密度
        float[] row = new float[sh];
        for (int r = 0; r < sh; r++) {
            int cnt = 0;
            for (int c = 0; c < sw; c++) if (content[r * sw + c]) cnt++;
            row[r] = cnt / (float) sw;
        }
        float[] col = new float[sw];
        for (int c = 0; c < sw; c++) {
            int cnt = 0;
            for (int r = 0; r < sh; r++) if (content[r * sw + c]) cnt++;
            col[c] = cnt / (float) sh;
        }

        int cx = clamp((int) (x / fw * sw), 0, sw - 1);
        int cy = clamp((int) (y / fh * sh), 0, sh - 1);
        int top = expand(row, cy, -1, sh);
        int bottom = expand(row, cy, 1, sh);
        int left = expand(col, cx, -1, sw);
        int right = expand(col, cx, 1, sw);

        float sx = fw / (float) sw;
        float sy = fh / (float) sh;
        int l = Math.round(left * sx);
        int t = Math.round(top * sy);
        int r = Math.round((right + 1) * sx);
        int b = Math.round((bottom + 1) * sy);
        int bw = r - l;
        int bh = b - t;
        log("crop bg=" + bg + " box=" + l + "," + t + "," + r + "," + b
                + " full=" + fw + "x" + fh);

        // 全屏内容（看图器/照片）→ 不裁，直接返回原图
        if (bw > fw * 0.93f && bh > fh * 0.93f) return full;

        // 检测失败（太小）→ 以长按点为中心的合理区域
        if (bw < fw * 0.06f || bh < fh * 0.06f) {
            bw = Math.round(fw * 0.6f);
            bh = Math.round(fh * 0.5f);
            l = clamp(Math.round(x - bw / 2f), 0, fw - bw);
            t = clamp(Math.round(y - bh / 2f), 0, fh - bh);
            r = l + bw;
            b = t + bh;
        }
        l = clamp(l, 0, fw - 1);
        t = clamp(t, 0, fh - 1);
        r = clamp(Math.max(l + 32, r), 1, fw);
        b = clamp(Math.max(t + 32, b), 1, fh);
        try {
            return Bitmap.createBitmap(full, l, t, r - l, b - t);
        } catch (Throwable e) {
            return full;
        }
    }

    private static boolean closeColor(int a, int b) {
        return Math.abs(Color.red(a) - Color.red(b)) < 30
                && Math.abs(Color.green(a) - Color.green(b)) < 30
                && Math.abs(Color.blue(a) - Color.blue(b)) < 30;
    }

    private static int expand(float[] values, int start, int dir, int size) {
        int pos = start;
        int quiet = 0;
        while (pos + dir >= 0 && pos + dir < size && quiet < 4) {
            pos += dir;
            if (values[pos] > 0.04f) quiet = 0; else quiet++;
        }
        return pos;
    }

    private static int luminance(int color) {
        return (Color.red(color) * 299 + Color.green(color) * 587 + Color.blue(color) * 114) / 1000;
    }

    private static int clamp(int v, int lo, int hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    /**
     * 走透明中转页：先把图片写入 MediaStore，再交给模块自己的 FileProvider，
     * 这样系统 Sharesheet 能加载大图预览并显示复制 / 保存按钮。
     */
    private static void showPanel(final Activity activity, final Bitmap bitmap) {
        if (bitmap == null || activity.isFinishing()) return;
        handler().post(() -> {
            try {
                Uri uri = saveBitmap(activity, bitmap);
                // 显式把 MediaStore 图片读权限授给模块进程，中转页才能读回图片
                activity.grantUriPermission(Consts.ID, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
                Intent relay = new Intent();
                relay.setClassName(Consts.ID, SystemShareActivity.class.getName());
                relay.putExtra(SystemShareActivity.EXTRA_URI, uri);
                relay.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                activity.startActivity(relay);
                sActive = true;
                handler().postDelayed(() -> sActive = false, 5000);
            } catch (Throwable t) {
                log("system share failed: " + t);
                toast(activity, "提取失败: " + t.getMessage());
            }
        });
    }

    private static Button button(Context ctx, float density, String text) {
        Button b = new Button(ctx);
        b.setText(text);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        return b;
    }

    private static int dp(float density, float value) {
        return Math.round(value * density);
    }

    private static Uri saveBitmap(Context ctx, Bitmap bitmap) throws Exception {
        ContentValues values = new ContentValues();
        values.put(MediaStore.Images.Media.DISPLAY_NAME,
                "FlymeExtract_" + System.currentTimeMillis() + ".png");
        values.put(MediaStore.Images.Media.MIME_TYPE, "image/png");
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            values.put(MediaStore.Images.Media.RELATIVE_PATH,
                    Environment.DIRECTORY_PICTURES + "/FlymeExtract");
            values.put(MediaStore.Images.Media.IS_PENDING, 1);
        }
        Uri uri = ctx.getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
        if (uri == null) throw new Exception("MediaStore 返回空 URI");
        OutputStream os = ctx.getContentResolver().openOutputStream(uri);
        if (os == null) throw new Exception("无法打开输出流");
        try {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, os);
            os.flush();
        } finally {
            os.close();
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ContentValues done = new ContentValues();
            done.put(MediaStore.Images.Media.IS_PENDING, 0);
            ctx.getContentResolver().update(uri, done, null, null);
        }
        return uri;
    }

    private static void toast(Context ctx, String text) {
        try {
            Toast.makeText(ctx, text, Toast.LENGTH_SHORT).show();
        } catch (Throwable ignored) {}
    }

    private static void log(String msg) {
        android.util.Log.i("AmadeusPick", msg);
    }
}
