package dev.local.sunwindowdemo.features.drawer;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.PixelFormat;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/** 用标准 PackageManager 查询已安装 app（顶层启动器图标），与 Launcher 原生 model 解耦。 */
final class AppLoader {
    static final class App {
        final String label;
        final String pkg;
        final String activity;
        final Bitmap icon;
        App(String label, String pkg, String activity, Bitmap icon) {
            this.label = label; this.pkg = pkg; this.activity = activity; this.icon = icon;
        }
    }

    static List<App> load(Context ctx) {
        List<App> out = new ArrayList<>();
        try {
            PackageManager pm = ctx.getPackageManager();
            Intent i = new Intent(Intent.ACTION_MAIN, null);
            i.addCategory(Intent.CATEGORY_LAUNCHER);
            List<ResolveInfo> ris = pm.queryIntentActivities(i, PackageManager.MATCH_ALL);
            for (ResolveInfo ri : ris) {
                try {
                    CharSequence lbl = ri.loadLabel(pm);
                    String label = lbl == null ? ri.activityInfo.name : lbl.toString();
                    out.add(new App(label, ri.activityInfo.packageName, ri.activityInfo.name,
                            toBitmap(ri.loadIcon(pm))));
                } catch (Throwable ignored) {}
            }
            Collections.sort(out, (a, b) -> a.label.compareToIgnoreCase(b.label));
        } catch (Throwable ignored) {}
        return out;
    }

    private static Bitmap toBitmap(Drawable d) {
        if (d == null) return null;
        try {
            int w = d.getIntrinsicWidth() > 0 ? d.getIntrinsicWidth() : 96;
            int h = d.getIntrinsicHeight() > 0 ? d.getIntrinsicHeight() : 96;
            // 限制上限，避免超大图标占内存
            if (w > 192 || h > 192) { w = 192; h = 192; }
            d = d.mutate();
            Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            Canvas cv = new Canvas(bmp);
            d.setBounds(0, 0, w, h);
            d.draw(cv);
            return bmp;
        } catch (Throwable e) { return null; }
    }

    static Intent launchIntent(Context ctx, App app) {
        try {
            PackageManager pm = ctx.getPackageManager();
            Intent i = pm.getLaunchIntentForPackage(app.pkg);
            if (i != null) return i;
        } catch (Throwable ignored) {}
        Intent i = new Intent(Intent.ACTION_MAIN);
        i.addCategory(Intent.CATEGORY_LAUNCHER);
        i.setClassName(app.pkg, app.activity);
        i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return i;
    }
}
