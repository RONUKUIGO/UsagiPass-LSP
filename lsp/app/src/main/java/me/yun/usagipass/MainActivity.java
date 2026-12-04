package me.yun.usagipass;

import android.app.Activity;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/**
 * 模块设置页（Material 3）。
 * 只在 LSPosed 模块入口里打开，桌面不显示图标。
 * 内容：详细日志开关 + 日志导出；数值全部取自 knowledge/material3-docs 的 md.sys.* token。
 */
public class MainActivity extends Activity {

    static final String PREF_NAME = "usagipass";

    private SharedPreferences sp;
    private Md3 md3;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        sp = getSharedPreferences(PREF_NAME, MODE_PRIVATE);
        md3 = new Md3(this);
        // 状态栏跟随 MD3 surface 角色
        getWindow().setStatusBarColor(md3.surface);
        getWindow().setNavigationBarColor(md3.surface);
        int flags = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
        if (!md3.isDark()) flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        getWindow().getDecorView().setSystemUiVisibility(flags);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(md3.surface);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = Md3.dpi(this, 16);
        root.setPadding(pad, Md3.dpi(this, 24), pad, Md3.dpi(this, 32));

        // ---- 头部：title-large ----
        TextView title = text("UsagiPass", "title-large", md3.onSurface);
        root.addView(title);

        TextView sub = text("LSP 模块 · v" + ModuleMain.VERSION + " · 作用域 com.tencent.mm",
                "body-medium", md3.onSurfaceVariant);
        sub.setPadding(0, Md3.dpi(this, 4), 0, 0);
        root.addView(sub);

        // ---- 通用 ----
        root.addView(sectionHeader("通用"));
        LinearLayout card = card();
        card.addView(switchRow("详细日志", "记录所有经过的 URL，仅排障时打开", "verbose"));
        root.addView(card);

        // ---- 诊断 ----
        root.addView(sectionHeader("诊断"));
        LinearLayout infoCard = card();
        infoCard.addView(infoRow("日志文件", "Android/data/com.tencent.mm/cache/usagipass.log"));
        infoCard.addView(divider());
        infoCard.addView(infoRow("导出目录", "下载/UsagiPassLSP/"));
        root.addView(infoCard);

        // MD3 Filled Button（自绘，避开系统 Button 的 backgroundTint 干扰）
        TextView export = new TextView(this);
        export.setText("导出日志到下载目录");
        md3.applyType(export, "label-large");
        export.setTextColor(md3.onPrimary);
        export.setGravity(Gravity.CENTER);
        export.setBackground(Md3.filledButton(this, md3.primary));
        export.setPadding(Md3.dpi(this, 24), 0, Md3.dpi(this, 24), 0);
        export.setClickable(true);
        export.setFocusable(true);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, Md3.dpi(this, 40));
        blp.topMargin = Md3.dpi(this, 16);
        export.setLayoutParams(blp);
        export.setOnClickListener(v -> exportLog());
        root.addView(export);

        TextView foot = text("设置页从 LSPosed 模块列表打开；改动即时生效，无需重启微信。",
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
    private View switchRow(String title, String supporting, String key) {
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
        TextView s = text(supporting, "body-medium", md3.onSurfaceVariant);
        s.setPadding(0, Md3.dpi(this, 2), 0, 0);
        texts.addView(s);
        row.addView(texts);

        Md3Switch sw = new Md3Switch(this);
        sw.setChecked(sp.getBoolean(key, false), false);
        sw.setOnCheckedChangeListener((v, checked) -> sp.edit().putBoolean(key, checked).apply());
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                Md3.dpi(this, 52), Md3.dpi(this, 48));
        slp.leftMargin = Md3.dpi(this, 16);
        sw.setLayoutParams(slp);
        row.addView(sw);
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

    // ------------------------------------------------------------------ 导出

    /** 把微信里的日志复制到 下载/UsagiPassLSP/（走 root，兼容厂商存储隔离） */
    private void exportLog() {
        new Thread(() -> {
            String msg;
            try {
                String cmd = "mkdir -p /storage/emulated/0/Download/UsagiPassLSP; "
                        + "cp -f /storage/emulated/0/Android/data/com.tencent.mm/cache/usagipass.log "
                        + "/storage/emulated/0/Download/UsagiPassLSP/usagipass.log; "
                        + "chmod 644 /storage/emulated/0/Download/UsagiPassLSP/usagipass.log";
                Process p = Runtime.getRuntime().exec(new String[]{"su", "-c", cmd});
                int code = p.waitFor();
                msg = code == 0 ? "已导出到 下载/UsagiPassLSP/usagipass.log" : "导出失败（exit=" + code + "）";
            } catch (Throwable t) {
                msg = "导出失败：" + t.getMessage();
            }
            final String m = msg;
            runOnUiThread(() -> Toast.makeText(this, m, Toast.LENGTH_LONG).show());
        }).start();
    }
}
