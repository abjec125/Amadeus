# Keep live Hook code/names unchanged, but allow genuinely unreachable product code to disappear.
-keep,allowshrinking class dev.local.sunwindowdemo.** { *; }
-keep class dev.local.sunwindowdemo.SunWindowModule {
    <init>(...);
    public void onModuleLoaded(...);
    public void onSystemServerStarting(...);
}
-keep class dev.local.sunwindowdemo.LauncherGuard {
    <init>(...);
    public void onModuleLoaded(...);
    public void onPackageLoaded(...);
}
-keep class dev.local.sunwindowdemo.BackBridge {
    <init>(...);
    public void onModuleLoaded(...);
    public void onPackageLoaded(...);
}
-keep class dev.local.sunwindowdemo.features.iconlayers.LauncherThemeModule {
    <init>(...);
    public void onModuleLoaded(...);
    public void onPackageLoaded(...);
}
-keep class dev.local.sunwindowdemo.features.dock.DockModule {
    <init>(...);
    public void onModuleLoaded(...);
    public void onPackageLoaded(...);
}
-keep class dev.local.sunwindowdemo.features.recents.RecentsModule {
    <init>(...);
    public void onModuleLoaded(...);
    public void onPackageLoaded(...);
}
# java_init.list 里以字符串引用、R8 看不到 -> 必须硬 keep，否则桌面全铺/多选/锁屏/识屏 hook 被裁掉不加载
# (用 * 整类保住，规避 synchronized 等修饰符导致的方法签名不匹配)
-keep class dev.local.sunwindowdemo.features.drawer.WorkspaceFillModule { *; }
-keep class dev.local.sunwindowdemo.features.drawer.MultiSelectModule { *; }
-keep class dev.local.sunwindowdemo.features.lockscreen.LockScreenModule { *; }
-keep class dev.local.sunwindowdemo.pick.PickModule { *; }
# Keep native host-loader ABI literals unchanged through dependency optimization.
-keepnames class kotlin.** { *; }
-keepnames class androidx.** { *; }
-keepattributes Signature,InnerClasses,EnclosingMethod,*Annotation*,SourceFile,LineNumberTable

# ===== Amadeus 互传：Netty/Ktor 反射 keep（与独立版一致）=====
# Netty 深度依赖反射：无参构造 / @Sharable 注解 / 泛型 Signature / native。
-keep,allowshrinking class io.netty.** { *; }
-keep class io.netty.handler.codec.** { *; }
-keepclasseswithmembers class io.netty.channel.socket.** { public <init>(...); }
-keepclasseswithmembers class io.netty.channel.socket.nio.** { public <init>(...); }
-keepclasseswithmembers class io.netty.channel.epoll.** { public <init>(...); }
-keep class io.netty.util.internal.PlatformDependent { *; }
-keep class io.netty.channel.epoll.Epoll { *; }
-keep class io.netty.channel.epoll.EpollServerSocketChannel { *; }
-keep class io.netty.channel.epoll.EpollSocketChannel { *; }
-keepclassmembers class io.netty.channel.epoll.Native { *; }
-keep class io.ktor.server.engine.** { *; }
-keep class io.ktor.server.netty.** { *; }
-keep class io.github.abjec125.amadeus.share.models.** { *; }
-keep class io.github.abjec125.amadeus.share.utils.RootMacUtils { *; }
-keep class * extends android.app.Service
-keep class * extends android.content.BroadcastReceiver
-keep class * extends android.app.Activity
-dontwarn io.netty.**
-dontwarn io.ktor.**
