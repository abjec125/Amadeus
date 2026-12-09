package dev.local.sunwindowdemo.pick;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.os.Bundle;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.Filter;
import android.widget.Filterable;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Arrays;
import java.util.Locale;
import java.util.Set;

/**
 * 排除应用列表：勾选的应用内长按不会触发任何识别（游戏、输入法等）。
 * 分「第三方应用」「系统应用」两组，默认显示第三方。
 */
public class ExcludeAppsActivity extends Activity {

    static final String KEY_EXCLUDED = "excluded_pkgs";

    /** 设备实测的第三方应用包名（pm list packages -3），用于可靠区分第三方/系统。 */
    private static final Set<String> THIRD_PARTY = new HashSet<String>(Arrays.asList(
        "a.baozouptu", "app.mihon", "bin.mt.plus", "bin.mt.termex",
        "cn.igxe", "cn.myflv.monitor.noactive", "com.JMComic3.app", "com.accessibilitymanager",
        "com.aihuishou.opt", "com.autonavi.minimap", "com.auvfun", "com.baidu.tieba",
        "com.byyoung.setting", "com.coolapk.market", "com.deepseek.chat", "com.droiddeck.launcher",
        "com.duokan.phone.remotecontroller", "com.eg.android.AlipayGphone", "com.example.ourom", "com.example.piliplus",
        "com.fiveplay", "com.flyfishstudio.wearosbox", "com.github.metacubex.clash.meta", "com.google.android.apps.bard",
        "com.google.android.contactkeys", "com.google.android.safetycore", "com.google.android.youtube", "com.google.ar.core",
        "com.hyper.gallery.plugin", "com.iamcanincan.opticon", "com.iflytek.elpmobile.smartlearning", "com.jd.jdlogistic",
        "com.jingdong.app.mall", "com.junshang.nfcpass", "com.larus.nova", "com.max.xiaoheihe",
        "com.mfcloudcalculate.networkdisk", "com.microsoft.emmx", "com.miui.calculator", "com.moondroplab.moondrop.moondrop_app",
        "com.motorola.audiorecorder", "com.netease.buff", "com.netease.cloudmusic", "com.netease.uu",
        "com.netease.uuremote", "com.next.transfer", "com.omarea.vtools", "com.omofuns.com",
        "com.rong862.bear", "com.rosan.installer.x", "com.sankuai.meituan", "com.simpleweather.app",
        "com.ss.android.ugc.aweme", "com.szjlc.mobile", "com.taobao.idlefish", "com.taobao.taobao",
        "com.tencent.mm", "com.tencent.mobileqq", "com.tencent.tmgp.sgame", "com.tencent.wetype",
        "com.twitter.android", "com.valvesoftware.android.steam.community", "com.weilaishanhai.oopz", "com.winter.nodevideo",
        "com.xayah.databackup", "com.xiaomi.xmsf", "com.xunmeng.pinduoduo", "com.yueme.itv",
        "com.ztgame.bob", "de.syss.MifareClassicTool", "dev.mlm.wifi_exporter", "dev.nativecomplements.module",
        "dev.pixelmotion.a10.recents", "eu.kanade.tachiyomi.extension.all.dlsite", "eu.kanade.tachiyomi.extension.all.globalcomix", "eu.kanade.tachiyomi.extension.all.komga",
        "eu.kanade.tachiyomi.extension.all.lemoon", "eu.kanade.tachiyomi.extension.all.mangadex", "eu.kanade.tachiyomi.extension.all.mangamillion", "eu.kanade.tachiyomi.extension.all.mitaku",
        "eu.kanade.tachiyomi.extension.all.namicomi", "eu.kanade.tachiyomi.extension.all.pixiv", "eu.kanade.tachiyomi.extension.all.saymanhwa", "eu.kanade.tachiyomi.extension.all.toomics",
        "eu.kanade.tachiyomi.extension.all.webtoons", "eu.kanade.tachiyomi.extension.all.xcomic", "eu.kanade.tachiyomi.extension.all.yellownote", "eu.kanade.tachiyomi.extension.en.mangadotnet",
        "eu.kanade.tachiyomi.extension.zh.creativecomic", "eu.kanade.tachiyomi.extension.zh.dongmanmanhua", "eu.kanade.tachiyomi.extension.zh.iqiyi", "eu.kanade.tachiyomi.extension.zh.kuaikanmanhua",
        "eu.kanade.tachiyomi.extension.zh.noyacg", "eu.kanade.tachiyomi.extension.zh.tencentcomics", "github.tornaco.android.thanos", "idm.internet.download.manager.plus",
        "io.github.jhl337.qqhook", "io.github.liuran001.mmliquidglass", "io.github.magisk317.mipush", "io.github.proify.lyricon",
        "io.github.qauxv", "jp.pxv.android", "li.songe.gkd", "mark.via",
        "me.alzz.awsl", "me.weishu.kernelsu", "me.yxp.qfun", "moe.ouom.neriplayer",
        "moe.reimu.catshare", "moe.shizuku.privileged.api", "nep.timeline.cirno", "net.oneplus.weather",
        "org.lsposed.corepatch", "org.lsposed.manager", "ru.maximoff.apktool", "sg.fqmmv.iawsza",
        "tv.danmaku.bili", "xzr.konabess"
    ));

