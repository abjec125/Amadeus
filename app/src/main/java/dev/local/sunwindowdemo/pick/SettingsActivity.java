package dev.local.sunwindowdemo.pick;

import dev.local.sunwindowdemo.R;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/** 模块设置界面：Material You 卡片风格，动态取色 + 跟随系统深色主题。 */
public class SettingsActivity extends Activity {

    private static final int MODE_SYSTEM = 1001;
    private static final int MODE_OWN = 1002;

    // 主题色（onCreate 中按系统取色 + 深浅色计算）
    private int BG, CARD, STATUS, TEXT, SUB, ACCENT, ICONBG, DIVIDER, EDITBG;
    private boolean dark;

    private float d;
    private EditText holdInput;
    private TextView dotSystem;
    private TextView dotOwn;
    private TextView rootHint;
    private CheckBox suppress;
    private CheckBox suggestMode;
    private CheckBox hapticOff;
    private CheckBox freeformGesture;
    private boolean hasRoot;
    private int checkedMode = MODE_SYSTEM;
    private int checkedSensitivity = 1;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        super.onCreate(savedInstanceState);
        d = getResources().getDisplayMetrics().density;

        SharedPreferences prefs = getSharedPreferences("settings", MODE_PRIVATE);
        // 主题模式：0=跟随系统 1=浅色 2=深色
        int themeMode = prefs.getInt("theme_mode", 0);
        int uiMode = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        dark = themeMode == 2 || (themeMode == 0 && uiMode == Configuration.UI_MODE_NIGHT_YES);
        resolveThemeColors();

        int hold = prefs.getInt("hold_ms", 500);
        boolean sys = !prefs.contains("sys_select") || prefs.getBoolean("sys_select", true);
        // 拦截菜单、关振动默认关闭；建议按钮默认打开
        boolean sup = prefs.contains("suppress") && prefs.getBoolean("suppress", false);
        boolean suggest = !prefs.contains("suggest_mode") || prefs.getBoolean("suggest_mode", true);
        // haptic_off=true 表示关闭振动；默认 false（不关，保留原振动）
        boolean hapticOffOn = prefs.contains("haptic_off") && prefs.getBoolean("haptic_off", false);
        // 小窗手势默认开启
        boolean gestureOn = !prefs.contains("freeform_gesture")
                || prefs.getBoolean("freeform_gesture", true);
        checkedMode = sys ? MODE_SYSTEM : MODE_OWN;

