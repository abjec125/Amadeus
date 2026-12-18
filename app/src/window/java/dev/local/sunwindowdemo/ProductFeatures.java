package dev.local.sunwindowdemo;

import android.content.*;
import android.os.Handler;
import android.service.notification.*;
import io.github.libxposed.api.XposedModule;
import java.util.function.Consumer;

/** Standalone window product: no optional feature hooks, threads, or host subscriptions. */
final class ProductFeatures {
    private ProductFeatures() {}
    static void installServer(XposedModule module,ClassLoader loader,Consumer<String> note) {}
    static void installSystemUi(XposedModule module,ClassLoader loader,Consumer<String> note) {
        // 类原生音量条高度调整
        try{dev.local.sunwindowdemo.features.shade.VolumeDialogOffset.install(module,loader,note);}
        catch(Throwable unavailable){note.accept("VOLUME_OFFSET_INSTALL_FAILED "+unavailable.getClass().getSimpleName());}
        // 电源键亮屏动画起点位置
        try{dev.local.sunwindowdemo.features.lockscreen.PowerButtonRevealHook.install(module,loader,note);}
        catch(Throwable unavailable){note.accept("POWER_REVEAL_INSTALL_FAILED "+unavailable.getClass().getSimpleName());}
    }
    static void installNotifications(XposedModule module,ClassLoader loader,Consumer<String> note) {}
    static void connectSystemUi(android.app.Application app,Consumer<String> note) {
        // 互传进度胶囊（hook 兜底状态栏 chip）
        try{dev.local.sunwindowdemo.features.shade.TransferChip.connect(app);}
        catch(RuntimeException unavailable){note.accept("TRANSFER_CHIP_CONNECT_FAILED "+unavailable.getClass().getSimpleName());}
        // 类原生音量条高度调整
        try{dev.local.sunwindowdemo.features.shade.VolumeDialogOffset.connect(app);}
        catch(RuntimeException unavailable){note.accept("VOLUME_OFFSET_CONNECT_FAILED "+unavailable.getClass().getSimpleName());}
        // 电源键亮屏动画起点位置
        try{dev.local.sunwindowdemo.features.lockscreen.PowerButtonRevealHook.connect(app);}
        catch(RuntimeException unavailable){note.accept("POWER_REVEAL_CONNECT_FAILED "+unavailable.getClass().getSimpleName());}
    }
    static void installLauncher(XposedModule module,ClassLoader loader,Consumer<String> note) {}
    static void connectLauncher(Context context) {}
    static Consumer<Intent> createInput(FrameworkAccess access,Context context,Object root,Object lock,Handler handler,Consumer<String> log){return null;}
    static HostExtras hostExtras(Context context){return new WindowHostExtras();}
    private static final class WindowHostExtras implements HostExtras {
        public void startCompanions() {}
        public void startBarrage() {}
        public void notification(NotificationListenerService source,StatusBarNotification notification) {}
        public void notificationRemoved(StatusBarNotification notification) {}
        public boolean rotationSuggestion(Runnable click,Runnable restore){return false;}
        public void publishRotationSettings() {}
        public boolean blocksEdgeTouch(float x,float y){return false;}
        public void environment(String foreground,boolean fullscreen,boolean systemFocus,String title,boolean keyboard,boolean screenshotVisible,boolean panelShown,boolean openWaitShown,int imeTop,String actualForeground) {}
        public void edgeEnvironment(boolean systemOverlay,boolean keyboard) {}
        public void protectedRects(int[] rectangles) {}
        public void closeBarrage() {}
        public void close() {}
    }
}
