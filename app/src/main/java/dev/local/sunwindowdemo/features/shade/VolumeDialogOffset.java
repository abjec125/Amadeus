package dev.local.sunwindowdemo.features.shade;

import android.app.Application;
import android.app.Dialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;
import android.view.Window;
import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.WeakHashMap;
import java.util.function.Consumer;

/**
 * Vertical offset for the AOSP/PixelOS volume dialog (Android 17 new style:
 * com.android.systemui.volume.dialog.VolumeDialog extends ComponentDialog, Compose content).
 *
 * Hooks the dialog onCreate to grab its decor view, then shifts it with setTranslationY.
 * Settings are delivered via an explicit broadcast with extras (window flavor removes
 * ShadeProvider, so the ContentProvider read() path is unavailable). The App resends the
 * broadcast on startup and whenever the slider changes, so SystemUI restarts are covered.
 */
public final class VolumeDialogOffset {
    private static final List<WeakReference<Dialog>> dialogs = new ArrayList<>();
    private static final List<XposedInterface.HookHandle> hooks = new ArrayList<>();
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static volatile boolean enabled;
    private static volatile int offsetDp;
    private static Consumer<String> logger = ignored -> {};
    private static boolean installed, connected, registered;

    private VolumeDialogOffset() {}

    public static synchronized void install(XposedModule module, ClassLoader loader, Consumer<String> log) {
        if (installed) return;
        installed = true;
        logger = log;
        try {
            Class<?> vd = Class.forName("com.android.systemui.volume.dialog.VolumeDialog", false, loader);
            XposedInterface.HookHandle onCreate = module.hook(vd.getDeclaredMethod("onCreate", Bundle.class))
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        Object result = chain.proceed();
                        Dialog dialog = (Dialog) chain.getThisObject();
                        // Register the config receiver from the dialog's own SystemUI context.
                        // This runs whenever the volume dialog is created, so it does not depend
                        // on the unreliable callApplicationOnCreate hook.
                        tryRegister(dialog.getContext());
                        remember(dialog);
                        return result;
                    });
            hooks.add(onCreate);

