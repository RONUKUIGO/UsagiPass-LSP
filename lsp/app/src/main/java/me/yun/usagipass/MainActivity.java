package me.yun.usagipass;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.IOException;
import java.io.OutputStream;

import io.github.libxposed.service.XposedService;

/**
 * 模块设置页（Material 3）。
 * 只在 LSPosed 模块入口里打开，桌面不显示图标。
 * 内容：诊断日志开关与手动导出。
 */
public class MainActivity extends Activity {

    private static final int SAVE_LOG = 17;
    private final Runnable onServiceChange = this::refresh;
    private Md3Switch diagnostics;
    private TextView status;
    private TextView export;
    private byte[] pending;
    private int revision;

    private SharedPreferences sp;
    private Md3 md3;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        md3 = new Md3(this);
        // 状态栏跟随 MD3 surface 角色
        getWindow().setStatusBarColor(md3.surface);
        getWindow().setNavigationBarColor(md3.surface);
        int flags = md3.isDark() ? 0 : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        getWindow().getDecorView().setSystemUiVisibility(flags);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setFitsSystemWindows(true);
        scroll.setBackgroundColor(md3.surface);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = Md3.dpi(this, 16);
        root.setPadding(pad, Md3.dpi(this, 24), pad, Md3.dpi(this, 32));

        // ---- 头部：title-large ----
        TextView title = text(BuildConfig.DEBUG ? "UsagiPass · Debug" : "UsagiPass", "title-large", md3.onSurface);
        root.addView(title);

        TextView sub = text("LSP 模块 · v" + BuildConfig.VERSION_NAME + " · 作用域 com.tencent.mm",
                "body-medium", md3.onSurfaceVariant);
        sub.setPadding(0, Md3.dpi(this, 4), 0, 0);
        root.addView(sub);
        if (BuildConfig.DEBUG) {
            TextView warning = text(getString(R.string.debug_scope_notice), "body-medium", md3.error);
            warning.setPadding(0, Md3.dpi(this, 12), 0, 0);
            root.addView(warning);
        }

        // ---- 通用 ----
        root.addView(sectionHeader("通用"));
        LinearLayout card = card();
        card.addView(switchRow("诊断日志"));
        root.addView(card);

        // ---- 诊断 ----
        root.addView(sectionHeader("诊断"));
        LinearLayout infoCard = card();
        infoCard.addView(infoRow("日志文件", "微信外部缓存中的 " + DiagnosticEvent.FILE));
        infoCard.addView(divider());
        infoCard.addView(infoRow("保存位置", "导出时通过系统文件选择器指定"));
        root.addView(infoCard);

