package me.yun.usagipass;

import android.content.Context;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.channels.FileLock;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** 诊断只写应用缓存。多进程共用同一个文件，队列满时丢弃，不阻塞宿主。 */
final class LogSink {
    private static final ThreadPoolExecutor WRITER = new ThreadPoolExecutor(
            0, 1, 10, TimeUnit.SECONDS, new ArrayBlockingQueue<>(64),
            task -> new Thread(task, "UsagiDiagnostics"),
            new ThreadPoolExecutor.DiscardPolicy());

    private LogSink() {}

    static void record(Context app, DiagnosticEvent event) {
        if (app == null) return;
        long now = System.currentTimeMillis();
        WRITER.execute(() -> {
            try {
                File dir = app.getExternalCacheDir();
                if (dir == null) return;
                append(new File(dir, DiagnosticEvent.FILE), event.line(now));
            } catch (IOException | RuntimeException ignored) {
                // 缓存不可用时放弃该条，禁止回退到公共目录。
            }
        });
    }

    private static void append(File file, String line) throws IOException {
        byte[] bytes = line.getBytes(StandardCharsets.US_ASCII);
        try (RandomAccessFile out = new RandomAccessFile(file, "rw");
             FileLock lock = out.getChannel().tryLock()) {
            if (lock == null) return;
            if (out.length() + bytes.length > DiagnosticEvent.MAX_BYTES) out.setLength(0);
            out.seek(out.length());
            out.write(bytes);
        }
    }
}
