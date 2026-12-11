package dev.local.sunwindowdemo.features.drawer;

import android.content.Context;
import android.graphics.*;
import android.view.*;
import android.widget.Toast;
import java.lang.reflect.*;
import java.util.*;

/**
 * 桌面多选覆盖层：长按空白处进入，勾选 app 图标，批量移出桌面/卸载。
 * 平时 clickable=false 不干扰桌面；进入多选后拦截触摸并画勾选框+底部毛玻璃操作栏。
 */
public final class MultiSelectView extends View {
    private final Paint boxPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint checkPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint barTint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint btnPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint btnActive = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float density = 1f;

    /** 一个可勾选的桌面图标 */
    static final class Icon {
        final RectF box = new RectF();
        final Object itemInfo;
        final String pkg;
        final CharSequence label;
        boolean selected = false;
        Icon(RectF b, Object info, String p, CharSequence l) { box.set(b); itemInfo = info; pkg = p; label = l; }
    }

    interface Callback {
        void onDelete(List<Object> itemInfos);
        void onUninstall(List<String> packages);
        void onRefreshIcons();
        void onDebug(String s);
    }

    private final Callback callback;
    private List<Icon> icons = new ArrayList<>();
    private boolean multi = false;
    private boolean deleteEnabled = true;   // 仅抽屉模式下允许"移出桌面"
    private Object blurDrawable = null;        // 系统实时高斯模糊 BackgroundBlurDrawable
    private final RectF barRect = new RectF(); // 底部栏外框

    private final RectF btnAll = new RectF(), btnDelete = new RectF(), btnUninstall = new RectF(), btnCancel = new RectF();

    public MultiSelectView(Context c, Callback cb) {
        super(c);
        callback = cb;
        density = getResources().getDisplayMetrics().density;
        textPaint.setTextAlign(Paint.Align.CENTER);
        boxPaint.setStyle(Paint.Style.STROKE);
        boxPaint.setStrokeWidth(2.5f * density);
        boxPaint.setColor(0xFFFFFFFF);
        checkPaint.setStyle(Paint.Style.FILL);
        checkPaint.setColor(0xFF448AFF);
        textPaint.setColor(Color.WHITE);
        barTint.setColor(0x33000000);          // 淡黑叠层，让模糊更实
        btnPaint.setColor(0x33FFFFFF);
        btnActive.setColor(0x66448AFF);
    }

    void setIcons(List<Icon> list) { icons = list; invalidate(); }

    public boolean isEmptyArea(float x, float y) {
        for (Icon ic : icons) if (ic.box.contains(x, y)) return false;
        return true;
    }

    public boolean isMulti() { return multi; }

    public void enterMulti() {
        multi = true;
        setClickable(true);
        for (Icon ic : icons) ic.selected = false;
        setupBlur();
        invalidate();
    }

    private void exitMulti() {
        multi = false;
        setClickable(false);
        for (Icon ic : icons) ic.selected = false;
        invalidate();
    }

    private int selectedCount() { int n = 0; for (Icon ic : icons) if (ic.selected) n++; return n; }

    /** 系统级 BackgroundBlurDrawable（与 Dock 同款，SurfaceFlinger 实时模糊） */
    private void setupBlur() {
        if (blurDrawable != null) return;
        try {
            Object vri = getViewRootImpl();
            if (vri == null) { post(this::setupBlur); return; }
            Method create = vri.getClass().getDeclaredMethod("createBackgroundBlurDrawable");
            create.setAccessible(true);
            Object bd = create.invoke(vri);
            if (bd == null) return;
            try { bd.getClass().getMethod("setBlurRadius", float.class).invoke(bd, 60f * density); } catch (Throwable ignored) {}
            try { bd.getClass().getMethod("setCornerRadius", float.class).invoke(bd, 28f * density); } catch (Throwable ignored) {}
            blurDrawable = bd;
        } catch (Throwable ignored) {}
    }

    private Object getViewRootImpl() {
        try {
            Field af = View.class.getDeclaredField("mAttachInfo");
            af.setAccessible(true);
            Object ai = af.get(this);
            if (ai == null) return null;
            Field vf = ai.getClass().getDeclaredField("mViewRootImpl");
            vf.setAccessible(true);
            return vf.get(ai);
        } catch (Throwable e) { return null; }
    }

