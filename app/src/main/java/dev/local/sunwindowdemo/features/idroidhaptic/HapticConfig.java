package dev.local.sunwindowdemo.features.idroidhaptic;

import java.io.BufferedReader;
import java.io.FileReader;

/** /data/local/tmp/idroid_haptic.conf 实时读取，便于不重启地调参。 */
final class HapticConfig {
    static final String CONF = "/data/local/tmp/idroid_haptic.conf";

    boolean enabled = false;   // 默认关：先由用户确认效果再开
    float gain = 1.0f;         // 强度增益
    boolean log = true;        // 是否打详细日志

    void reload() {
        boolean en = false, lg = true;
        float gn = 1.0f;
        try {
            BufferedReader r = new BufferedReader(new FileReader(CONF));
            String line;
            while ((line = r.readLine()) != null) {
                line = line.trim();
                if (line.isEmpty() || line.startsWith("#")) continue;
                int eq = line.indexOf('=');
                if (eq < 0) continue;
                String k = line.substring(0, eq).trim();
                String v = line.substring(eq + 1).trim();
                try {
                    if (k.equals("enabled")) en = Boolean.parseBoolean(v);
                    else if (k.equals("gain")) gn = Float.parseFloat(v);
                    else if (k.equals("log")) lg = Boolean.parseBoolean(v);
                } catch (Throwable ignored) {}
            }
            r.close();
        } catch (Throwable e) { /* 无配置 = 默认关闭 */ }
        enabled = en;
        gain = Math.max(0.2f, Math.min(2.0f, gn));
        log = lg;
    }
}
