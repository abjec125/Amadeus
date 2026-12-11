package dev.local.sunwindowdemo.features.drawer;

import android.view.*;
import android.graphics.RectF;
import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.*;
import java.util.*;

/**
 * 桌面多选删除/卸载：长按桌面空白处进入多选，勾选 app 后批量移出桌面或卸载。
 * 挂载覆盖层到 DragLayer，hook dispatchTouchEvent 做长按检测与触摸转发。
 */
public final class MultiSelectModule extends XposedModule {
    private static final String TAG = "AmadeusMultiSel";
    private boolean eligible, attempted;
    private ClassLoader cl;
    private MultiSelectView overlay;
    private View dragLayerRef;
    private Object launcherRef;
    private boolean pendingEmpty = false;
    private float downX, downY;
    private boolean bypassHookOnce = false;
    private final android.os.Handler mainHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable longPressRunnable = () -> {
        try {
            if (overlay != null && !overlay.isMulti() && pendingEmpty) {
                if (isInAllApps()) { note("skip: in all-apps drawer"); return; }
                collectIcons();
                // 抽屉模式(enabled=false)才允许移出桌面；全铺模式禁用，防止误触清空整桌
                overlay.setDeleteEnabled(!readEnabled());
                overlay.enterMulti();
                note("ENTER multi deleteEnabled=" + !readEnabled());
                // 发一个 ACTION_CANCEL 给 DragLayer，取消系统正在计时的长按（否则会弹 app 气泡）
                try {
                    long now = System.currentTimeMillis();
                    MotionEvent cancel = MotionEvent.obtain(now, now, MotionEvent.ACTION_CANCEL, downX, downY, 0);
                    bypassHookOnce = true;
                    dragLayerRef.dispatchTouchEvent(cancel);
                    cancel.recycle();
                } catch (Throwable ignored) {}
            }
        } catch (Throwable t) { note("longpress err " + t); }
    };

    @Override public void onModuleLoaded(ModuleLoadedParam p) {
        eligible = !p.isSystemServer()
                && ("com.google.android.apps.nexuslauncher".equals(p.getProcessName())
                    || "com.android.launcher3".equals(p.getProcessName()));
        note("MODULE_LOADED " + p.getProcessName() + " eligible=" + eligible);
    }

    @Override public synchronized void onPackageLoaded(PackageLoadedParam p) {
        if (!eligible || attempted) return;
        String pkg = p.getPackageName();
        if (!"com.google.android.apps.nexuslauncher".equals(pkg) && !"com.android.launcher3".equals(pkg)) return;
        attempted = true;
        cl = p.getDefaultClassLoader();
        try {
            Class<?> launcherCls = Class.forName("com.android.launcher3.Launcher", false, cl);
            Method onResume = launcherCls.getDeclaredMethod("onResume");
            onResume.setAccessible(true);
            hook(onResume).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
                Object r = chain.proceed();
                try {
                    launcherRef = chain.getThisObject();
                    Object dl = field(launcherRef, "mDragLayer", "getDragLayer");
                    if (dl instanceof ViewGroup && dragLayerRef != dl) {
                        attach((ViewGroup) dl);
                    }
                } catch (Throwable t) { note("onResume err " + t); }
                return r;
            });