        try {
            Bundle r = getContentResolver().call(ConfigProvider.URI, "check_root", null, null);
            hasRoot = r != null && r.getBoolean("root", false);
        } catch (Throwable ignored) {
        }

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(BG);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(22), dp(28), dp(22), dp(24));
        sv.addView(root, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // ---- 顶部大标题 ----
        TextView title = new TextView(this);
        title.setText("Amadeus");
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 34);
        title.setTextColor(TEXT);
        title.setTypeface(Typeface.DEFAULT);
        root.addView(title);

        // ---- 状态卡：读真实 hook 心跳判断 ----
        boolean active = false;
        try {
            Bundle st = getContentResolver().call(ConfigProvider.URI, "hook_status", null, null);
            active = st != null && st.getBoolean("active", false);
        } catch (Throwable ignored) {
        }
        LinearLayout statusCard = new LinearLayout(this);
        statusCard.setOrientation(LinearLayout.HORIZONTAL);
        statusCard.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable sgd = new GradientDrawable();
        sgd.setCornerRadius(dp(20));
        sgd.setColor(STATUS);
        statusCard.setBackground(sgd);
        statusCard.setPadding(dp(18), dp(18), dp(14), dp(18));
        LinearLayout.LayoutParams scp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(130));
        scp.topMargin = dp(22);
        statusCard.setLayoutParams(scp);

        LinearStatusBlock block = new LinearStatusBlock();
        TextView s1 = new TextView(this);
        s1.setText(active ? "运行中" : "未激活");
        s1.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        s1.setTextColor(active ? ACCENT : SUB);
        s1.setTypeface(Typeface.DEFAULT_BOLD);
        block.addView(s1);
        TextView s2 = new TextView(this);
        s2.setText(active ? "模块已注入，长按识别可用" : "请在 LSPosed 启用模块并勾选作用域");
        s2.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        s2.setTextColor(SUB);
        LinearLayout.LayoutParams s2p = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        s2p.topMargin = dp(4);
        s2.setLayoutParams(s2p);
        block.addView(s2);
        TextView s3 = new TextView(this);
        s3.setText("版本：1.0  ·  LSPosed 模块");
        s3.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        s3.setTextColor(SUB);
        LinearLayout.LayoutParams s3p = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        s3p.topMargin = dp(10);
        s3.setLayoutParams(s3p);
        block.addView(s3);
        statusCard.addView(block, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        ImageView check = new ImageView(this);
        check.setImageResource(active ? R.drawable.ic_check : R.drawable.ic_info);
        check.setColorFilter(active ? ACCENT : SUB, PorterDuff.Mode.SRC_IN);
        check.setAlpha(active ? 200 : 120);
        check.setScaleType(ImageView.ScaleType.FIT_CENTER);
        statusCard.addView(check, new LinearLayout.LayoutParams(dp(66), dp(66)));
        root.addView(statusCard);

        // ---- 卡片一：识别配置 ----
        LinearLayout card1 = card();
        root.addView(card1);

        // 长按时长
        holdInput = new EditText(this);
        holdInput.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        holdInput.setText(String.format(java.util.Locale.US, "%.1f", hold / 1000f));
        holdInput.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        holdInput.setTextColor(TEXT);
        holdInput.setSingleLine(true);
        holdInput.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        holdInput.setBackgroundColor(Color.TRANSPARENT);
        GradientDrawable editBg = new GradientDrawable();
        editBg.setCornerRadius(dp(10));
        editBg.setColor(EDITBG);
        holdInput.setBackground(editBg);
        holdInput.setPadding(dp(10), dp(8), dp(10), dp(8));
        card1.addView(row(R.drawable.ic_time, "长按时长", "", holdInput, false, null));

        card1.addView(divider());

        // 灵敏度四档：低/中/高/极高
        checkedSensitivity = prefs.getInt("sensitivity", 1);
        final String[] senLabels = {"低", "中", "高", "极高"};
        LinearLayout senSeg = new LinearLayout(this);
        senSeg.setOrientation(LinearLayout.HORIZONTAL);
        senSeg.setGravity(Gravity.CENTER);
        final TextView[] senViews = new TextView[4];
        for (int i = 0; i < 4; i++) {
            final int idx = i;
            TextView seg = new TextView(this);
            seg.setText(senLabels[i]);
            seg.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            seg.setGravity(Gravity.CENTER);
            seg.setSingleLine(true);
            seg.setMinHeight(dp(34));
            seg.setPadding(dp(4), dp(8), dp(4), dp(8));
            GradientDrawable sbg = new GradientDrawable();
            sbg.setCornerRadius(dp(12));
            sbg.setColor(i == checkedSensitivity ? ACCENT : EDITBG);
            seg.setBackground(sbg);
            seg.setTextColor(i == checkedSensitivity
                    ? (dark ? Color.rgb(18, 20, 22) : Color.WHITE) : SUB);
            // 固定宽度（不用 weight：row() 会把 accessory 的 LayoutParams 覆盖成
            // WRAP_CONTENT，weight 在 WRAP_CONTENT 下失效导致文字挤在一起）。
            LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(
                    dp(46), ViewGroup.LayoutParams.WRAP_CONTENT);
            sp.leftMargin = dp(3);
            sp.rightMargin = dp(3);
            seg.setLayoutParams(sp);
            seg.setOnClickListener(v -> {
                checkedSensitivity = idx;
                for (int j = 0; j < 4; j++) {
                    ((GradientDrawable) senViews[j].getBackground())
                            .setColor(j == idx ? ACCENT : EDITBG);
                    senViews[j].setTextColor(j == idx
                            ? (dark ? Color.rgb(18, 20, 22) : Color.WHITE) : SUB);
                }
            });
            senViews[i] = seg;
            senSeg.addView(seg);
        }
        card1.addView(row(R.drawable.ic_apps, "灵敏度", "", senSeg, false, null));

        card1.addView(divider());

        dotSystem = dot(sys);
        card1.addView(row(R.drawable.ic_layers, "系统原生识屏",
                "速度慢，准确度高",
                dotSystem, false, new View.OnClickListener() {
                    @Override public void onClick(View v) { pick(MODE_SYSTEM); }
                }));
        dotOwn = dot(!sys);
        card1.addView(row(R.drawable.ic_apps, "模块内置识屏",
                "速度快，准确度低",
                dotOwn, false, new View.OnClickListener() {
                    @Override public void onClick(View v) { pick(MODE_OWN); }
                }));

        card1.addView(divider());

        // 拦截长按菜单
        suppress = new CheckBox(this);
        suppress.setChecked(sup);
        suppress.setButtonTintList(ColorStateList.valueOf(ACCENT));
        card1.addView(row(R.drawable.ic_block, "拦截应用长按菜单",
                "", suppress, false, null));

        card1.addView(divider());

        // 建议按钮模式（Aicy 风格）
        suggestMode = new CheckBox(this);
        suggestMode.setChecked(suggest);
        suggestMode.setButtonTintList(ColorStateList.valueOf(ACCENT));
        card1.addView(row(R.drawable.ic_apps, "长按后弹出建议按钮",
                "", suggestMode, false, null));

        card1.addView(divider());

        // 关闭长按振动
        hapticOff = new CheckBox(this);
        hapticOff.setChecked(hapticOffOn);
        hapticOff.setButtonTintList(ColorStateList.valueOf(ACCENT));
        card1.addView(row(R.drawable.ic_block, "关闭长按振动",
                "", hapticOff, false, null));

        card1.addView(divider());

        // 小窗手势：上划小白条到顶
        freeformGesture = new CheckBox(this);
        freeformGesture.setChecked(gestureOn);
        freeformGesture.setButtonTintList(ColorStateList.valueOf(ACCENT));
        card1.addView(row(R.drawable.ic_layers, "上划小白条进入小窗",
                "拖到顶部后松手", freeformGesture, false, null));

        // ---- 卡片二：状态与信息 ----
        LinearLayout card2 = card();
        root.addView(card2);

        rootHint = new TextView(this);
        rootHint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        rootHint.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        card2.addView(row(R.drawable.ic_shield, "Root 授权", "", rootHint, false, null));
        updateRootHint();

        card2.addView(divider());
        final TextView themeValue = new TextView(this);
        themeValue.setText(themeMode == 0 ? "跟随系统" : (themeMode == 1 ? "浅色" : "深色"));
        themeValue.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        themeValue.setTextColor(ACCENT);
        themeValue.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        final int themeModeFinal = themeMode;
        card2.addView(row(R.drawable.ic_apps, "深色主题",
                "点击切换：跟随系统 / 浅色 / 深色", themeValue, false,
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        int next = (themeModeFinal + 1) % 3;
                        getSharedPreferences("settings", MODE_PRIVATE).edit()
                                .putInt("theme_mode", next).commit();
                        themeValue.setText(next == 0 ? "跟随系统" : (next == 1 ? "浅色" : "深色"));
                        recreate();
                    }
                }));

        card2.addView(divider());
        card2.addView(row(R.drawable.ic_info, "作用域",
                "已内置推荐作用域（全部已安装应用）。在 LSPosed 勾选本模块后点右上角「推荐」即可全选。",
                null, false, null));

        card2.addView(divider());
        int excludedCount = 0;
        String rawEx = prefs.getString(ExcludeAppsActivity.KEY_EXCLUDED, "");
        if (rawEx != null && rawEx.length() > 0) {
            for (String p : rawEx.split(",")) if (p.trim().length() > 0) excludedCount++;
        }
        TextView exCount = new TextView(this);
        exCount.setText(excludedCount > 0 ? excludedCount + " 个" : "");
        exCount.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        exCount.setTextColor(SUB);
        exCount.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        card2.addView(row(R.drawable.ic_list, "排除应用",
                "勾选后这些应用内长按不触发识别", exCount, true, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        startActivity(new Intent(SettingsActivity.this, ExcludeAppsActivity.class));
                    }
                }));

        // ---- 保存 ----
        LinearLayout card3 = card();
        card3.addView(row(R.drawable.ic_check, "保存设置",
                "", null, true, new View.OnClickListener() {
                    @Override public void onClick(View v) { save(); }
                }));
        card3.addView(divider());
        card3.addView(row(R.drawable.ic_info, "关于 Amadeus",
                "", null, true, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        startActivity(new Intent(SettingsActivity.this, AboutActivity.class));
                    }
                }));
        root.addView(card3);

        setContentView(sv);
    }

    /** 按系统主题取色：Android 12+ 用系统动态色（system_accent1），深色/浅色分别计算。 */
    private void resolveThemeColors() {
        int accent;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            try {
                // Material You 动态主色：浅色用 600、深色用 200，对比度更合适
                accent = getResources().getColor(dark
                        ? android.R.color.system_accent1_200
                        : android.R.color.system_accent1_600, getTheme());
            } catch (Throwable t) {
                accent = Color.rgb(45, 105, 110);
            }
        } else {
            TypedValue tv = new TypedValue();
            accent = getTheme().resolveAttribute(android.R.attr.colorAccent, tv, true)
                    ? tv.data : Color.rgb(45, 105, 110);
        }
        if (dark) {
            BG = Color.rgb(18, 20, 22);
            CARD = Color.rgb(32, 36, 39);
            STATUS = mix(Color.rgb(32, 36, 39), accent, 0.22f);
            TEXT = Color.rgb(232, 234, 236);
            SUB = Color.rgb(154, 160, 166);
            ICONBG = mix(CARD, accent, 0.28f);
            DIVIDER = Color.rgb(58, 63, 67);
            EDITBG = Color.rgb(45, 50, 54);
            ACCENT = blendWithWhite(accent, 0.35f); // 深色底上提亮强调色
        } else {
            BG = Color.rgb(255, 255, 255);
            CARD = Color.rgb(232, 238, 240);
            STATUS = mix(Color.rgb(232, 238, 240), accent, 0.18f);
            TEXT = Color.rgb(32, 36, 38);
            SUB = Color.rgb(95, 107, 110);
            ICONBG = mix(CARD, accent, 0.22f);
            DIVIDER = Color.rgb(214, 224, 226);
            EDITBG = BG;
            ACCENT = accent;
        }
    }

    /** c1 与 c2 按比例混合。 */
    private static int mix(int c1, int c2, float ratio) {
        int r = Math.round(Color.red(c1) * (1 - ratio) + Color.red(c2) * ratio);
        int g = Math.round(Color.green(c1) * (1 - ratio) + Color.green(c2) * ratio);
        int b = Math.round(Color.blue(c1) * (1 - ratio) + Color.blue(c2) * ratio);
        return Color.rgb(r, g, b);
    }

    private static int blendWithWhite(int c, float ratio) {
        return mix(c, Color.WHITE, ratio);
    }

    private void pick(int mode) {
        checkedMode = mode;
        dotSystem.setText(mode == MODE_SYSTEM ? "●" : "○");
        dotOwn.setText(mode == MODE_OWN ? "●" : "○");
        updateRootHint();
    }

    private void updateRootHint() {
        if (rootHint == null) return;
        if (checkedMode == MODE_SYSTEM) {
            rootHint.setText(hasRoot ? "已授权" : "未授权");
            rootHint.setTextColor(hasRoot ? Color.rgb(38, 140, 80) : Color.rgb(190, 70, 50));
        } else {
            rootHint.setText("不需要");
            rootHint.setTextColor(SUB);
        }
    }

    private void save() {
        float sec;
        try {
            sec = Float.parseFloat(holdInput.getText().toString().trim());
        } catch (Throwable t) {
            sec = 0.5f;
        }
        if (sec < 0.1f) sec = 0.1f;
        if (sec > 5f) sec = 5f;
        int holdMs = Math.round(sec * 1000);
        boolean sys = checkedMode == MODE_SYSTEM;
        boolean sup = suppress.isChecked();

        getSharedPreferences("settings", MODE_PRIVATE).edit()
                .putInt("hold_ms", holdMs)
                .putBoolean("sys_select", sys)
                .putBoolean("suppress", sup)
                .putBoolean("suggest_mode", suggestMode.isChecked())
                .putBoolean("haptic_off", hapticOff.isChecked())
                .putBoolean("freeform_gesture", freeformGesture.isChecked())
                .putInt("sensitivity", checkedSensitivity)
                .commit();

        String mode = sys ? "系统原生识屏" : "模块内置识屏";
        Toast.makeText(this, "已保存：" + String.format(java.util.Locale.US, "%.1f", sec)
                + " 秒 / " + mode, Toast.LENGTH_SHORT).show();
        finish();
    }

    // ---------- UI 构件 ----------

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable gd = new GradientDrawable();
        gd.setCornerRadius(dp(20));
        gd.setColor(CARD);
        c.setBackground(gd);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = dp(16);
        c.setLayoutParams(p);
        return c;
    }

    private LinearLayout row(int iconRes, String title, String sub,
                             View accessory, boolean arrow, View.OnClickListener click) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(dp(14), dp(13), dp(14), dp(13));

        ImageView iv = new ImageView(this);
        iv.setImageResource(iconRes);
        iv.setColorFilter(ACCENT, PorterDuff.Mode.SRC_IN);
        GradientDrawable ig = new GradientDrawable();
        ig.setShape(GradientDrawable.OVAL);
        ig.setColor(ICONBG);
        iv.setBackground(ig);
        iv.setPadding(dp(8), dp(8), dp(8), dp(8));
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(dp(40), dp(40));
        ip.rightMargin = dp(14);
        iv.setLayoutParams(ip);
        r.addView(iv);

        LinearLayout txt = new LinearLayout(this);
        txt.setOrientation(LinearLayout.VERTICAL);
        TextView t = new TextView(this);
        t.setText(title);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        t.setTextColor(TEXT);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        txt.addView(t);
        if (sub != null && sub.length() > 0) {
            TextView st = new TextView(this);
            st.setText(sub);
            st.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            st.setTextColor(SUB);
            st.setLineSpacing(2f, 1f);
            LinearLayout.LayoutParams stp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            stp.topMargin = dp(3);
            st.setLayoutParams(stp);
            txt.addView(st);
        }
        r.addView(txt, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (accessory != null) {
            LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            ap.leftMargin = dp(8);
            accessory.setLayoutParams(ap);
            r.addView(accessory);
        }
        if (arrow) {
            ImageView ar = new ImageView(this);
            ar.setImageResource(R.drawable.ic_chevron);
            ar.setColorFilter(SUB, PorterDuff.Mode.SRC_IN);
            LinearLayout.LayoutParams arp = new LinearLayout.LayoutParams(dp(20), dp(20));
            arp.leftMargin = dp(4);
            ar.setLayoutParams(arp);
            r.addView(ar);
        }
        if (click != null) {
            r.setOnClickListener(click);
            r.setBackground(selectableBg());
        }
        return r;
    }

    private TextView dot(boolean on) {
        TextView tv = new TextView(this);
        tv.setText(on ? "●" : "○");
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        tv.setTextColor(ACCENT);
        tv.setGravity(Gravity.CENTER);
        return tv;
    }

    private View divider() {
        View v = new View(this);
        v.setBackgroundColor(DIVIDER);
        LinearLayout.LayoutParams vp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 1);
        vp.leftMargin = dp(14);
        vp.rightMargin = dp(14);
        v.setLayoutParams(vp);
        return v;
    }

    private GradientDrawable selectableBg() {
        GradientDrawable gd = new GradientDrawable();
        gd.setCornerRadius(dp(12));
        gd.setColor(Color.TRANSPARENT);
        return gd;
    }

    private class LinearStatusBlock extends LinearLayout {
        LinearStatusBlock() {
            super(SettingsActivity.this);
            setOrientation(LinearLayout.VERTICAL);
        }
    }

    private int dp(float v) {
        return Math.round(v * d);
    }
}