            // setTranslationY moves the drawing but Compose still hit-tests at the old
            // coordinates, so taps on the visibly-shifted volume bar miss. Compensate by
            // shifting incoming touch Y by the same amount (-shiftPx) for this dialog only.
            XposedInterface.HookHandle touch = module.hook(vd.getMethod("dispatchTouchEvent", MotionEvent.class))
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        Object self = chain.getThisObject();
                        if (isTracked((Dialog) self) && enabled && offsetDp != 0) {
                            try {
                                MotionEvent ev = (MotionEvent) chain.getArg(0);
                                float density = ((Dialog) self).getWindow() != null
                                        ? ((Dialog) self).getWindow().getDecorView().getResources().getDisplayMetrics().density
                                        : 1f;
                                ev.offsetLocation(0f, -offsetDp * density);
                            } catch (Throwable ignored) {}
                        }
                        return chain.proceed();
                    });
            hooks.add(touch);
            note("VOLUME_DIALOG_OFFSET_READY class=" + vd.getName());
        } catch (Throwable failure) {
            installed = false;
            for (XposedInterface.HookHandle hook : hooks) try { hook.unhook(); } catch (Throwable ignored) {}
            hooks.clear();
            note("VOLUME_DIALOG_OFFSET_UNAVAILABLE " + failure);
        }
    }

    public static void connect(Application app) {
        tryRegister(app.getApplicationContext());
    }

    /**
     * Register the config receiver exactly once. Uses whichever SystemUI Context is available:
     * the Application (connect path) or the volume dialog's own Context (onCreate hook path).
     * The latter is the reliable path on builds where callApplicationOnCreate is not hooked.
     */
    private static synchronized void tryRegister(Context context) {
        if (registered || context == null) return;
        registered = true;
        connected = true;
        try {
            context.registerReceiver(new BroadcastReceiver() {
                @Override public void onReceive(Context c, Intent intent) {
                    note("VOLUME_OFFSET_RECEIVED");
                    setEnabled(intent.getBooleanExtra(ShadeStore.EXTRA_VOLUME_ENABLED, false));
                    setOffset(intent.getIntExtra(ShadeStore.EXTRA_VOLUME_DP, 0));
                    applyLater(400);
                    note("VOLUME_OFFSET_APPLIED en=" + enabled + " dp=" + offsetDp);
                }
            }, new IntentFilter(ShadeStore.VOLUME_OFFSET_ACTION), Context.RECEIVER_EXPORTED);
            note("VOLUME_OFFSET_CONNECTED");
            // Receiver may have been registered late (on first volume-key press), after the app
            // already pushed its config. Ask the app to re-push now so we pick up the latest value.
            requestConfig(context);
        } catch (Throwable failure) {
            registered = false;
            note("VOLUME_OFFSET_CONNECT_FAILED " + failure);
        }
    }

    /** Ask the app to push its current volume-offset config back (explicit broadcast, no options). */
    private static void requestConfig(Context context) {
        try {
            Intent req = new Intent(ShadeStore.VOLUME_CONFIG_REQUEST_ACTION)
                    .setPackage(dev.local.sunwindowdemo.core.ModuleIdentity.WINDOW_PACKAGE);
            context.sendBroadcast(req);
            note("VOLUME_OFFSET_CONFIG_REQUESTED");
        } catch (Throwable failure) {
            note("VOLUME_OFFSET_CONFIG_REQUEST_FAILED " + failure);
        }
    }

    private static void setEnabled(boolean value) {
        enabled = value;
        applyLater(0);
        applyLater(150);
    }

    private static void setOffset(int dp) {
        // Clamp to a sane range: -240dp (higher) .. +240dp (lower).
        offsetDp = Math.max(-240, Math.min(240, dp));
        applyLater(0);
        applyLater(150);
    }

    private static void remember(Dialog dialog) {
        for (Iterator<WeakReference<Dialog>> it = dialogs.iterator(); it.hasNext();) {
            Dialog old = it.next().get();
            if (old == null) it.remove();
            else if (old == dialog) return;
        }
        dialogs.add(new WeakReference<>(dialog));
        // Decor view may not be attached yet at onCreate; retry a few times so the
        // offset lands even if the Compose content inflates slightly later.
        applyLater(0);
        applyLater(120);
        applyLater(500);
    }

    private static void applyLater(long delayMs) {
        main.postDelayed(VolumeDialogOffset::applyNow, delayMs);
    }

    private static void applyNow() {
        for (Iterator<WeakReference<Dialog>> it = dialogs.iterator(); it.hasNext();) {
            Dialog dialog = it.next().get();
            if (dialog == null) { it.remove(); continue; }
            try {
                Window window = dialog.getWindow();
                if (window == null) continue;
                View decor = window.getDecorView();
                if (decor == null) continue;
                float density = decor.getResources().getDisplayMetrics().density;
                // setTranslationY shifts the drawing. Touch compensation is handled by the
                // dispatchTouchEvent hook installed in install().
                float y = enabled ? offsetDp * density : 0f;
                if (Math.abs(decor.getTranslationY() - y) > 0.5f) decor.setTranslationY(y);
            } catch (RuntimeException failure) {
                note("VOLUME_OFFSET_FAILED " + failure.getClass().getSimpleName());
            }
        }
    }

    private static boolean isTracked(Dialog dialog) {
        if (dialog == null) return false;
        for (Iterator<WeakReference<Dialog>> it = dialogs.iterator(); it.hasNext();) {
            Dialog d = it.next().get();
            if (d == null) { it.remove(); continue; }
            if (d == dialog) return true;
        }
        return false;
    }

    private static void note(String message) {
        try { logger.accept(message); } catch (Throwable ignored) {}
    }
}
