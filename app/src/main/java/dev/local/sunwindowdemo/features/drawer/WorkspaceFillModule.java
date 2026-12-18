package dev.local.sunwindowdemo.features.drawer;

import android.content.Context;
import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.*;
import java.io.BufferedReader;
import java.io.FileReader;
import java.util.*;

/**
 * 自动把所有已安装 app 铺到 Launcher 原生桌面（iOS 式：app 都在主页，无抽屉）。
 * 复用 Launcher 自己的 AddWorkspaceItemsTask 链路（WorkspaceItemInfo(AppInfo) 带真实图标
 * + WorkspaceItemSpaceFinder 自动分页 + ModelWriter.addItemsToDatabase），图标由系统生成。
 * 同时拦截上划进 All Apps 抽屉。
 * 配置 /data/local/tmp/drawer.conf 的 enabled 控制。
 */
public final class WorkspaceFillModule extends XposedModule {
    private static final String TAG = "AmadeusDeskFill";
    private static final String CONF = "/data/local/tmp/drawer.conf";
    private boolean eligible, attempted;
    private ClassLoader cl;
    private Class<?> clsItemInfo, clsAppInfo, clsWorkspaceItemInfo, clsIntSet, clsCoordinates;
    private Constructor<?> ctorWorkspaceItem;
    private Method mFindSpace, mAddItems, mScheduleCallback, mGetModelWriter;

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
            clsItemInfo = Class.forName("com.android.launcher3.model.data.ItemInfo", false, cl);
            clsAppInfo = Class.forName("com.android.launcher3.model.data.AppInfo", false, cl);
            clsWorkspaceItemInfo = Class.forName("com.android.launcher3.model.data.WorkspaceItemInfo", false, cl);
            clsIntSet = Class.forName("com.android.launcher3.util.IntSet", false, cl);
            clsCoordinates = Class.forName("com.android.launcher3.model.data.WorkspaceItemCoordinates", false, cl);
            Class<?> clsSpaceFinder = Class.forName("com.android.launcher3.model.WorkspaceItemSpaceFinder", false, cl);
            Class<?> clsModelWriter = Class.forName("com.android.launcher3.model.ModelWriter", false, cl);
            Class<?> clsModelCtrl = Class.forName("com.android.launcher3.model.ModelTaskController", false, cl);
            Class<?> clsLauncherModel = Class.forName("com.android.launcher3.LauncherModel", false, cl);
            Class<?> clsCallbackTask = Class.forName("com.android.launcher3.LauncherModel$CallbackTask", false, cl);

            ctorWorkspaceItem = clsWorkspaceItemInfo.getConstructor(clsAppInfo);
            for (Method m : clsSpaceFinder.getDeclaredMethods())
                if ("findSpaceForItem".equals(m.getName())) { mFindSpace = m; break; }
            mFindSpace.setAccessible(true);
            for (Method m : clsModelWriter.getDeclaredMethods())
                if ("addItemsToDatabase".equals(m.getName())) { mAddItems = m; break; }
            mAddItems.setAccessible(true);
            mGetModelWriter = clsModelCtrl.getDeclaredMethod("getModelWriter");
            mGetModelWriter.setAccessible(true);
            for (Method m : clsModelCtrl.getDeclaredMethods())
                if ("scheduleCallbackTask".equals(m.getName())) { mScheduleCallback = m; break; }
            if (mScheduleCallback != null) mScheduleCallback.setAccessible(true);

            final Method enqueue = clsLauncherModel.getDeclaredMethod("enqueueModelUpdateTask",
                    Class.forName("com.android.launcher3.LauncherModel$ModelUpdateTask", false, cl));
            enqueue.setAccessible(true);
            final Class<?> taskIface = Class.forName("com.android.launcher3.LauncherModel$ModelUpdateTask", false, cl);
            final Class<?> cbTaskCls = clsCallbackTask;
            final Class<?> coordCls = clsCoordinates;
            final Class<?> intSetCls = clsIntSet;
            final Method findSpace = mFindSpace, addItems = mAddItems;
            final Method getWriter = mGetModelWriter, scheduleCb = mScheduleCallback;
            final Constructor<?> wsCtor = ctorWorkspaceItem;
            final Class<?> itemInfoCls = clsItemInfo, appInfoCls = clsAppInfo;