        // MD3 Filled Button（自绘，避开系统 Button 的 backgroundTint 干扰）
        export = new TextView(this);
        export.setText("导出诊断日志");
        md3.applyType(export, "label-large");
        export.setTextColor(md3.onPrimary);
        export.setGravity(Gravity.CENTER);
        export.setBackground(Md3.filledButton(this, md3.primary));
        export.setPadding(Md3.dpi(this, 24), 0, Md3.dpi(this, 24), 0);
        export.setClickable(true);
        export.setFocusable(true);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, Md3.dpi(this, 48));
        blp.topMargin = Md3.dpi(this, 16);
        export.setLayoutParams(blp);
        export.setOnClickListener(v -> exportLog());
        root.addView(export);

        TextView foot = text("导出需要 root 读取微信缓存。只导出新版事件记录，不读取旧版日志。",
                "body-small", md3.onSurfaceVariant);
        foot.setPadding(0, Md3.dpi(this, 24), 0, 0);
        root.addView(foot);

        scroll.addView(root);
        setContentView(scroll);
    }

    // ------------------------------------------------------------------ 组件

    private TextView sectionHeader(String s) {
        TextView v = text(s, "title-small", md3.onSurfaceVariant);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Md3.dpi(this, 24);
        lp.bottomMargin = Md3.dpi(this, 8);
        v.setLayoutParams(lp);
        return v;
    }

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(Md3.rounded(this, md3.surfaceContainer, 12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Md3.dpi(this, 4);
        c.setLayoutParams(lp);
        return c;
    }

    /** 两行列表项 + 尾部 Switch（M3 list item，最小高度 72dp） */
    private View switchRow(String title) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(Md3.dpi(this, 72));
        int p = Md3.dpi(this, 16);
        row.setPadding(p, Md3.dpi(this, 12), p, Md3.dpi(this, 12));

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setLayoutParams(new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        texts.addView(text(title, "body-large", md3.onSurface));
        status = text("正在连接框架…", "body-medium", md3.onSurfaceVariant);
        status.setPadding(0, Md3.dpi(this, 2), 0, 0);
        texts.addView(status);
        row.addView(texts);

        diagnostics = new Md3Switch(this);
        diagnostics.setContentDescription(title);
        diagnostics.setEnabled(false);
        diagnostics.setOnCheckedChangeListener((v, checked) -> update(checked));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                Md3.dpi(this, 52), Md3.dpi(this, 48));
        slp.leftMargin = Md3.dpi(this, 16);
        diagnostics.setLayoutParams(slp);
        row.addView(diagnostics);
        return row;
    }

    /** 单行信息项（label + 值） */
    private View infoRow(String label, String value) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = Md3.dpi(this, 16);
        box.setPadding(p, Md3.dpi(this, 12), p, Md3.dpi(this, 12));
        box.setMinimumHeight(Md3.dpi(this, 56));
        box.addView(text(label, "body-large", md3.onSurface));
        TextView v = text(value, "body-medium", md3.onSurfaceVariant);
        v.setPadding(0, Md3.dpi(this, 2), 0, 0);
        box.addView(v);
        return box;
    }

    private View divider() {
        View d = new View(this);
        d.setBackgroundColor(md3.outlineVariant);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, Md3.dpi(this, 0.5f)));
        lp.leftMargin = Md3.dpi(this, 16);
        d.setLayoutParams(lp);
        return d;
    }

    private TextView text(String s, String role, int color) {
        TextView v = new TextView(this);
        v.setText(s);
        md3.applyType(v, role);
        v.setTextColor(color);
        return v;
    }

    @Override protected void onStart() {
        super.onStart();
        ((SettingsApp) getApplication()).observe(onServiceChange);
    }

    @Override protected void onStop() {
        ((SettingsApp) getApplication()).unobserve(onServiceChange);
        revision++;
        super.onStop();
    }

    private void refresh() {
        int request = ++revision;
        XposedService service = ((SettingsApp) getApplication()).service();
        diagnostics.setEnabled(false);
        diagnostics.setChecked(false);
        sp = null;
        status.setText(R.string.diagnostics_unavailable);
        if (service == null) return;
        SettingsApp.PREFERENCES.execute(() -> {
            try {
                SharedPreferences prefs = service.getRemotePreferences(DiagnosticEvent.GROUP);
                boolean value = prefs.getBoolean(DiagnosticEvent.ENABLED, false);
                runOnUiThread(() -> {
                    if (request != revision) return;
                    sp = prefs;
                    diagnostics.setChecked(value);
                    diagnostics.setEnabled(true);
                    status.setText(R.string.diagnostics_summary);
                });
            } catch (RuntimeException e) {
                runOnUiThread(() -> {
                    if (request == revision) status.setText(R.string.diagnostics_read_failed);
                });
            }
        });
    }

    private void update(boolean value) {
        SharedPreferences prefs = sp;
        int request = ++revision;
        diagnostics.setEnabled(false);
        SettingsApp.PREFERENCES.execute(() -> {
            boolean success;
            try {
                success = prefs.edit().putBoolean(DiagnosticEvent.ENABLED, value).commit();
            } catch (RuntimeException e) {
                success = false;
            }
            boolean saved = success;
            runOnUiThread(() -> {
                if (request != revision) return;
                if (!saved) {
                    diagnostics.setChecked(!value);
                    status.setText(R.string.diagnostics_write_failed);
                    return;
                }
                diagnostics.setEnabled(true);
            });
        });
    }

    private void exportLog() {
        export.setEnabled(false);
        new Thread(() -> {
            try {
                byte[] data = DiagnosticExport.readEvents();
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    pending = data;
                    try {
                        startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT)
                                .addCategory(Intent.CATEGORY_OPENABLE).setType("text/plain")
                                .putExtra(Intent.EXTRA_TITLE, DiagnosticEvent.FILE), SAVE_LOG);
                    } catch (RuntimeException error) {
                        finishExport("无法打开系统文件选择器");
                    }
                });
            } catch (Exception e) {
                runOnUiThread(() -> finishExport("未读取到有效日志，请检查诊断开关和 root 授权"));
            }
        }, "UsagiExport").start();
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != SAVE_LOG) return;
        if (result != RESULT_OK) {
            finishExport(null);
            return;
        }
        byte[] bytes = pending;
        pending = null;
        if (bytes == null || data == null || data.getData() == null
                || !"content".equals(data.getData().getScheme())) {
            finishExport("导出已中断，请重试");
            return;
        }
        new Thread(() -> {
            try (OutputStream stream = getContentResolver().openOutputStream(data.getData(), "wt")) {
                if (stream == null) throw new IOException();
                stream.write(bytes);
            } catch (IOException | RuntimeException error) {
                runOnUiThread(() -> finishExport("文件写入失败"));
                return;
            }
            runOnUiThread(() -> finishExport("诊断日志已导出"));
        }, "UsagiExportWrite").start();
    }

    private void finishExport(String message) {
        pending = null;
        if (isFinishing() || isDestroyed()) return;
        export.setEnabled(true);
        if (message != null) Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }
}
