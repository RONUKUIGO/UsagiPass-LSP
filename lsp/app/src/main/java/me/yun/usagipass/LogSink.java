package me.yun.usagipass;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.SystemClock;
import android.provider.MediaStore;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/**
 * 日志落盘：写微信自己的外部缓存目录，同时尽力镜像到「下载/UsagiPassLSP/」，
 * 这样排障时不需要 root 也能直接拿到日志（MediaStore 创建的文件属于微信，其他应用可读）。
 */
final class LogSink {

    private static final Object LOCK = new Object();
    private static final StringBuilder BUF = new StringBuilder();
    private static Uri mirrorUri;
    private static long lastFlush;
    private static long lastFailNote;
    private static String mirrorName;
    private static String procName = "app";

    static void setProcessName(String name) {
        if (name == null || name.isEmpty()) return;
        String p = name;
        int i = p.indexOf(':');
        if (i >= 0) p = p.substring(i + 1);
        p = p.replace('.', '_').replace('/', '_');
        if (p.length() > 24) p = p.substring(0, 24);
        procName = p.isEmpty() ? "app" : p;
    }

    private LogSink() {
    }

    static void line(Context ctx, String text) {
        if (ctx == null) text = text;   // no-op，保持参数可空
        String entry = System.currentTimeMillis() + " " + text + "\n";

        // 1) 微信外部缓存（老路径，root / adb 可读）
        try {
            if (ctx != null) {
                File dir = ctx.getExternalCacheDir();
                if (dir != null) {
                    File f = new File(dir, "usagipass.log");
                    if (f.length() > 2 * 1024 * 1024) {
                        //noinspection ResultOfMethodCallIgnored
                        f.delete();
                    }
                    try (FileOutputStream fos = new FileOutputStream(f, true)) {
                        fos.write(entry.getBytes(StandardCharsets.UTF_8));
                    }
                }
            }
        } catch (Throwable ignored) {
        }

        // 2) 下载目录镜像（MediaStore，API 29+，失败就算了）
        synchronized (LOCK) {
            BUF.append(entry);
        }
        flush(ctx, false);
    }

    static void flush(Context ctx, boolean force) {
        if (ctx == null || Build.VERSION.SDK_INT < 29) return;
        String data;
        synchronized (LOCK) {
            if (BUF.length() == 0) return;
            long now = SystemClock.elapsedRealtime();
            if (!force && now - lastFlush < 2000) return;
            lastFlush = now;
            data = BUF.toString();
            BUF.setLength(0);
        }
        try {
            ContentResolver cr = ctx.getContentResolver();
            if (mirrorUri == null) {
                if (mirrorName == null) {
                    String proc = processSuffix();
                    mirrorName = "usagipass-" + proc + ".log";
                }
                ContentValues v = new ContentValues();
                v.put(MediaStore.MediaColumns.DISPLAY_NAME, mirrorName);
                v.put(MediaStore.MediaColumns.MIME_TYPE, "text/plain");
                v.put(MediaStore.MediaColumns.RELATIVE_PATH,
                        Environment.DIRECTORY_DOWNLOADS + "/UsagiPassLSP");
                v.put(MediaStore.MediaColumns.IS_PENDING, 1);
                mirrorUri = cr.insert(
                        MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), v);
                if (mirrorUri != null) {
                    ContentValues done = new ContentValues();
                    done.put(MediaStore.MediaColumns.IS_PENDING, 0);
                    cr.update(mirrorUri, done, null, null);
                }
            }
            if (mirrorUri == null) {
                android.util.Log.w("UsagiPass", "mirror insert returned null (被存储隔离/权限挡住?)");
                return;
            }
            try (OutputStream os = cr.openOutputStream(mirrorUri, "wa")) {
                if (os != null) os.write(data.getBytes(StandardCharsets.UTF_8));
            }
        } catch (Throwable t) {
            mirrorUri = null;   // 下次重试创建
            noteFail(t);
        }
    }

    /** 镜像失败时，把原因写进内部日志（每 60s 最多一条），便于定位 */
    private static void noteFail(Throwable t) {
        long now = System.currentTimeMillis();
        if (now - lastFailNote < 60000) return;
        lastFailNote = now;
        try {
            String dir = System.getProperty("java.io.tmpdir");
            android.util.Log.w("UsagiPass", "mirror fail: " + t);
        } catch (Throwable ignored) {
        }
    }

    private static String processSuffix() {
        return procName;
    }
}
