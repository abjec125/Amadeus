package dev.local.sunwindowdemo.features.drawer;

import java.io.BufferedReader;
import java.io.FileReader;

/** 从 /data/local/tmp/drawer.conf 热读配置（iOS 式全铺桌面）。 */
final class DrawerConfig {
    static final String CONF = "/data/local/tmp/drawer.conf";

    int columns = 4;          // 每行图标数
    int rows = 5;             // 每列图标数（每页 = columns * rows）
    boolean enabled = true;   // 总开关

    static DrawerConfig read() {
        DrawerConfig c = new DrawerConfig();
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
                    switch (k) {
                        case "columns": c.columns = Integer.parseInt(v); break;
                        case "rows": c.rows = Integer.parseInt(v); break;
                        case "enabled": c.enabled = Boolean.parseBoolean(v); break;
                        default: break; // 兼容旧 conf 里的 mode/showPageDots 等键，直接忽略
                    }
                } catch (Throwable ignored) {}
            }
            r.close();
        } catch (Throwable ignored) {}
        if (c.columns < 2) c.columns = 4;
        if (c.rows < 2) c.rows = 5;
        return c;
    }
}