        // hook 系统 app 图标长按气泡：多选模式下阻止弹出
        try {
            Class<?> popupCtl = Class.forName("com.android.launcher3.popup.PopupControllerForAppIcon", false, cl);
            Method show = null;
            for (Method m : popupCtl.getMethods())
                if ("show".equals(m.getName()) && m.getParameterCount() == 1
                        && m.getParameterTypes()[0].getName().equals("android.view.View")) { show = m; break; }
            if (show != null) {
                show.setAccessible(true);
                hook(show).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
                    if (overlay != null && overlay.isMulti()) return null; // 阻止系统气泡
                    return chain.proceed();
                });
                note("POPUP hook installed");
            }
        } catch (Throwable t) { note("popup hook fail " + t); }

        // hook DragLayer.dispatchTouchEvent：长按检测 + 多选时转发
        Class<?> dragLayerCls = Class.forName("com.android.launcher3.dragndrop.DragLayer", false, cl);
            Method dispatch = null;
            for (Method m : dragLayerCls.getMethods())
                if ("dispatchTouchEvent".equals(m.getName()) && m.getParameterCount() == 1
                        && m.getParameterTypes()[0].getName().equals("android.view.MotionEvent")) { dispatch = m; break; }
            if (dispatch != null) {
                dispatch.setAccessible(true);
                hook(dispatch).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
                    try {
                        MotionEvent ev = (MotionEvent) chain.getArg(0);
                        if (bypassHookOnce) { bypassHookOnce = false; return chain.proceed(); }
                        if (overlay != null && overlay.isMulti()) {
                            // 转成覆盖层本地坐标（覆盖层与 DragLayer 同位置，直接用）
                            return overlay.onTouchEvent(ev);
                        }
                        // 长按检测
                        int act = ev.getActionMasked();
                        if (act == MotionEvent.ACTION_DOWN) {
                            downX = ev.getX(); downY = ev.getY();
                            pendingEmpty = readLongEdit() && overlay != null && overlay.isEmptyArea(ev.getX(), ev.getY());
                            mainHandler.removeCallbacks(longPressRunnable);
                            if (pendingEmpty) mainHandler.postDelayed(longPressRunnable, 380);
                        } else if (act == MotionEvent.ACTION_MOVE) {
                            if (Math.abs(ev.getX() - downX) > 12 || Math.abs(ev.getY() - downY) > 12) {
                                pendingEmpty = false;
                                mainHandler.removeCallbacks(longPressRunnable);
                            }
                        } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                            pendingEmpty = false;
                            mainHandler.removeCallbacks(longPressRunnable);
                        }
                    } catch (Throwable t) { note("touch hook err " + t); }
                    return chain.proceed();
                });
                note("TOUCH hook installed");
            }
            note("READY multisel");
        } catch (Throwable e) { note("HOOK_FAILED " + e); }
    }

    private void attach(ViewGroup dragLayer) {
        dragLayerRef = dragLayer;
        overlay = new MultiSelectView(dragLayer.getContext(), new MultiSelectView.Callback() {
            @Override public void onDelete(List<Object> infos) { deleteItems(infos); }
            @Override public void onUninstall(List<String> pkgs) { uninstall(pkgs); }
            @Override public void onRefreshIcons() { collectIcons(); }
            @Override public void onDebug(String s) { note("DBG " + s); }
        });
        dragLayer.addView(overlay, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        note("OVERLAY attached");
    }

    /** 递归遍历 DragLayer，采集桌面 app 图标的屏幕坐标矩形。 */
    private void collectIcons() {
        if (overlay == null || dragLayerRef == null) return;
        List<MultiSelectView.Icon> icons = new ArrayList<>();
        int[] loc = new int[2];
        dragLayerRef.getLocationOnScreen(loc);
        int[] oLoc = new int[2];
        overlay.getLocationOnScreen(oLoc);
        note("COORD dragLayer=" + loc[0] + "," + loc[1] + " overlay=" + oLoc[0] + "," + oLoc[1]);
        // 图标 box 用相对覆盖层的坐标
        collectRecursive(dragLayerRef, oLoc[0], oLoc[1], icons);
        overlay.setIcons(icons);
        note("COLLECTED icons=" + icons.size());
    }

    private void collectRecursive(View v, int offX, int offY, List<MultiSelectView.Icon> out) {
        try {
            String cn = v.getClass().getName();
            if (cn.contains("BubbleTextView")) {
                Object tag = v.getTag();
                if (tag != null) {
                    int container = intOf(field(tag, "container"), -99);
                    if (container == -100) { // 桌面
                        String pkg = pkgOf(tag);
                        CharSequence label = (CharSequence) field(tag, "title");
                        if (v.getVisibility() == View.VISIBLE && v.getWidth() > 0 && v.getHeight() > 0) {
                            int[] l = new int[2]; v.getLocationOnScreen(l);
                            RectF box = new RectF(l[0] - offX, l[1] - offY,
                                    l[0] - offX + v.getWidth(), l[1] - offY + v.getHeight());
                            out.add(new MultiSelectView.Icon(box, tag, pkg, label));
                        }
                    }
                }
            }
        } catch (Throwable ignored) {}
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) collectRecursive(g.getChildAt(i), offX, offY, out);
        }
    }

    private String pkgOf(Object itemInfo) {
        try {
            Method tp = itemInfo.getClass().getMethod("getTargetPackage");
            Object p = tp.invoke(itemInfo);
            if (p != null) return p.toString();
        } catch (Throwable ignored) {}
        return null;
    }

    static final String BLACKLIST = "/data/data/com.google.android.apps.nexuslauncher/files/desk_removed.conf";
    private void appendBlacklist(String lines) {
        try {
            java.io.File dir = new java.io.File(BLACKLIST).getParentFile();
            if (dir != null && !dir.exists()) dir.mkdirs();
            java.io.FileWriter w = new java.io.FileWriter(new java.io.File(BLACKLIST), true);
            w.write(lines); w.close();
        } catch (Throwable t) { note("blacklist err " + t); }
    }

    /** 批量移出桌面：用 ModelWriter.deleteItemsFromDatabase */
    private void deleteItems(List<Object> infos) {
        if (readEnabled()) { note("delete blocked: full-desk mode"); return; }
        try {
            Object model = field(launcherRef, "mModel", "getModel");
            // enqueue 一个 ModelUpdateTask 执行删除
            Class<?> taskIface = Class.forName("com.android.launcher3.LauncherModel$ModelUpdateTask", false, cl);
            final List<Object> items = new ArrayList<>(infos);
            InvocationHandler h = (proxy, method, args) -> {
                if ("execute".equals(method.getName()) && args != null && args.length >= 3) {
                    try {
                        Object controller = args[0];
                        Method getWriter = null;
                        Class<?> cc = controller.getClass();
                        while (cc != null && getWriter == null) {
                            for (Method m : cc.getDeclaredMethods())
                                if ("getModelWriter".equals(m.getName()) && m.getParameterCount() == 0) { getWriter = m; break; }
                            cc = cc.getSuperclass();
                        }
                        if (getWriter == null) throw new NoSuchMethodException("getModelWriter");
                        getWriter.setAccessible(true);
                        Object writer = getWriter.invoke(controller);
                        // deleteItemsFromDatabase 在内部类 TransactionContextImpl 里，需先 createTransactionContext
                        Class<?> changeLogCls = Class.forName("com.android.launcher3.model.IModelWriter$ChangeLog", false, cl);
                        Object changeLog = changeLogCls.getConstructor().newInstance();
                        Method createCtx = null;
                        Class<?> wc = writer.getClass();
                        while (wc != null && createCtx == null) {
                            for (Method m : wc.getDeclaredMethods())
                                if ("createTransactionContext".equals(m.getName()) && m.getParameterCount() == 1) { createCtx = m; break; }
                            wc = wc.getSuperclass();
                        }
                        if (createCtx == null) throw new NoSuchMethodException("createTransactionContext");
                        createCtx.setAccessible(true);
                        Object ctx = createCtx.invoke(writer, changeLog);
                        Method del = null;
                        Class<?> cc2 = ctx.getClass();
                        while (cc2 != null && del == null) {
                            for (Method m : cc2.getDeclaredMethods())
                                if ("deleteItemsFromDatabase".equals(m.getName()) && m.getParameterCount() == 2
                                        && m.getParameterTypes()[0] == String.class) { del = m; break; }
                            cc2 = cc2.getSuperclass();
                        }
                        if (del == null) throw new NoSuchMethodException("deleteItemsFromDatabase");
                        del.setAccessible(true);
                        del.invoke(ctx, "AmadeusMultiSelect", items);
                        // 关键：系统正常删除走 ModelWriter.execute()，内部会 notifyModelChanged 刷新界面。
                        // 我们是直接调 transaction 方法绕过了 execute，必须手动补这一下，否则 db 删了但图标还在桌面（看着"没反应"）。
                        try {
                            Field nf = findField(writer.getClass(), "launcherStateNotifier");
                            nf.setAccessible(true);
                            Object notifier = nf.get(writer);
                            Field of = findField(writer.getClass(), "owner");
                            of.setAccessible(true);
                            Object owner = of.get(writer);
                            Method nmc = null;
                            Class<?> nc = notifier.getClass();
                            while (nc != null && nmc == null) {
                                for (Method m : nc.getMethods())
                                    if ("notifyModelChanged".equals(m.getName()) && m.getParameterCount() == 2) { nmc = m; break; }
                                nc = nc.getSuperclass();
                            }
                            if (nmc != null) { nmc.setAccessible(true); nmc.invoke(notifier, changeLog, owner); }
                        } catch (Throwable ignore) {}
                        // 再强制 model 重载一次，确保 workspace 图标立即消失
                        mainHandler.post(() -> {
                            try {
                                Object m = field(launcherRef, "mModel", "getModel");
                                if (m != null) {
                                    Method fr = null;
                                    Class<?> fc = m.getClass();
                                    while (fc != null && fr == null) {
                                        for (Method mm : fc.getMethods())
                                            if ("forceReload".equals(mm.getName()) && mm.getParameterCount() == 1
                                                    && mm.getParameterTypes()[0] == String.class) { fr = mm; break; }
                                        fc = fc.getSuperclass();
                                    }
                                    if (fr != null) { fr.setAccessible(true); fr.invoke(m, "AmadeusDelete"); }
                                }
                            } catch (Throwable ignore) {}
                        });
                        // 写入黑名单，防止 WorkspaceFill 下次又把它铺回桌面
                        StringBuilder sb = new StringBuilder();
                        for (Object it : items) {
                            String p = pkgOf(it);
                            if (p != null) sb.append(p).append('\n');
                        }
                        appendBlacklist(sb.toString());
                        note("DELETED items=" + items.size());
                    } catch (Throwable t) { note("delete err " + t); }
                }
                return null;
            };
            Object task = Proxy.newProxyInstance(cl, new Class<?>[]{taskIface}, h);
            Method enqueue = null;
            Class<?> mc = model.getClass();
            while (mc != null && enqueue == null) {
                for (Method m : mc.getDeclaredMethods())
                    if ("enqueueModelUpdateTask".equals(m.getName()) && m.getParameterCount() == 1
                            && m.getParameterTypes()[0].isAssignableFrom(taskIface)) { enqueue = m; break; }
                mc = mc.getSuperclass();
            }
            if (enqueue == null) throw new NoSuchMethodException("enqueueModelUpdateTask");
            enqueue.setAccessible(true);
            enqueue.invoke(model, task);
        } catch (Throwable t) { note("deleteItems err " + t); }
    }

    /** 批量卸载：优先 root pm uninstall（静默），失败则弹系统卸载界面 */
    private void uninstall(List<String> pkgs) {
        new Thread(() -> {
            int ok = 0, fail = 0;
            for (String p : pkgs) {
                try {
                    Process proc = Runtime.getRuntime().exec(new String[]{"su", "-c", "pm uninstall -k --user 0 " + p});
                    int rc = proc.waitFor();
                    if (rc == 0) ok++; else fail++;
                } catch (Throwable t) { fail++; }
            }
            note("UNINSTALLED ok=" + ok + " fail=" + fail);
            // 卸载后强制 Launcher 重新加载 model，让桌面图标立即消失（系统广播可能不及时）
            mainHandler.post(() -> {
                try {
                    Object model = field(launcherRef, "mModel", "getModel");
                    if (model != null) {
                        Method reload = null;
                        Class<?> mc = model.getClass();
                        while (mc != null && reload == null) {
                            for (Method m : mc.getMethods())
                                if ("forceReload".equals(m.getName()) && m.getParameterCount() == 1
                                        && m.getParameterTypes()[0] == String.class) { reload = m; break; }
                            mc = mc.getSuperclass();
                        }
                        if (reload != null) { reload.setAccessible(true); reload.invoke(model, "AmadeusUninstall"); }
                    }
                    collectIcons();
                } catch (Throwable ignored) {}
            });
        }).start();
    }

    private static Object field(Object target, String... names) throws Exception {
        if (target == null) return null;
        Class<?> c = target instanceof Class ? (Class<?>) target : target.getClass();
        for (String name : names) {
            try { Field f = findField(c, name); f.setAccessible(true); return f.get(target); } catch (Throwable ignored) {}
            try { Method m = c.getMethod(name); return m.invoke(target); } catch (Throwable ignored) {}
        }
        return null;
    }
    private static Field findField(Class<?> c, String name) throws NoSuchFieldException {
        Class<?> x = c;
        while (x != null) { try { return x.getDeclaredField(name); } catch (NoSuchFieldException e) { x = x.getSuperclass(); } }
        throw new NoSuchFieldException(name);
    }
    private static int intOf(Object o, int def) {
        try { return o instanceof Number ? ((Number) o).intValue() : Integer.parseInt(o.toString()); }
        catch (Throwable t) { return def; }
    }
    private boolean isInAllApps() {
        try {
            if (launcherRef == null) return false;
            Class<?> stateCls = Class.forName("com.android.launcher3.LauncherState", false, cl);
            Object allApps = stateCls.getDeclaredField("ALL_APPS").get(null);
            Method iis = null;
            Class<?> c = launcherRef.getClass();
            while (c != null && iis == null) {
                for (Method m : c.getMethods())
                    if ("isInState".equals(m.getName()) && m.getParameterCount() == 1) { iis = m; break; }
                c = c.getSuperclass();
            }
            if (iis != null) {
                iis.setAccessible(true);
                Object r = iis.invoke(launcherRef, allApps);
                return r instanceof Boolean && (Boolean) r;
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private boolean readConfBool(String key, boolean def) {
        try {
            java.io.BufferedReader br = new java.io.BufferedReader(new java.io.FileReader("/data/local/tmp/drawer.conf"));
            String line;
            while ((line = br.readLine()) != null) {
                String t = line.trim();
                if (t.startsWith(key + "=")) {
                    boolean v = Boolean.parseBoolean(t.substring(t.indexOf('=') + 1).trim());
                    br.close();
                    return v;
                }
            }
            br.close();
        } catch (Throwable ignored) {}
        return def;
    }

    private boolean readLongEdit() { return readConfBool("longedit", true); }

    private boolean readEnabled() { return readConfBool("enabled", true); }

    private void note(String s) { try { log(4, TAG, s); } catch (Throwable ignored) {} }
}