            // hook Launcher.onResume -> 拿到 launcher/model，延迟提交填充任务（等 model loaded）
            Class<?> launcherCls = Class.forName("com.android.launcher3.Launcher", false, cl);
            Method onResume = launcherCls.getDeclaredMethod("onResume");
            onResume.setAccessible(true);
            final boolean[] queued = {false};
            hook(onResume).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
                Object result = chain.proceed();
                try {
                    if (queued[0]) return result;
                    if (!readEnabled()) {
                        note("disabled, skip fill");
                        markSnapMode(false);   // 抽屉模式也记录 mode=false，保证切回全铺时能识别模式切换、清空黑名单恢复
                        return result;
                    }
                    queued[0] = true;
                    Object launcher = chain.getThisObject();
                    android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());
                    final Object launcherRef = launcher;
                    h.postDelayed(() -> {
                        try { submitFill(launcherRef, enqueue, taskIface, itemInfoCls, appInfoCls,
                                wsCtor, findSpace, addItems, getWriter, scheduleCb,
                                coordCls, intSetCls, cbTaskCls, cl); }
                        catch (Throwable t) { note("submitFill err " + t); }
                    }, 2000);
                    note("FILL_SCHEDULED");
                } catch (Throwable t) { note("onResume hook err " + t); }
                return result;
            });

            // hook ModelLauncherCallbacks.onPackageAdded：shell/pm 装 app 时必走这里。
            // 原方法把 PackageUpdatedTask 入队（新 app 进 allAppsList.data），我们在其后 enqueue 填充任务。
            try {
                Class<?> cbCls = Class.forName("com.android.launcher3.model.ModelLauncherCallbacks", false, cl);
                Method onAdded = null;
                for (Method m : cbCls.getDeclaredMethods())
                    if ("onPackageAdded".equals(m.getName()) && m.getParameterCount() == 2) { onAdded = m; break; }
                if (onAdded != null) {
                    onAdded.setAccessible(true);
                    hook(onAdded).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
                        Object result = chain.proceed();
                        try {
                            if (!readEnabled()) return result;
                            String addedPkg = String.valueOf(chain.getArg(0));
                            note("PACKAGE_ADDED " + addedPkg + ", schedule fill");
                            // shell/pm 重新安装 = 用户明确要这个 app 回来：从黑名单移除，
                            // 否则之前被误判进黑名单的 app（测试包/系统包）永远无法自动上桌面。
                            unblacklist(addedPkg);
                            Object callbacks = chain.getThisObject();
                            Object executor = fieldOrGetter(callbacks, "taskExecutor");
                            if (executor == null) { note("NO taskExecutor"); return result; }
                            Method accept = findMethod(executor.getClass(), "accept");
                            if (accept == null) { note("NO accept"); return result; }
                            enqueueFill(executor, accept, taskIface, itemInfoCls, appInfoCls,
                                    wsCtor, findSpace, addItems, getWriter, scheduleCb,
                                    coordCls, intSetCls, cbTaskCls, cl);
                        } catch (Throwable t) { note("onPackageAdded fill err " + t); }
                        return result;
                    });
                    note("PACKAGE_ADDED hook installed");
                } else note("NO onPackageAdded");
            } catch (Throwable t) { note("pkg hook fail " + t); }

            blockDrawer(cl);
            note("READY desk-fill");
        } catch (Throwable e) { note("HOOK_FAILED " + e); }
    }

    /** 从 launcher 拿 model，提交填充任务（onResume 路径）。 */
    private void submitFill(Object launcher, Method enqueue, Class<?> taskIface,
                            Class<?> itemInfoCls, Class<?> appInfoCls, Constructor<?> wsCtor,
                            Method findSpace, Method addItems, Method getWriter, Method scheduleCb,
                            Class<?> coordCls, Class<?> intSetCls, Class<?> cbTaskCls, ClassLoader cl) throws Exception {
                    Object model = fieldOrGetter(launcher, "mModel", "getModel");
                    if (model == null) { note("NO model on launcher"); return; }
                    enqueueFill(model, enqueue, taskIface, itemInfoCls, appInfoCls, wsCtor,
                            findSpace, addItems, getWriter, scheduleCb, coordCls, intSetCls, cbTaskCls, cl);
    }

    /** 通用：把填充任务 enqueue 到给定 target（model 或 taskExecutor），方法为 enqueue/accept。 */
    private void enqueueFill(Object target, Method enqueue, Class<?> taskIface,
                            Class<?> itemInfoCls, Class<?> appInfoCls, Constructor<?> wsCtor,
                            Method findSpace, Method addItems, Method getWriter, Method scheduleCb,
                            Class<?> coordCls, Class<?> intSetCls, Class<?> cbTaskCls, ClassLoader cl) throws Exception {
                    InvocationHandler handler = (proxy, method, args) -> {
                        note("PROXY invoke " + method.getName() + " args=" + (args == null ? 0 : args.length));
                        if ("execute".equals(method.getName()) && args != null && args.length >= 3) {
                            try { fillWorkspace(args[0], args[1], args[2], itemInfoCls, appInfoCls,
                                    wsCtor, findSpace, addItems, getWriter, scheduleCb,
                                    coordCls, intSetCls, cbTaskCls, cl); }
                            catch (Throwable t) { note("fill err " + t); }
                        }
                        return null;
                    };
                    Object task = Proxy.newProxyInstance(cl, new Class<?>[]{taskIface}, handler);
                    enqueue.invoke(target, task);
                    note("FILL_QUEUED");
    }

    /** 堵住上划进 All Apps 抽屉（单独方法，onPackageLoaded 里调用）。 */
    private void blockDrawer(ClassLoader cl) {
            try {
                Class<?> portrait = Class.forName(
                        "com.android.launcher3.uioverrides.touchcontrollers.PortraitStatesTouchController", false, cl);
                Class<?> launcherState = Class.forName("com.android.launcher3.LauncherState", false, cl);
                Method getTarget = null;
                for (Method m : portrait.getDeclaredMethods())
                    if ("getTargetState".equals(m.getName()) && m.getParameterCount() == 2
                            && launcherState.isAssignableFrom(m.getReturnType())) { getTarget = m; break; }
                if (getTarget != null) {
                    getTarget.setAccessible(true);
                    final Object allApps = launcherState.getDeclaredField("ALL_APPS").get(null);
                    hook(getTarget).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
                        Object res = chain.proceed();
                        try {
                            if (readEnabled() && res == allApps) return chain.getArg(0);
                        } catch (Throwable ignored) {}
                        return res;
                    });
                    note("DRAWER_BLOCK hook installed");
                } else note("NO getTargetState");
            } catch (Throwable t) { note("drawer block fail " + t); }
    }


    /** ModelUpdateTask.execute 回调：把全部 app 铺进桌面。 */
    private void fillWorkspace(Object controller, Object bgModel, Object allApps,
                               Class<?> itemInfoCls, Class<?> appInfoCls, Constructor<?> wsCtor,
                               Method findSpace, Method addItems, Method getWriter, Method scheduleCb,
                               Class<?> coordCls, Class<?> intSetCls, Class<?> cbTaskCls, ClassLoader cl) throws Exception {
        note("fillWorkspace ENTER");
        // 网格尺寸：优先 IDP，失败用 4x6
        int cols = 4, rows = 6;
        try {
            Object idp = idpInstance(null, cl);
            if (idp != null) {
                cols = ((Number) fieldOrGetter(idp, "numColumns")).intValue();
                rows = ((Number) fieldOrGetter(idp, "numRows")).intValue();
            }
        } catch (Throwable ignored) {}
        if (cols < 2) cols = 4;
        if (rows < 2) rows = 6;
        note("GRID " + cols + "x" + rows);

        // 已占用格子 + 已有包名（去重）：从 bgModel.itemsIdMap 迭代现有 ItemInfo
        Set<String> occupied = new HashSet<>();
        Set<String> existingPkgs = new HashSet<>();
        int maxScreen = 0;
        try {
            Object wsd = fieldOrGetter(bgModel, "itemsIdMap");
            Iterable it = (Iterable) wsd;
            for (Object o : it) {
                if (!itemInfoCls.isInstance(o)) continue;
                int container = ((Number) fieldOrGetter(o, "container")).intValue();
                if (container != -100) continue;
                // 记录已有 app 包名，避免重复铺
                try {
                    Method tp = itemInfoCls.getMethod("getTargetPackage");
                    Object pkg = tp.invoke(o);
                    if (pkg != null) existingPkgs.add(pkg.toString());
                } catch (Throwable ignored) {}
                int scr = ((Number) fieldOrGetter(o, "screenId")).intValue();
                int cx = ((Number) fieldOrGetter(o, "cellX")).intValue();
                int cy = ((Number) fieldOrGetter(o, "cellY")).intValue();
                int sx = ((Number) fieldOrGetter(o, "spanX")).intValue();
                int sy = ((Number) fieldOrGetter(o, "spanY")).intValue();
                if (scr > maxScreen) maxScreen = scr;
                for (int dx = 0; dx < sx; dx++) for (int dy = 0; dy < sy; dy++)
                    occupied.add(scr + ":" + (cx + dx) + ":" + (cy + dy));
            }
        } catch (Throwable t) { note("occupied scan err " + t); }
        note("EXISTING pkgs=" + existingPkgs.size());

        List<Object> data = (List<Object>) fieldOrGetter(allApps, "data");
        if (data == null) { note("NO allApps.data"); return; }
        int[] screen = {0};
        int[] nextX = {0}, nextY = {0};
        List<Object> toAdd = new ArrayList<>();
        Set<String> addedPkgs = new HashSet<>();

        // ===== 持久黑名单机制：区分"用户移除的 app"、"新装 app"、"抽屉模式移出的 app" =====
        // desk_fill_state.conf : 第一行 mode=true/false（上次填充时的模式），后面每行=上次填充后桌面包名
        // desk_removed.conf     : 持久黑名单（每行一个包名）。用户主动移除的 app 永久跳过，跨重启保留。
        // 规则：
        //  1) 模式切换(抽屉->全铺)：清空黑名单，恢复此前移出/移除的 app，全量补铺。
        //  2) 全铺续跑：快照里有、当前桌面没有、且不在黑名单的 pkg = 用户用系统功能移除 -> 写入黑名单。
        //  3) 遍历 allApps：已在桌面 -> 跳过；在黑名单 -> 跳过（关键修复，跨重启不复活）；否则补上。
        String STATE = "/data/data/com.google.android.apps.nexuslauncher/files/desk_fill_state.conf";
        String BLACK = "/data/data/com.google.android.apps.nexuslauncher/files/desk_removed.conf";

        boolean nowFull = readEnabled();
        boolean wasFull = false;
        Set<String> snapshot = new HashSet<>();
        try {
            java.io.File sf = new java.io.File(STATE);
            if (sf.exists()) {
                java.io.BufferedReader br = new java.io.BufferedReader(new java.io.FileReader(sf));
                String ln; boolean first = true;
                while ((ln = br.readLine()) != null) {
                    ln = ln.trim();
                    if (ln.isEmpty()) continue;
                    if (first && ln.startsWith("mode=")) {
                        wasFull = Boolean.parseBoolean(ln.substring(5).trim());
                        first = false; continue;
                    }
                    first = false;
                    snapshot.add(ln);
                }
                br.close();
            }
        } catch (Throwable t) { note("state read err " + t); }

        // 读持久黑名单
        Set<String> removed = new LinkedHashSet<>();
        try {
            java.io.File bf = new java.io.File(BLACK);
            if (bf.exists()) {
                java.io.BufferedReader br = new java.io.BufferedReader(new java.io.FileReader(bf));
                String ln;
                while ((ln = br.readLine()) != null) {
                    ln = ln.trim();
                    if (!ln.isEmpty()) removed.add(ln);
                }
                br.close();
            }
        } catch (Throwable t) { note("blacklist read err " + t); }

        boolean modeSwitched = (wasFull != nowFull);
        // 抽屉 -> 全铺：清空黑名单，恢复所有此前移出/移除的 app
        if (modeSwitched && nowFull && !removed.isEmpty()) {
            removed.clear();
            note("MODE -> full-desk: BLACKLIST cleared");
        }
        // 全铺续跑：检测用户用系统功能移除的 app（快照里有、桌面已无、不在黑名单）
        int newlyRemoved = 0;
        if (nowFull && !modeSwitched) {
            for (String p : snapshot) {
                if (!existingPkgs.contains(p) && !removed.contains(p)) {
                    removed.add(p);
                    newlyRemoved++;
                    note("DETECT user-removed: " + p);
                }
            }
        }
        note("FILL_STATE nowFull=" + nowFull + " wasFull=" + wasFull + " switched=" + modeSwitched
                + " snapshot=" + snapshot.size() + " blacklist=" + removed.size() + " newRemoved=" + newlyRemoved);

        int skipped = 0;
        for (Object app : data) {
            if (!appInfoCls.isInstance(app)) continue;
            // 跳过已在桌面的 app（去重）+ 用户移出的黑名单
            String appPkg = null;
            try {
                Object cn = fieldOrGetter(app, "componentName");
                if (cn != null) {
                    Object pn = fieldOrGetter(cn, "getPackageName");
                    if (pn == null) pn = fieldOrGetter(cn, "mPackage");
                    if (pn != null) appPkg = pn.toString();
                }
            } catch (Throwable ignored) {}
            if (appPkg != null && existingPkgs.contains(appPkg)) { skipped++; continue; }
            // 持久黑名单：用户移除的 app 在任何一轮填充都不补回（跨重启生效）
            if (appPkg != null && removed.contains(appPkg)) {
                note("SKIP blacklisted: " + appPkg);
                skipped++;
                continue;
            }
            try {
                Object wi = wsCtor.newInstance(app);   // WorkspaceItemInfo(AppInfo) 带真实图标
                // 找空位：从当前 screen 的 nextX/nextY 开始，跳到下一页末尾
                boolean found = false;
                for (int guard = 0; guard < 1000 && !found; guard++) {
                    if (nextY[0] >= rows) { screen[0]++; nextX[0] = 0; nextY[0] = 0; }
                    String key = screen[0] + ":" + nextX[0] + ":" + nextY[0];
                    if (!occupied.contains(key)) {
                        setField(wi, "screenId", screen[0]);
                        setField(wi, "cellX", nextX[0]);
                        setField(wi, "cellY", nextY[0]);
                        setField(wi, "container", -100);
                        occupied.add(key);
                        nextX[0]++;
                        if (nextX[0] >= cols) { nextX[0] = 0; nextY[0]++; }
                        found = true;
                    } else {
                        nextX[0]++;
                        if (nextX[0] >= cols) { nextX[0] = 0; nextY[0]++; }
                    }
                }
                if (!found) continue;
                toAdd.add(wi);
                if (appPkg != null) addedPkgs.add(appPkg);
            } catch (Throwable t) { note("app skip " + t); }
        }

        // 写回持久黑名单（用户移除的 app 跨重启保留，这是不复活的关键）
        try {
            StringBuilder bb = new StringBuilder();
            for (String p : removed) bb.append(p).append('\n');
            java.io.File bf = new java.io.File(BLACK);
            java.io.File bparent = bf.getParentFile();
            if (bparent != null && !bparent.exists()) bparent.mkdirs();
            java.io.FileWriter bfw = new java.io.FileWriter(bf, false);
            bfw.write(bb.toString()); bfw.close();
            note("BLACKLIST saved n=" + removed.size());
        } catch (Throwable t) { note("blacklist write err " + t); }

        // 写回快照：mode=当前是否全铺 + 填充后桌面所有包名（已有 + 本次新增）
        try {
            Set<String> allOnDesk = new HashSet<>(existingPkgs);
            allOnDesk.addAll(addedPkgs);
            StringBuilder sb = new StringBuilder();
            sb.append("mode=").append(nowFull).append('\n');
            for (String p : allOnDesk) sb.append(p).append('\n');
            java.io.File sf = new java.io.File(STATE);
            java.io.File parent = sf.getParentFile();
            if (parent != null && !parent.exists()) parent.mkdirs();
            java.io.FileWriter fw = new java.io.FileWriter(sf, false);
            fw.write(sb.toString()); fw.close();
            note("STATE saved mode=" + nowFull + " pkgs=" + allOnDesk.size());
        } catch (Throwable t) { note("state write err " + t); }

        if (toAdd.isEmpty()) { note("nothing to add"); return; }
        addItems.invoke(getWriter.invoke(controller), toAdd);
        note("FILLED apps=" + toAdd.size() + " skipped=" + skipped + " pages=" + (screen[0] + 1));

        if (scheduleCb != null) {
            InvocationHandler cbHandler = (proxy, method, args) -> {
                if ("execute".equals(method.getName()) && args != null && args.length >= 1) {
                    try {
                        Object callbacks = args[0];
                        Method bind = findMethod(callbacks.getClass(), "bindItemsUpdated");
                        if (bind != null) bind.invoke(callbacks, new java.util.LinkedHashSet<>(toAdd));
                    } catch (Throwable ignored) {}
                }
                return null;
            };
            Object cbTask = Proxy.newProxyInstance(cl, new Class<?>[]{cbTaskCls}, cbHandler);
            scheduleCb.invoke(controller, cbTask);
        }
    }

    /** 只改快照首行 mode=，保留包名列表（抽屉模式下也记录，供切回全铺时识别模式切换）。 */
    private void markSnapMode(boolean full) {
        String STATE = "/data/data/com.google.android.apps.nexuslauncher/files/desk_fill_state.conf";
        try {
            java.io.File sf = new java.io.File(STATE);
            StringBuilder sb = new StringBuilder();
            sb.append("mode=").append(full).append('\n');
            if (sf.exists()) {
                java.io.BufferedReader br = new java.io.BufferedReader(new java.io.FileReader(sf));
                String ln;
                while ((ln = br.readLine()) != null) {
                    ln = ln.trim();
                    if (ln.isEmpty() || ln.startsWith("mode=")) continue;
                    sb.append(ln).append('\n');
                }
                br.close();
            }
            java.io.File parent = sf.getParentFile();
            if (parent != null && !parent.exists()) parent.mkdirs();
            java.io.FileWriter fw = new java.io.FileWriter(sf, false);
            fw.write(sb.toString()); fw.close();
            note("SNAP mode=" + full);
        } catch (Throwable t) { note("markSnapMode err " + t); }
    }

    private Object idpInstance(Class<?> want, ClassLoader cl) {
        try {
            Class<?> idp = Class.forName("com.android.launcher3.InvariantDeviceProfile", false, cl);
            Object inst = fieldOrGetter(idp, "INSTANCE");
            if (inst != null) {
                for (Method m : inst.getClass().getMethods()) {
                    if ("get".equals(m.getName()) && m.getParameterCount() == 1
                            && m.getParameterTypes()[0].getName().endsWith("Context")) continue;
                    if ("get".equals(m.getName()) && m.getParameterCount() == 0) return m.invoke(inst);
                }
            }
        } catch (Throwable ignored) {}
        return null;
    }

    /** 从持久黑名单移除指定包名（shell/pm 重装 app 时调用，允许重新铺回桌面）。 */
    private void unblacklist(String pkg) {
        if (pkg == null || pkg.isEmpty()) return;
        String BLACK = "/data/data/com.google.android.apps.nexuslauncher/files/desk_removed.conf";
        try {
            java.io.File bf = new java.io.File(BLACK);
            if (!bf.exists()) return;
            java.util.List<String> keep = new ArrayList<>();
            BufferedReader br = new BufferedReader(new FileReader(bf));
            String ln;
            boolean changed = false;
            while ((ln = br.readLine()) != null) {
                String t = ln.trim();
                if (t.isEmpty()) continue;
                if (t.equals(pkg)) { changed = true; continue; }
                keep.add(t);
            }
            br.close();
            if (!changed) return;
            StringBuilder sb = new StringBuilder();
            for (String p : keep) sb.append(p).append('\n');
            java.io.FileWriter fw = new java.io.FileWriter(bf, false);
            fw.write(sb.toString()); fw.close();
            note("UNBLACKLIST " + pkg + " (was in desk_removed.conf)");
        } catch (Throwable t) { note("unblacklist err " + t); }
    }

    private boolean readEnabled() {
        try {
            BufferedReader r = new BufferedReader(new FileReader(CONF));
            String line;
            while ((line = r.readLine()) != null) {
                if (line.trim().startsWith("enabled="))
                    return Boolean.parseBoolean(line.substring(line.indexOf('=') + 1).trim());
            }
            r.close();
        } catch (Throwable ignored) {}
        return false;
    }

    private static Object fieldOrGetter(Object target, String... names) throws Exception {
        if (target == null) return null;
        Class<?> c = target instanceof Class ? (Class<?>) target : target.getClass();
        for (String name : names) {
            try { Field f = findField(c, name); f.setAccessible(true); return f.get(target); } catch (Throwable ignored) {}
            try { Method m = c.getMethod(name); return m.invoke(target); } catch (Throwable ignored) {}
            try { Method m = c.getDeclaredMethod(name); m.setAccessible(true); return m.invoke(target); } catch (Throwable ignored) {}
        }
        return null;
    }
    private static Field findField(Class<?> c, String name) throws NoSuchFieldException {
        Class<?> x = c;
        while (x != null) { try { return x.getDeclaredField(name); } catch (NoSuchFieldException e) { x = x.getSuperclass(); } }
        throw new NoSuchFieldException(name);
    }
    private static Method findMethod(Class<?> c, String name) {
        Class<?> x = c;
        while (x != null) {
            for (Method m : x.getDeclaredMethods())
                if (name.equals(m.getName()) && m.getParameterCount() == 1) { m.setAccessible(true); return m; }
            x = x.getSuperclass();
        }
        return null;
    }
    private static void setField(Object target, String name, Object value) throws Exception {
        if (target == null) return;
        Field f = findField(target.getClass(), name); f.setAccessible(true); f.set(target, value);
    }
    private void note(String s) { try { log(4, TAG, s); } catch (Throwable ignored) {} }
}
