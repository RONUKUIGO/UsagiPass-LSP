package me.yun.usagipass;

/** 只允许固定事件进入诊断文件，不接受 URL、Intent 参数或异常正文。 */
enum DiagnosticEvent {
    READY, REWRITE, SKIP, FAILED;

    static final String GROUP = "usagipass";
    static final String ENABLED = "diagnostics_v2";
    static final String FILE = BuildConfig.DEBUG
            ? "usagipass-debug-events-v2.log" : "usagipass-events-v2.log";
    static final int MAX_BYTES = 256 * 1024;

    String line(long timestamp) {
        return timestamp + " " + name() + "\n";
    }

    static boolean valid(String line) {
        if (line == null || line.length() < 15 || line.length() > 22 || line.charAt(13) != ' ') {
            return false;
        }
        for (int i = 0; i < 13; i++) {
            char c = line.charAt(i);
            if (c < '0' || c > '9') return false;
        }
        String name = line.substring(14);
        for (DiagnosticEvent event : values()) {
            if (event.name().equals(name)) return true;
        }
        return false;
    }
}
