package me.yun.usagipass;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

/** 仅由用户点击导出触发。su 只能读固定路径，写入由系统文档选择器授权。 */
final class DiagnosticExport {
    private DiagnosticExport() {}

    static byte[] readEvents() throws Exception {
        String path = "/storage/emulated/0/Android/data/com.tencent.mm/cache/" + DiagnosticEvent.FILE;
        Process reader = new ProcessBuilder("su", "-c", "cat " + path)
                .redirectErrorStream(true).start();
        FutureTask<byte[]> task = new FutureTask<>(() -> {
            try (InputStream in = reader.getInputStream()) {
                return validated(in, reader);
            }
        });
        Thread worker = new Thread(task, "UsagiExportRead");
        worker.setDaemon(true);
        worker.start();
        try {
            return task.get(20, TimeUnit.SECONDS);
        } finally {
            reader.destroyForcibly();
            task.cancel(true);
        }
    }

    private static byte[] validated(InputStream in, Process reader) throws Exception {
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        byte[] buffer = new byte[4096];
        int count;
        while ((count = in.read(buffer)) != -1) {
            if (data.size() + count > DiagnosticEvent.MAX_BYTES) throw new IOException();
            data.write(buffer, 0, count);
        }
        return check(data.toByteArray(), reader.waitFor());
    }

    static byte[] check(byte[] bytes, int exitCode) throws IOException {
        if (exitCode != 0 || bytes.length == 0 || bytes.length > DiagnosticEvent.MAX_BYTES
                || bytes[bytes.length - 1] != '\n') throw new IOException();
        // 逐行检查，避免由大量短行造成整份文件的字符串数组分配。
        int start = 0;
        for (int i = 0; i < bytes.length; i++) {
            if (bytes[i] != '\n') continue;
            if (i - start > 22 || !DiagnosticEvent.valid(
                    new String(bytes, start, i - start, StandardCharsets.US_ASCII))) {
                throw new IOException();
            }
            start = i + 1;
        }
        return bytes;
    }
}
