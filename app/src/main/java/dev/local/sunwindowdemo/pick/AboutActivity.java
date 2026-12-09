package dev.local.sunwindowdemo.pick;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.TextView;

/** 关于页面：内容待补充。 */
public class AboutActivity extends Activity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        super.onCreate(savedInstanceState);

        float d = getResources().getDisplayMetrics().density;
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.rgb(255, 255, 255));
        root.setPadding(Math.round(22 * d), Math.round(28 * d),
                Math.round(22 * d), Math.round(24 * d));
        setContentView(root);

        TextView title = new TextView(this);
        title.setText("关于 Amadeus");
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 34);
        title.setTextColor(Color.rgb(32, 36, 38));
        title.setTypeface(Typeface.DEFAULT);
        root.addView(title);
    }
}
