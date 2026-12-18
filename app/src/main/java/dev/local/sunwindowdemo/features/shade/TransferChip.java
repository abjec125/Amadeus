package dev.local.sunwindowdemo.features.shade;

import android.annotation.SuppressLint;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.hardware.display.DisplayManager;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.util.TypedValue;
import android.view.Display;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.TextView;

/**
 * 互传进度胶囊：注入在 SystemUI 进程，收到 AmadeusShare 的进度广播后，
 * 在状态栏时间旁画一个显示百分比的小胶囊，点击回到互传 App。
 *
 * 官方焦点通知状态栏 chip 在本机不显示时的 hook 兜底。
 * 不改动任何原生通知；纯新增一个 TYPE_STATUS_BAR_SUB_PANEL 悬浮视图。
 */
public final class TransferChip {
    private static final String TAG = "AmadeusTransferChip";

    /** AmadeusShare 与模块共享的广播协议。两侧常量必须一致。 */
    public static final String ACTION = "io.github.abjec125.amadeus.share.TRANSFER_PROGRESS";
    public static final String EXTRA_TOKEN = "token";
    public static final String EXTRA_PERCENT = "percent";
    public static final String EXTRA_TITLE = "title";
    public static final String EXTRA_DONE = "done";
    private static final String TOKEN = "amadeus_transfer_chip_v9";
    private static final String SHARE_PACKAGE = "io.github.abjec125.amadeus.share";
    /** 点胶囊时发此广播给互传 App，唤出缓存的焦点大通知 */
    private static final String ACTION_SHOW_FOCUS = "io.github.abjec125.amadeus.share.SHOW_TRANSFER_NOTIFICATION";

    private static final int OVERLAY_TYPE = 2017; // TYPE_STATUS_BAR_SUB_PANEL
    private static final long AUTO_HIDE_MS = 20_000L;

    private static volatile TransferChip live;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Context windowCtx;
    private final WindowManager wm;
    private final float density;
    private TextView chip;
    private WindowManager.LayoutParams chipParams;
    private boolean registered;
    private final Runnable hideRunner = this::hideChip;

    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent intent) {
            if (intent == null || !ACTION.equals(intent.getAction())) return;
            if (!TOKEN.equals(intent.getStringExtra(EXTRA_TOKEN))) return;
            boolean done = intent.getBooleanExtra(EXTRA_DONE, false);
            if (done) {
                hideChip();
                return;
            }
            int percent = intent.getIntExtra(EXTRA_PERCENT, -1);
            String title = intent.getStringExtra(EXTRA_TITLE);
            showChip(percent, title);
        }
    };

    private TransferChip(Context app) {
        Context displayCtx = app;
        try {
            DisplayManager dm = app.getSystemService(DisplayManager.class);
            Display display = dm != null ? dm.getDisplay(Display.DEFAULT_DISPLAY) : null;
            if (display != null) displayCtx = app.createDisplayContext(display);
        } catch (Throwable t) {
            Log.w(TAG, "display context failed: " + t);
        }
        Context ctx;
        try {
            @SuppressLint("WrongConstant")
            Context created = displayCtx.createWindowContext(OVERLAY_TYPE, null);
            ctx = created != null ? created : displayCtx;
        } catch (Throwable t) {
            Log.w(TAG, "window context failed: " + t);
            ctx = displayCtx;
        }
        windowCtx = ctx;
        wm = ctx.getSystemService(WindowManager.class);
        density = ctx.getResources().getDisplayMetrics().density > 0
                ? ctx.getResources().getDisplayMetrics().density : 2.75f;
    }

    public static void connect(Context app) {
        if (live != null || app == null) return;
        try {
            TransferChip instance = new TransferChip(app);
            live = instance;
            instance.register();
            Log.i(TAG, "connected density=" + instance.density);
        } catch (Throwable t) {
            Log.w(TAG, "connect failed: " + t);
        }
    }

    private void register() {
        if (registered) return;
        try {
            windowCtx.registerReceiver(receiver, new IntentFilter(ACTION), Context.RECEIVER_EXPORTED);
            registered = true;
        } catch (Throwable t) {
            Log.w(TAG, "register failed: " + t);
        }
    }

    private void showChip(int percent, String title) {
        main.removeCallbacks(hideRunner);
        main.post(() -> {
            try {
                if (chip == null) createChip();
                // 用户要求：胶囊只显示百分比，保持紧凑（忽略 title）
                String text = percent >= 0 ? percent + "%" : "传输中";
                chip.setText(text);
                if (chip.getParent() == null) {
                    try {
                        setTrusted(chipParams);
                        wm.addView(chip, chipParams);
                    } catch (Throwable t) {
                        Log.w(TAG, "addView failed: " + t);
                        return;
                    }
                }
                main.postDelayed(hideRunner, AUTO_HIDE_MS);
            } catch (Throwable t) {
                Log.w(TAG, "show failed: " + t);
            }
        });
    }

    private void hideChip() {
        main.removeCallbacks(hideRunner);
        main.post(() -> {
            if (chip == null) return;
            try {
                if (chip.getParent() != null) wm.removeView(chip);
            } catch (Throwable ignored) {
            }
            chip = null;
            chipParams = null;
        });
    }

    private void createChip() {
        chip = new TextView(windowCtx);
        chip.setId(View.generateViewId());
        chip.setGravity(Gravity.CENTER);
        chip.setTextColor(Color.WHITE);
        chip.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12f);
        int padX = dp(8), padY = dp(3);
        chip.setPadding(padX, padY, padX, padY);
        chip.setSingleLine(true);
        chip.setContentDescription("互传进度");

        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.RECTANGLE);
        bg.setCornerRadius(dp(14));
        bg.setColor(0xE6202124);
        chip.setBackground(bg);

        chip.setOnClickListener(v -> {
            // 用户要求：点胶囊 = 显示大通知（唤出缓存的焦点通知），并打开 App。
            try {
                Intent show = new Intent(ACTION_SHOW_FOCUS)
                        .putExtra("token", TOKEN)
                        .setPackage(SHARE_PACKAGE);
                windowCtx.sendBroadcast(show);
            } catch (Throwable t) {
                Log.w(TAG, "show focus broadcast failed: " + t);
            }
            hideChip();
        });

        chipParams = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                dp(26),
                OVERLAY_TYPE,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                android.graphics.PixelFormat.TRANSLUCENT);
        chipParams.gravity = Gravity.TOP | Gravity.START;
        // 放在状态栏中部偏左的空白区：避开左侧运营商/时间文字，也避开右侧信号/电池图标
        chipParams.x = dp(130);
        chipParams.y = dp(3);
        chipParams.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        chipParams.setTitle("AmadeusTransferChip");
    }

    @SuppressLint("BlockedPrivateApi")
    private static void setTrusted(WindowManager.LayoutParams p) {
        try {
            WindowManager.LayoutParams.class.getDeclaredMethod("setTrustedOverlay").invoke(p);
        } catch (Throwable ignored) {
        }
    }

    private int dp(int value) {
        return Math.round(value * density);
    }
}
