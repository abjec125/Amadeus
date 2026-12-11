package dev.local.sunwindowdemo.features.drawer;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

import java.util.List;

/**
 * iOS 式全铺桌面覆盖层：app 图标网格常驻铺满桌面，左右滑翻页，点击启动 app。
 * 无高斯模糊、无搜索框、无页码点——原生壁纸透过淡蒙层可见。
 * 触摸由 DrawerModule hook DragLayer.dispatchTouchEvent 转发进来。
 */
public final class DrawerRootView extends View {
    private final Paint iconBg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rectF = new RectF();
    private final Rect dst = new Rect();

    private List<AppLoader.App> apps = java.util.Collections.emptyList();
    private DrawerConfig cfg;
    private boolean open = false;
    private int page = 0;
    private int totalPages = 1;

    private float downX, downY, lastX;
    private boolean dragging = false;
    private static final float SLOP = 30f;

    private int gridTop, gridBottom, cellW, cellH;
    private float density = 1f;

    public DrawerRootView(Context c) { super(c); init(); }

    private void init() {
        density = getResources().getDisplayMetrics().density;
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setColor(Color.WHITE);
        reload();
    }

    void setConfig(DrawerConfig c) {
        boolean changed = cfg == null || cfg.columns != c.columns || cfg.rows != c.rows;
        cfg = c;
        if (changed) { page = 0; computeGeometry(); }
        invalidate();
    }

    void reload() {
        apps = AppLoader.load(getContext());
        totalPages = Math.max(1, (apps.size() + perPage() - 1) / perPage());
        if (page >= totalPages) page = totalPages - 1;
        invalidate();
    }

    void show() {
        if (open) return;
        open = true;
        reload();
        // 淡半透明蒙层：压暗原生桌面图标，同时让原生壁纸透出来
        setBackgroundColor(0x660A1428);
        setClickable(true);
        bringToFront();
        setAlpha(0f);
        animate().alpha(1f).setDuration(220)
                .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
        invalidate(); postInvalidate();
    }

    void hide() {
        if (!open) return;
        open = false;
        setClickable(false);
        animate().alpha(0f).setDuration(180)
                .setInterpolator(new android.view.animation.AccelerateInterpolator())
                .withEndAction(new Runnable() { public void run() {
                    setBackground(null); setAlpha(1f); invalidate();
                }}).start();
    }

    boolean isActive() { return open; }
    int getAppCount() { return apps.size(); }

    private int perPage() {
        int cols = cfg == null ? 4 : cfg.columns;
        int rows = cfg == null ? 5 : cfg.rows;
        return cols * rows;
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        computeGeometry();
    }

    private void computeGeometry() {
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        density = getResources().getDisplayMetrics().density;
        int cols = cfg == null ? 4 : cfg.columns;
        int rows = cfg == null ? 5 : cfg.rows;
        int topPad = Math.round(96 * density);
        int bottomPad = Math.round(48 * density);
        gridTop = topPad;
        gridBottom = Math.max(gridTop + 1, h - bottomPad);
        cellW = w / cols;
        cellH = (gridBottom - gridTop) / rows;
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        if (!open) return;
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;

        int per = perPage();
        int cols = cfg.columns, rows = cfg.rows;
        float iconBox = Math.min(cellW, cellH) * 0.52f;
        float textSize = Math.max(12 * density, Math.min(cellW, cellH) * 0.12f);
        textPaint.setTextSize(textSize);

        int start = page * per;
        int end = Math.min(apps.size(), start + per);
        for (int idx = start; idx < end; idx++) {
            int p = idx - start;
            int col = p % cols, row = p / cols;
            float cx = col * cellW + cellW / 2f;
            float cyBox = gridTop + row * cellH + cellH / 2f - iconBox / 2f;

            rectF.set(cx - iconBox / 2f, cyBox, cx + iconBox / 2f, cyBox + iconBox);
            float radius = iconBox * 0.28f;
            iconBg.setColor(0x26FFFFFF);
            c.drawRoundRect(rectF, radius, radius, iconBg);

            Bitmap icon = apps.get(idx).icon;
            if (icon != null && !icon.isRecycled()) {
                float pad = iconBox * 0.08f;
                dst.set(Math.round(cx - iconBox / 2f + pad), Math.round(cyBox + pad),
                        Math.round(cx + iconBox / 2f - pad), Math.round(cyBox + iconBox - pad));
                c.drawBitmap(icon, null, dst, null);
            }
            float ty = cyBox + iconBox + textSize * 1.15f + 6 * density;
            c.drawText(ellipsize(apps.get(idx).label, cellW * 0.9f), cx, ty, textPaint);
        }
    }

    private String ellipsize(String s, float maxW) {
        if (s == null) return "";
        if (textPaint.measureText(s) <= maxW) return s;
        String t = s;
        while (t.length() > 1 && textPaint.measureText(t + "…") > maxW) t = t.substring(0, t.length() - 1);
        return t + "…";
    }

    /** 由 DrawerModule 从 DragLayer.dispatchTouchEvent hook 转发进来。返回 true 表示消费。 */
    public boolean onDrawerTouch(MotionEvent e) {
        if (!open) return false;
        float x = e.getX(), y = e.getY();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = lastX = x; downY = y; dragging = false;
                return true;
            case MotionEvent.ACTION_MOVE:
                lastX = x;
                if (!dragging && (Math.abs(x - downX) > SLOP || Math.abs(y - downY) > SLOP)) dragging = true;
                return true;
            case MotionEvent.ACTION_UP:
                float dx = x - downX;
                if (!dragging) {
                    return hitApp(x, y);   // 点击图标启动 app，点空白消费掉（不透传给桌面）
                } else if (Math.abs(dx) > SLOP * 2) {
                    if (dx < 0 && page < totalPages - 1) page++;
                    else if (dx > 0 && page > 0) page--;
                    invalidate();
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                dragging = false;
                return true;
        }
        return false;
    }

    @Override public boolean onTouchEvent(MotionEvent e) { return onDrawerTouch(e); }

    private boolean hitApp(float x, float y) {
        if (y < gridTop || y > gridBottom) return false;
        int col = (int) (x / cellW);
        int row = (int) ((y - gridTop) / cellH);
        int cols = cfg.columns, rows = cfg.rows;
        if (col < 0 || col >= cols || row < 0 || row >= rows) return false;
        int idx = page * perPage() + row * cols + col;
        if (idx < 0 || idx >= apps.size()) return false;
        try {
            Intent i = AppLoader.launchIntent(getContext(), apps.get(idx));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            getContext().startActivity(i);
        } catch (Throwable ignored) {}
        return true;
    }
}
