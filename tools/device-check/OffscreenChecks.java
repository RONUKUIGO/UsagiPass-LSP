package me.yun.usagipass;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;

import android.webkit.WebView;
import android.webkit.WebViewClient;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/** Installed only as the .debug.test instrumentation. Never launches an activity. */
public final class OffscreenChecks extends Instrumentation {
    private final Bundle results = new Bundle();
    private int failed;

    @Override public void onCreate(Bundle arguments) {
        super.onCreate(arguments);
        start();
    }

    @Override public void onStart() {
        waitForIdleSync();
        Context ctx = getTargetContext().getApplicationContext();
        if (ctx == null || !"me.yun.usagipass.debug".equals(ctx.getPackageName())
                || !BuildConfig.DEBUG || BuildConfig.VERSION_CODE != 18) {
            results.putString("guard", "WRONG_TARGET");
            finish(Activity.RESULT_CANCELED, results);
            return;
        }
        check("switch_light", () -> main(() -> render(ctx, Configuration.UI_MODE_NIGHT_NO)));
        check("switch_dark", () -> main(() -> render(ctx, Configuration.UI_MODE_NIGHT_YES)));
        check("events_file", () -> eventFile(ctx));
        check("export_invalid", this::invalidEvents);
        check("remote_probe", () -> preferences((SettingsApp) ctx));
        check("webview_isolated", this::webViewGestures);
        results.putInt("failures", failed);
        finish(failed == 0 ? Activity.RESULT_OK : Activity.RESULT_CANCELED, results);
    }

    private void check(String name, Callable<String> test) {
        try {
            results.putString(name, "OK " + test.call());
        } catch (Throwable failure) {
            failed++;
            Throwable cause = failure.getCause() == null ? failure : failure.getCause();
            String reason = cause instanceof AssertionError ? cause.getMessage() : cause.getClass().getSimpleName();
            results.putString(name, "FAILED " + reason);
        }
    }

    private <T> T main(Callable<T> block) throws Exception {
        FutureTask<T> task = new FutureTask<>(block);
        runOnMainSync(task);
        return task.get(5, TimeUnit.SECONDS);
    }