    private static class AppItem {
        String pkg;
        String label;
        boolean checked;
        boolean system;
    }

    private AppAdapter adapter;
    private final List<AppItem> third = new ArrayList<AppItem>();
    private final List<AppItem> systemApps = new ArrayList<AppItem>();
    private boolean showSystem = false;
    private Button tabThird;
    private Button tabSystem;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setTitle("排除应用（长按不触发）");

        SharedPreferences prefs = getSharedPreferences("settings", MODE_PRIVATE);
        Set<String> selected = new HashSet<String>();
        String raw = prefs.getString(KEY_EXCLUDED, "");
        if (raw != null && raw.length() > 0) {
            for (String p : raw.split(",")) {
                String t = p.trim();
                if (t.length() > 0) selected.add(t);
            }
        }

        loadApps(selected);
        float d = getResources().getDisplayMetrics().density;

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.rgb(245, 245, 247));
        root.setPadding(dp(d, 16), dp(d, 14), dp(d, 16), dp(d, 14));

        TextView hint = new TextView(this);
        hint.setText("勾选的应用内长按图片不会触发识屏/提取。默认显示第三方应用，可切到系统应用。\n"
                + "保存后，重新打开目标应用即可生效。");
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        hint.setTextColor(Color.rgb(90, 90, 90));
        hint.setLineSpacing(3f, 1f);
        root.addView(hint);

        // ---- 分组标签 ----
        LinearLayout tabs = new LinearLayout(this);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams tbp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tbp.topMargin = dp(d, 10);
        tabs.setLayoutParams(tbp);

        tabThird = new Button(this);
        tabThird.setText("第三方应用 (" + third.size() + ")");
        tabSystem = new Button(this);
        tabSystem.setText("系统应用 (" + systemApps.size() + ")");
        LinearLayout.LayoutParams tabp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tabThird.setLayoutParams(tabp);
        tabSystem.setLayoutParams(tabp);
        tabs.addView(tabThird);
        tabs.addView(tabSystem);
        root.addView(tabs);

        EditText search = new EditText(this);
        search.setHint("搜索应用名或包名");
        search.setSingleLine(true);
        search.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        search.setBackgroundColor(Color.WHITE);
        search.setPadding(dp(d, 12), dp(d, 10), dp(d, 12), dp(d, 10));
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sp.topMargin = dp(d, 8);
        search.setLayoutParams(sp);
        root.addView(search);

        adapter = new AppAdapter(this, current());
        ListView list = new ListView(this);
        list.setAdapter(adapter);
        list.setCacheColorHint(Color.TRANSPARENT);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        lp.topMargin = dp(d, 8);
        list.setLayoutParams(lp);
        root.addView(list);

        tabThird.setOnClickListener(v -> switchTab(false));
        tabSystem.setOnClickListener(v -> switchTab(true));
        updateTabStyle();
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) { adapter.getFilter().filter(s); }
            public void afterTextChanged(android.text.Editable s) {}
        });

        Button save = new Button(this);
        save.setText("保存排除列表");
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bp.topMargin = dp(d, 10);
        save.setLayoutParams(bp);
        save.setOnClickListener(v -> save());
        root.addView(save);

        setContentView(root);
    }

    private List<AppItem> current() {
        return showSystem ? systemApps : third;
    }

    private void switchTab(boolean toSystem) {
        showSystem = toSystem;
        adapter.setSource(current());
        adapter.getFilter().filter("");
        updateTabStyle();
    }

    private void updateTabStyle() {
        tabThird.setBackgroundColor(showSystem ? Color.rgb(225, 225, 228) : Color.rgb(120, 160, 240));
        tabThird.setTextColor(showSystem ? Color.rgb(80, 80, 80) : Color.WHITE);
        tabSystem.setBackgroundColor(showSystem ? Color.rgb(120, 160, 240) : Color.rgb(225, 225, 228));
        tabSystem.setTextColor(showSystem ? Color.WHITE : Color.rgb(80, 80, 80));
    }

    private void loadApps(Set<String> selected) {
        third.clear();
        systemApps.clear();
        PackageManager pm = getPackageManager();

        Set<String> thirdPkgs = new HashSet<String>();
        try {
            Process p = Runtime.getRuntime().exec(new String[]{"pm", "list", "packages", "-3"});
            java.io.BufferedReader r = new java.io.BufferedReader(
                    new java.io.InputStreamReader(p.getInputStream()));
            String line;
            while ((line = r.readLine()) != null) {
                if (line.startsWith("package:")) {
                    String pkg = line.substring(8).trim();
                    if (pkg.length() > 0 && !Consts.ID.equals(pkg)) thirdPkgs.add(pkg);
                }
            }
            r.close();
            p.waitFor();
        } catch (Throwable ignored) {}

        java.util.Map<String, ApplicationInfo> infos = new java.util.HashMap<String, ApplicationInfo>();
        List<ApplicationInfo> apps = pm.getInstalledApplications(
                PackageManager.MATCH_UNINSTALLED_PACKAGES);
        for (ApplicationInfo ai : apps) {
            if (ai.packageName != null) infos.put(ai.packageName, ai);
        }

        Set<String> allThird = new HashSet<String>(thirdPkgs);
        allThird.addAll(THIRD_PARTY);
        allThird.remove(Consts.ID);
        for (String pkg : allThird) {
            AppItem item = new AppItem();
            item.pkg = pkg;
            item.system = false;
            ApplicationInfo ai = infos.get(pkg);
            try {
                item.label = ai == null ? pkg : ai.loadLabel(pm).toString();
            } catch (Throwable t) {
                item.label = pkg;
            }
            item.checked = selected.contains(pkg);
            third.add(item);
        }

        for (ApplicationInfo ai : apps) {
            String pkg = ai.packageName;
            if (pkg == null || allThird.contains(pkg) || Consts.ID.equals(pkg)) continue;
            AppItem item = new AppItem();
            item.pkg = pkg;
            item.system = true;
            try {
                item.label = ai.loadLabel(pm).toString();
            } catch (Throwable t) {
                item.label = pkg;
            }
            item.checked = selected.contains(pkg);
            systemApps.add(item);
        }

        Comparator<AppItem> cmp = new Comparator<AppItem>() {
            @Override
            public int compare(AppItem a, AppItem b) {
                return a.label.compareToIgnoreCase(b.label);
            }
        };
        Collections.sort(third, cmp);
        Collections.sort(systemApps, cmp);
    }

    private void save() {
        StringBuilder sb = new StringBuilder();
        appendChecked(sb, third);
        appendChecked(sb, systemApps);
        getSharedPreferences("settings", MODE_PRIVATE).edit()
                .putString(KEY_EXCLUDED, sb.toString())
                .commit();
        int n = 0;
        for (String s : sb.toString().split(",")) if (s.length() > 0) n++;
        Toast.makeText(this, "已保存，排除 " + n + " 个应用（重新打开目标应用后生效）",
                Toast.LENGTH_SHORT).show();
        finish();
    }

    private static void appendChecked(StringBuilder sb, List<AppItem> list) {
        for (AppItem item : list) {
            if (item.checked) {
                if (sb.length() > 0) sb.append(',');
                sb.append(item.pkg);
            }
        }
    }

    private int dp(float density, float value) {
        return Math.round(value * density);
    }

    private static class AppAdapter extends BaseAdapter implements Filterable {
        private final Context ctx;
        private List<AppItem> source;
        private List<AppItem> shown;
        private Filter filter;

        AppAdapter(Context ctx, List<AppItem> source) {
            this.ctx = ctx;
            this.source = source;
            this.shown = new ArrayList<AppItem>(source);
        }

        void setSource(List<AppItem> s) {
            this.source = s;
        }

        @Override public int getCount() { return shown.size(); }
        @Override public Object getItem(int i) { return shown.get(i); }
        @Override public long getItemId(int i) { return i; }

        @Override
        public View getView(int i, View convertView, ViewGroup parent) {
            View v = convertView;
            Holder h;
            if (v == null) {
                v = new LinearLayout(ctx);
                ((LinearLayout) v).setOrientation(LinearLayout.HORIZONTAL);
                ((LinearLayout) v).setGravity(android.view.Gravity.CENTER_VERTICAL);
                ((LinearLayout) v).setPadding(12, 16, 12, 16);
                CheckBox cb = new CheckBox(ctx);
                TextView tv = new TextView(ctx);
                tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
                tv.setTextColor(Color.rgb(30, 30, 30));
                LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                tp.leftMargin = 10;
                tv.setLayoutParams(tp);
                ((LinearLayout) v).addView(cb);
                ((LinearLayout) v).addView(tv);
                h = new Holder();
                h.cb = cb;
                h.tv = tv;
                v.setTag(h);
            } else {
                h = (Holder) v.getTag();
            }
            final AppItem item = shown.get(i);
            h.tv.setText(item.label + "\n" + item.pkg);
            h.cb.setChecked(item.checked);
            h.cb.setOnCheckedChangeListener((buttonView, isChecked) -> item.checked = isChecked);
            return v;
        }

        @Override
        public Filter getFilter() {
            if (filter == null) {
                filter = new Filter() {
                    @Override protected FilterResults performFiltering(CharSequence q) {
                        FilterResults r = new FilterResults();
                        List<AppItem> list = new ArrayList<AppItem>();
                        String needle = q == null ? "" : q.toString().trim().toLowerCase(Locale.US);
                        if (needle.length() == 0) {
                            list.addAll(source);
                        } else {
                            for (AppItem item : source) {
                                if (item.label.toLowerCase(Locale.US).contains(needle)
                                        || item.pkg.toLowerCase(Locale.US).contains(needle)) {
                                    list.add(item);
                                }
                            }
                        }
                        r.values = list;
                        r.count = list.size();
                        return r;
                    }
                    @Override @SuppressWarnings("unchecked")
                    protected void publishResults(CharSequence q, FilterResults r) {
                        shown = (List<AppItem>) r.values;
                        notifyDataSetChanged();
                    }
                };
            }
            return filter;
        }

        private static class Holder {
            CheckBox cb;
            TextView tv;
        }
    }
}
