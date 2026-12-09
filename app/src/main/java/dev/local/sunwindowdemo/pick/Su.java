package dev.local.sunwindowdemo.pick;

/**
 * Root command helper. Using the bare name "su" with Runtime.exec fails inside
 * an app process (PATH is not inherited, error=2 No such file or directory).
 * Use the absolute path instead; fall back to other known locations.
 */
final class Su {
    private static final String[] PATHS = {
        "/system/bin/su", "/system/xbin/su", "/data/adb/ksu/bin/su", "/data/adb/magisk/su"
    };
    private static String path = "/system/bin/su";

    private Su() {}

    static Process exec(String shellCommand) {
        Throwable last = null;
        for (String p : PATHS) {
            try {
                return Runtime.getRuntime().exec(new String[]{p, "-c", shellCommand});
            } catch (Throwable t) { last = t; }
        }
        throw new RuntimeException("no su binary", last);
    }

    /** Root check via absolute su path. */
    static boolean available() {
        try {
            Process p = exec("id");
            java.io.BufferedReader r = new java.io.BufferedReader(
                    new java.io.InputStreamReader(p.getInputStream()));
            String line = r.readLine();
            r.close(); p.waitFor();
            return line != null && line.contains("uid=0");
        } catch (Throwable t) { return false; }
    }
}