    @Override protected void onDraw(Canvas c) {
        super.onDraw(c);
        if (!multi) return;
        int w = getWidth(), h = getHeight();

        // 图标勾选框
        textPaint.setTextAlign(Paint.Align.CENTER);
        for (Icon ic : icons) {
            RectF b = ic.box;
            if (ic.selected) {
                checkPaint.setColor(0x66448AFF);
                c.drawRoundRect(b, 14 * density, 14 * density, checkPaint);
                boxPaint.setColor(0xFF82B1FF);
            } else {
                boxPaint.setColor(0xCCFFFFFF);
            }
            c.drawRoundRect(b, 14 * density, 14 * density, boxPaint);
            if (ic.selected) {
                float cx = b.right - 8 * density, cy = b.top + 8 * density;
                checkPaint.setColor(0xFF448AFF);
                c.drawCircle(cx, cy, 12 * density, checkPaint);
                textPaint.setColor(Color.WHITE);
                textPaint.setTextSize(15 * density);
                c.drawText("✓", cx, cy + 5 * density, textPaint);
            }
        }

        // ===== 底部毛玻璃操作栏 =====
        float margin = 20 * density;
        float barH = 84 * density;
        float top = h - barH - margin;
        barRect.set(margin, top, w - margin, h - margin);
        float radius = 28 * density;
        if (blurDrawable != null) {
            try {
                android.graphics.drawable.Drawable d = (android.graphics.drawable.Drawable) blurDrawable;
                d.setBounds((int) barRect.left, (int) barRect.top, (int) barRect.right, (int) barRect.bottom);
                d.draw(c);
            } catch (Throwable ignored) {}
        }
        // 淡色叠加，增强对比
        c.drawRoundRect(barRect, radius, radius, barTint);

        float pad = 10 * density, gap = 8 * density;
        float bw = (barRect.width() - pad * 2 - gap * 3) / 4f;
        btnAll.set(barRect.left + pad, barRect.top + 14 * density, barRect.left + pad + bw, barRect.bottom - 14 * density);
        btnDelete.set(btnAll.right + gap, btnAll.top, btnAll.right + gap + bw, btnAll.bottom);
        btnUninstall.set(btnDelete.right + gap, btnAll.top, btnDelete.right + gap + bw, btnAll.bottom);
        btnCancel.set(btnUninstall.right + gap, btnAll.top, btnUninstall.right + gap + bw, btnAll.bottom);
        int sel = selectedCount();
        drawBtn(c, btnAll, "全选", sel == icons.size() && icons.size() > 0);
        drawBtnDisabled(c, btnDelete, "移出桌面", deleteEnabled);
        drawBtn(c, btnUninstall, "卸载", false);
        drawBtn(c, btnCancel, "取消", false);
    }

    private void drawBtn(Canvas c, RectF b, String label, boolean active) {
        c.drawRoundRect(b, 16 * density, 16 * density, active ? btnActive : btnPaint);
        textPaint.setColor(Color.WHITE);
        textPaint.setTextSize(14 * density);
        android.graphics.Paint.FontMetrics fm = textPaint.getFontMetrics();
        c.drawText(label, b.centerX(), b.centerY() - (fm.ascent + fm.descent) / 2f, textPaint);
    }

    private void drawBtnDisabled(Canvas c, RectF b, String label, boolean enabled) {
        Paint p = new Paint(btnPaint);
        if (!enabled) p.setColor(0x14FFFFFF);
        c.drawRoundRect(b, 16 * density, 16 * density, p);
        textPaint.setColor(enabled ? Color.WHITE : 0x66FFFFFF);
        textPaint.setTextSize(14 * density);
        android.graphics.Paint.FontMetrics fm = textPaint.getFontMetrics();
        c.drawText(label, b.centerX(), b.centerY() - (fm.ascent + fm.descent) / 2f, textPaint);
    }

    public void setDeleteEnabled(boolean v) { deleteEnabled = v; }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (!multi) return false;
        // 用屏幕绝对坐标换算到本 View 坐标，与绘制坐标系统一（避免 DragLayer 偏移导致按钮点不中）
        int[] loc = new int[2];
        getLocationOnScreen(loc);
        float x = e.getRawX() - loc[0], y = e.getRawY() - loc[1];
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                return true;
            case MotionEvent.ACTION_UP:
                if (btnAll.contains(x, y)) {
                    boolean all = selectedCount() != icons.size();
                    for (Icon ic : icons) ic.selected = all;
                    invalidate();
                    return true;
                }
                if (btnCancel.contains(x, y)) { exitMulti(); return true; }
                int n = selectedCount();
                if (btnDelete.contains(x, y)) {
                    if (!deleteEnabled) {
                        Toast.makeText(getContext(), "移出桌面仅在抽屉模式下可用", Toast.LENGTH_SHORT).show();
                        return true;
                    }
                    if (n == 0) { Toast.makeText(getContext(), "先勾选 app", Toast.LENGTH_SHORT).show(); return true; }
                    List<Object> infos = new ArrayList<>();
                    for (Icon ic : icons) if (ic.selected) infos.add(ic.itemInfo);
                    callback.onDelete(infos);
                    exitMulti();
                    return true;
                }
                if (btnUninstall.contains(x, y)) {
                    if (n == 0) { Toast.makeText(getContext(), "先勾选 app", Toast.LENGTH_SHORT).show(); return true; }
                    List<String> pkgs = new ArrayList<>();
                    for (Icon ic : icons) if (ic.selected && ic.pkg != null) pkgs.add(ic.pkg);
                    callback.onUninstall(pkgs);
                    exitMulti();
                    return true;
                }
                for (Icon ic : icons) {
                    if (ic.box.contains(x, y)) { ic.selected = !ic.selected; invalidate(); return true; }
                }
                return true;
        }
        return true;
    }

    public boolean onDeskTouch(MotionEvent e) { return onTouchEvent(e); }
}