    private static void require(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private String render(Context app, int mode) {
        Configuration config = new Configuration(app.getResources().getConfiguration());
        config.uiMode = (config.uiMode & ~Configuration.UI_MODE_NIGHT_MASK) | mode;
        Context ctx = app.createConfigurationContext(config);
        Md3Switch sw = new Md3Switch(ctx);
        int w = Md3.dpi(ctx, 52), h = Md3.dpi(ctx, 48);
        sw.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        sw.layout(0, 0, w, h);
        Bitmap image = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(image);
        try {
            sw.draw(canvas);
            int outline = new Md3(ctx).outline;
            // The outline was previously clipped to ~1dp on each side.
            int left = border(image, 0, 1, outline);
            int right = border(image, w - 1, -1, outline);
            int minimum = Math.max(1, (int) Math.floor(Md3.dp(ctx, 2) - 1));
            require(left >= minimum && right >= minimum, "short outline");
            require(Math.abs(left - right) <= 1, "asymmetric outline");
            require(Color.alpha(image.getPixel(0, 0)) == 0, "unexpected corner fill");
            AtomicInteger changes = new AtomicInteger();
            sw.setOnCheckedChangeListener((v, checked) -> changes.incrementAndGet());
            sw.setEnabled(false);
            require(!sw.performClick() && !sw.isChecked(), "disabled toggle");
            sw.setEnabled(true);
            sw.performClick();
            require(sw.isChecked() && changes.get() == 1, "toggle on");
            sw.setChecked(true, false);
            image.eraseColor(Color.TRANSPARENT);
            sw.draw(canvas);
            require(image.getPixel(w / 4, h / 2) == new Md3(ctx).primary, "on fill");
            AccessibilityNodeInfo node = sw.createAccessibilityNodeInfo();
            require(node.isCheckable() && node.isChecked(), "accessibility");
            sw.performClick();
            sw.setChecked(false, false);
            require(!sw.isChecked() && changes.get() == 2, "toggle off");
            return w + "x" + h + " outline=" + left + "/" + right;
        } finally {
            image.recycle();
        }
    }

    private int border(Bitmap bitmap, int x, int delta, int color) {
        int pixels = 0;
        for (int i = 0; i < bitmap.getWidth() / 4; i++, x += delta) {
            int p = bitmap.getPixel(x, bitmap.getHeight() / 2);
            if (Color.alpha(p) > 128 && Math.abs(Color.red(p) - Color.red(color)) < 15
                    && Math.abs(Color.green(p) - Color.green(color)) < 15
                    && Math.abs(Color.blue(p) - Color.blue(color)) < 15) pixels++;
            else if (pixels > 0) break;
        }
        return pixels;
    }

    private String eventFile(Context ctx) throws IOException {
        File dir = Files.createTempDirectory(ctx.getCacheDir().toPath(), "usagi-test-").toFile();
        File log = new File(dir, DiagnosticEvent.FILE);
        try {
            require("usagipass-debug-events-v2.log".equals(log.getName()), "wrong filename");
            Context isolated = new ContextWrapper(ctx) {
                @Override public File getExternalCacheDir() { return dir; }
            };
            for (DiagnosticEvent event : DiagnosticEvent.values()) LogSink.record(isolated, event);
            long end = SystemClock.elapsedRealtime() + 5000;
            while (SystemClock.elapsedRealtime() < end) {
                SystemClock.sleep(50);
                if (!log.isFile()) continue;
                byte[] data = Files.readAllBytes(log.toPath());
                String[] lines = new String(data, StandardCharsets.US_ASCII).split("\n");
                if (data.length == 0 || lines.length != DiagnosticEvent.values().length || data[data.length - 1] != '\n') continue;
                require(Arrays.equals(data, DiagnosticExport.check(data, 0)), "changed bytes");
                for (DiagnosticEvent e : DiagnosticEvent.values()) {
                    require(lines[e.ordinal()].endsWith(" " + e.name()), "wrong order");
                }
                return lines.length + " synthetic records";
            }
            throw new AssertionError("writer timeout");
        } finally {
            Files.deleteIfExists(log.toPath());
            Files.deleteIfExists(dir.toPath());
        }
    }

    private String invalidEvents() {
        rejects(new byte[0], 0);
        rejects("1790000000000 READY".getBytes(StandardCharsets.US_ASCII), 0);
        rejects("1790000000000 EXTRA test\n".getBytes(StandardCharsets.US_ASCII), 0);
        rejects("1790000000000 SKIP\n".getBytes(StandardCharsets.US_ASCII), 1);
        rejects(new byte[DiagnosticEvent.MAX_BYTES + 1], 0);
        return "5 rejected";
    }

    private void rejects(byte[] bytes, int status) {
        try {
            DiagnosticExport.check(bytes, status);
            throw new AssertionError("bad input accepted");
        } catch (IOException expected) {
            // Invalid input must fail before the save dialog.
        }
    }

    private String preferences(SettingsApp app) throws Exception {
        for (int i = 0; i < 40 && main(app::service) == null; i++) SystemClock.sleep(100);
        var service = main(app::service);
        require(service != null, "framework service unavailable");
        SharedPreferences prefs = service.getRemotePreferences(DiagnosticEvent.GROUP);
        String key = "test_only_" + SystemClock.elapsedRealtimeNanos();
        require(!prefs.contains(key), "test key collision");
        try {
            require(prefs.edit().putBoolean(key, true).commit() && prefs.getBoolean(key, false),
                    "probe set");
            require(prefs.edit().putBoolean(key, false).commit() && !prefs.getBoolean(key, true),
                    "probe clear");
        } finally {
            require(prefs.edit().remove(key).commit() && !prefs.contains(key), "probe cleanup");
        }
        return "temporary key set, cleared and removed";
    }

    /** Run the repository's mocked DOM/clipboard tests in a real, detached system WebView. */
    private String webViewGestures() throws Exception {
        StringBuilder checks = new StringBuilder();
        try (BufferedReader in = new BufferedReader(new InputStreamReader(
                getContext().getAssets().open("gestures.txt"), StandardCharsets.UTF_8))) {
            for (String line; (line = in.readLine()) != null;) checks.append(line).append('\n');
        }
        var field = QrCopy.class.getDeclaredField("QR_JS");
        field.setAccessible(true);
        String source = "String QR_JS = \"\"\"" + field.get(null) + "\"\"\"";
        String run = "window.testResult = 'waiting'; (async function(source,console){\n" + checks
                + "\n})(" + JSONObject.quote(source) + ",{log:s=>window.testResult=s})"
                + ".catch(()=>window.testResult='failed');";
        java.util.concurrent.CountDownLatch ready = new java.util.concurrent.CountDownLatch(1);
        WebView view = main(() -> {
            WebView v = new WebView(getTargetContext().getApplicationContext());
            v.getSettings().setBlockNetworkLoads(true);
            v.getSettings().setAllowFileAccess(false);
            v.getSettings().setAllowContentAccess(false);
            v.getSettings().setJavaScriptEnabled(true);
            v.setWebViewClient(new WebViewClient() {
                @Override public void onPageFinished(WebView v, String url) {
                    ready.countDown();
                }
            });
            v.loadData("<html><body></body></html>", "text/html", "UTF-8");
            return v;
        });
        try {
            require(ready.await(8, TimeUnit.SECONDS), "blank WebView timeout");
            main(() -> { view.evaluateJavascript(run, null); return true; });
            for (int i = 0; i < 30; i++) {
                SystemClock.sleep(100);
                var reply = new java.util.concurrent.ArrayBlockingQueue<String>(1);
                main(() -> {
                    view.evaluateJavascript("window.testResult", s -> reply.offer(String.valueOf(s)));
                    return true;
                });
                String value = reply.poll(1, TimeUnit.SECONDS);
                if ("\"25 gesture checks passed\"".equals(value)) return "25 mock checks";
                require("\"waiting\"".equals(value), "gesture tests not completed");
            }
            throw new AssertionError("gesture timeout");
        } finally {
            main(() -> { view.destroy(); return true; });
        }
    }
}
