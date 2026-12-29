package me.yun.usagipass;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.util.Log;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.XposedModuleInterface;

/**
 * UsagiPass (LSP) · 作用域 com.tencent.mm。
 *
 * 只做一件事：在微信把舞萌二维码页 / 微信 OAuth 回调页交给 WebView（或装进 Intent）之前，
 * 把地址改写成 UsagiPass 前端（规则见 UsagiRewriter，逐行对齐其 server/plugins/mitmproxy.ts）。
 *
 * 只改写字符串，不改变网络设置。
 *
 * v0.2.0 变更：微信的 H5 容器自己的 {@code com.tencent.mm.ui.widget.MMWebView} 覆写了
 * {@code loadUrl(String)}，不会走 {@code com.tencent.xweb.WebView} 的实现，所以只 hook 基类抓不到。
 * 现在按"类 × 所有 loadUrl 重载"逐个 hook，并额外在 Activity 的 Intent 上兜一层。
 */
public class ModuleMain extends XposedModule {

    public static final String TAG = "UsagiPass";
    private static final String VERSION = BuildConfig.VERSION_NAME;
    static final String TARGET_PKG = "com.tencent.mm";

    /** 微信里所有承载 H5 的 WebView 实现（静态分析 com.tencent.xweb.WebView 的 19 个子类得出） */
    private static final String[] WEBVIEW_CLASSES = {
            "android.webkit.WebView",
            "com.tencent.xweb.WebView",
            "com.tencent.xweb.pinus.sdk.WebView",
            "com.tencent.mm.ui.widget.MMWebView",
            "com.tencent.mm.plugin.webview.ui.tools.widget.MMWebViewWithJsApi",
            "com.tencent.mm.plugin.webview.ui.tools.widget.MailMMWebView",
            "com.tencent.mm.plugin.box.webview.BoxWebView",
            "com.tencent.mm.plugin.websearch.webview.BaseWebSearchWebView",
            "com.tencent.mm.plugin.websearch.webview.WebSearchWebView",
            "com.tencent.mm.plugin.appbrand.openmaterial.ui.hybrid.OpenMaterialWebView",
            "com.tencent.mm.plugin.product.ui.HtmlTextView2",
            "com.tencent.mm.plugin.qqmail.ui.EmbedWebView",
            "com.tencent.mm.plugin.webview.ui.tools.fts.s5",
    };

    private volatile SharedPreferences prefs;
    private volatile Context appCtx;
    private final Set<String> hookedClasses = new HashSet<>();
    private final Set<View> pendingProbes = Collections.newSetFromMap(new WeakHashMap<>());

    /** 最近一次加载 UsagiPass 页面的时间（ms） */
    private volatile long lastUsagiAt = 0L;
    /** 最近一次"公众号菜单"发起的 OAuth 授权页时间（ms）：这类流程的回调不属于 UsagiPass */
    private volatile long lastOfficialAuthAt = 0L;

    private volatile boolean installed = false;

    // ------------------------------------------------------------------ 入口

    @Override
    public void onModuleLoaded(XposedModuleInterface.ModuleLoadedParam param) {
        log(Log.INFO, TAG, "loaded v" + VERSION + " proc=" + param.getProcessName()
                + " api=" + getApiVersion() + " fw=" + getFrameworkName() + "/" + getFrameworkVersion());
    }

    @Override
    public void onPackageReady(XposedModuleInterface.PackageReadyParam param) {
        if (!TARGET_PKG.equals(param.getPackageName())) return;
        if (installed) return;
        installed = true;
        ClassLoader cl = param.getClassLoader();
        log(Log.INFO, TAG, "package ready: " + param.getPackageName()
                + " diagnostics=" + diagnosticsEnabled());
        installHooks(cl);
    }

    @Override
    public boolean onHotReloading(XposedModuleInterface.HotReloadingParam param) {
        log(Log.INFO, TAG, "hot reloading");
        return true;
    }

    @Override
    public void onHotReloaded(XposedModuleInterface.HotReloadedParam param) {
        log(Log.INFO, TAG, "hot reloaded v" + VERSION);
    }

    // ------------------------------------------------------------------ hook 安装

    private void installHooks(ClassLoader cl) {
        int n = 0;
        for (String cn : WEBVIEW_CLASSES) {
            n += hookAllLoadUrl(cl, cn);
        }
        n += hookOverrideStringFor(cl, "android.webkit.WebViewClient");
        n += hookOverrideStringFor(cl, "com.tencent.xweb.WebViewClient");
        n += hookOverrideRequest(cl, "android.webkit.WebViewClient");
        n += hookPinusClient(cl);
        n += hookActivityIntent();
        log(Log.INFO, TAG, "hooks armed: " + n);
    }

    /** 把某个类里所有「名字是 loadUrl 且第 1 个参数是 String」的重载都挂上 */
    private int hookAllLoadUrl(ClassLoader cl, String className) {
        Class<?> c = loadClass(className, cl);
        if (c == null) return 0;
        int n = 0;
        for (Method m : c.getDeclaredMethods()) {
            if (!"loadUrl".equals(m.getName())) continue;
            Class<?>[] ps = m.getParameterTypes();
            if (ps.length == 0 || !ps[0].equals(String.class)) continue;
            n += hookArg0(m, className + "#loadUrl/" + ps.length);
        }
        return n;
    }

    private Object overrideString(XposedInterface.Chain chain) throws Throwable {
        List<Object> args = chain.getArgs();
        if (args.size() != 2 || !(args.get(1) instanceof String)) return chain.proceed();
        String nu = handle((String) args.get(1));
        if (nu == null) return chain.proceed();
        Object[] arr = args.toArray();
        arr[1] = nu;
        return chain.proceed(arr);
    }

    private int hookOverrideStringFor(ClassLoader cl, String className) {
        Class<?> c = loadClass(className, cl);
        if (c == null) return 0;
        int n = 0;
        for (Method m : c.getDeclaredMethods()) {
            if (!"shouldOverrideUrlLoading".equals(m.getName())) continue;
            Class<?>[] ps = m.getParameterTypes();
            if (ps.length != 2 || !ps[1].equals(String.class)) continue;
            final String from = className + "#shouldOverrideUrlLoading(String)";
            try {
                hook(m).setId("usagi-" + from.hashCode())
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(this::overrideString);
                log(Log.INFO, TAG, "hook ok: " + from);
                n++;
            } catch (Throwable t) {
                log(Log.WARN, TAG, "hook fail " + from + ": " + t.getClass().getSimpleName());
            }
        }
        return n;
    }

    /** shouldOverrideUrlLoading(WebView, WebResourceRequest)：请求对象不可改，改成主动 loadUrl 并返回 true */
    private int hookOverrideRequest(ClassLoader cl, String className) {
        Class<?> c = loadClass(className, cl);
        if (c == null) return 0;
        int n = 0;
        for (Method m : c.getDeclaredMethods()) {
            if (!"shouldOverrideUrlLoading".equals(m.getName())) continue;
            Class<?>[] ps = m.getParameterTypes();
            if (ps.length != 2 || !ps[1].getName().equals("android.webkit.WebResourceRequest")) continue;
            final String from = className + "#shouldOverrideUrlLoading(Request)";
            try {
                hook(m).setId("usagi-" + from.hashCode())
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(chain -> {
                            try {
                                List<Object> args = chain.getArgs();
                                Object view = args.get(0);
                                Object req = args.get(1);
                                Object uri = req.getClass().getMethod("getUrl").invoke(req);
                                String nu = handle(String.valueOf(uri));
                                if (nu != null && view != null) {
                                    view.getClass().getMethod("loadUrl", String.class).invoke(view, nu);
                                    return Boolean.TRUE;
                                }
                            } catch (Throwable t) {
                                log(Log.WARN, TAG, "override req body: " + t.getClass().getSimpleName());
                            }
                            return chain.proceed();
                        });
                log(Log.INFO, TAG, "hook ok: " + from);
                n++;
            } catch (Throwable t) {
                log(Log.WARN, TAG, "hook fail " + from + ": " + t.getClass().getSimpleName());
            }
        }
        return n;
    }


    /** XWeb 内核（pinus）自己的 WebViewClient：页面内跳转 / 302 重定向只能靠这层抓 */
    private int hookPinusClient(ClassLoader cl) {
        Class<?> c = loadClass("com.tencent.xweb.pinus.sdk.WebViewClient", cl);
        if (c == null) return 0;
        int n = 0;
        for (Method m : c.getDeclaredMethods()) {
            String name = m.getName();
            Class<?>[] ps = m.getParameterTypes();
            final String from = "pinus.WebViewClient#" + name + "/" + ps.length;
            try {
                if ("shouldOverrideUrlLoading".equals(name) && ps.length == 2 && ps[1].equals(String.class)) {
                    hook(m).setId("usagi-" + from.hashCode())
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept(this::overrideString);
                    log(Log.INFO, TAG, "hook ok: " + from);
                    n++;
                } else if ("shouldOverrideUrlLoading".equals(name) && ps.length == 2) {
                    hook(m).setId("usagi-" + from.hashCode())
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept(chain -> {
                                try {
                                    List<Object> a = chain.getArgs();
                                    Object view = a.get(0);
                                    Object uri = a.get(1).getClass().getMethod("getUrl").invoke(a.get(1));
                                    String nu = handle(String.valueOf(uri));
                                    if (nu != null && view != null) {
                                        view.getClass().getMethod("loadUrl", String.class).invoke(view, nu);
                                        return Boolean.TRUE;
                                    }
                                } catch (Throwable t) {
                                    log(Log.WARN, TAG, "pinus override req body: " + t.getClass().getSimpleName());
                                }
                                return chain.proceed();
                            });
                    log(Log.INFO, TAG, "hook ok: " + from);
                    n++;
                } else if ("onPageStarted".equals(name) && ps.length == 3 && ps[1].equals(String.class)) {
                    hook(m).setId("usagi-" + from.hashCode())
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept(chain -> {
                                try {
                                    List<Object> a = chain.getArgs();
                                    Object view = a.get(0);
                                    String nu = handle((String) a.get(1));
                                    if (nu != null && view != null) {
                                        try {
                                            view.getClass().getMethod("stopLoading").invoke(view);
                                        } catch (Throwable ignored) {
                                        }
                                        view.getClass().getMethod("loadUrl", String.class).invoke(view, nu);
                                        return null; // void 方法，直接吞掉原始导航
                                    }
                                } catch (Throwable t) {
                                    log(Log.WARN, TAG, "pinus onPageStarted body: " + t.getClass().getSimpleName());
                                }
                                return chain.proceed();
                            });
                    log(Log.INFO, TAG, "hook ok: " + from);
                    n++;
                }
            } catch (Throwable t) {
                log(Log.WARN, TAG, "hook fail " + from + ": " + t.getClass().getSimpleName());
            }
        }
        return n;
    }

    // ---------------------------------------------------------------- 动态探测
    // 微信的 WebView 可能由动态 ClassLoader 加载（XWeb 内核 dex），Class.forName 拿到的是另一份
    // Class 对象，静态 hook 就不会触发。这里从真实 View 实例反查 Class，再就地 hook。

    private void probeViews(Activity act) {
        try {
            if (act == null) return;
            if (act.getWindow() == null) return;
            final View root = act.getWindow().getDecorView();
            if (root == null) return;
            if (!pendingProbes.add(root)) return;
            for (long delay : new long[]{400, 900, 1800, 3500, 6000}) {
                root.postDelayed(() -> {
                    if (delay == 6000) pendingProbes.remove(root);
                    if (act.isDestroyed() || act.isFinishing() || !root.isAttachedToWindow()) return;
                    try {
                        walk(root, 0);
                    } catch (RuntimeException | LinkageError ignored) {
                        // 页面已销毁或框架类型不可用。
                    }
                }, delay);
            }
        } catch (Throwable ignored) {
        }
    }

    private void walk(View v, int depth) {
        if (v == null || depth > 40) return;
        String cn = v.getClass().getName();
        if (cn.toLowerCase(java.util.Locale.ROOT).contains("webview")) {
            hookDynamic(v.getClass());
            probeClientFields(v);
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            int n = g.getChildCount();
            for (int i = 0; i < n; i++) walk(g.getChildAt(i), depth + 1);
        }
    }

    /** 从 WebView 实例的字段里把 WebViewClient 实例挖出来（客户端回调才是 302 的落点） */
    private void probeClientFields(Object view) {
        for (Class<?> c = view.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                String tn = f.getType().getName();
                if (!tn.contains("WebViewClient")) continue;
                try {
                    f.setAccessible(true);
                    Object client = f.get(view);
                    if (client == null) continue;
                    hookDynamic(client.getClass());
                } catch (Throwable ignored) {
                }
            }
        }
    }

    /** 对任意 Class 就地挂 loadUrl / setWebViewClient / 客户端回调 */
    private void hookDynamic(Class<?> c) {
        if (c == null) return;
        final String cn = c.getName();
        synchronized (hookedClasses) {
            if (!hookedClasses.add(cn)) return;
        }
        int n = 0;
        for (Method m : c.getDeclaredMethods()) {
            try {
                Class<?>[] ps = m.getParameterTypes();
                if ("loadUrl".equals(m.getName()) && ps.length >= 1 && ps[0].equals(String.class)) {
                    n += hookArg0(m, "dyn:" + cn + "#loadUrl/" + ps.length);
                } else if ("setWebViewClient".equals(m.getName()) && ps.length == 1) {
                    hook(m).setId("usagi-dyn-setclient-" + cn.hashCode())
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept(chain -> {
                                try {
                                    Object client = chain.getArgs().get(0);
                                    if (client != null) {
                                        hookDynamic(client.getClass());
                                    }
                                } catch (Throwable ignored) {
                                }
                                return chain.proceed();
                            });
                    n++;
                } else if ("onPageStarted".equals(m.getName()) && ps.length == 3 && ps[1].equals(String.class)) {
                    hook(m).setId("usagi-dyn-onpage-" + cn.hashCode())
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept(chain -> {
                                try {
                                    List<Object> a = chain.getArgs();
                                    Object view = a.get(0);
                                    String nu = handle((String) a.get(1));
                                    if (nu != null && view != null) {
                                        try {
                                            view.getClass().getMethod("stopLoading").invoke(view);
                                        } catch (Throwable ignored) {
                                        }
                                        view.getClass().getMethod("loadUrl", String.class).invoke(view, nu);
                                        return null;
                                    }
                                } catch (Throwable t) {
                                    log(Log.WARN, TAG, "dyn onPageStarted body: " + t.getClass().getSimpleName());
                                }
                                return chain.proceed();
                            });
                    n++;
                } else if ("shouldOverrideUrlLoading".equals(m.getName()) && ps.length == 2 && ps[1].equals(String.class)) {
                    hook(m).setId("usagi-dyn-override-" + cn.hashCode())
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept(this::overrideString);
                    n++;
                }
            } catch (Throwable t) {
                log(Log.WARN, TAG, "dyn hook fail " + m + ": " + t.getClass().getSimpleName());
            }
        }
        log(Log.INFO, TAG, "dyn hooks on " + cn + " -> " + n);
    }

    /** Activity 的 Intent：H5 地址常常先装在 intent 里（extra 或 data），这里是最早能改的地方 */
    private int hookActivityIntent() {
        int n = 0;
        try {
            Method onCreate = Activity.class.getDeclaredMethod("onCreate", Bundle.class);
            hook(onCreate).setId("usagi-act-oncreate")
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        try {
                            scanIntent((Activity) chain.getThisObject(), null);
                        } catch (Throwable t) {
                            log(Log.WARN, TAG, "intent scan onCreate: " + t.getClass().getSimpleName());
                        }
                        try {
                            probeViews((Activity) chain.getThisObject());
                        } catch (Throwable ignored) {
                        }
                        return chain.proceed();
                    });
            log(Log.INFO, TAG, "hook ok: Activity#onCreate");
            n++;
        } catch (Throwable t) {
            log(Log.WARN, TAG, "hook fail Activity#onCreate: " + t.getClass().getSimpleName());
        }
        try {
            Method onNewIntent = Activity.class.getDeclaredMethod("onNewIntent", Intent.class);
            hook(onNewIntent).setId("usagi-act-onnewintent")
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        try {
                            scanIntent((Activity) chain.getThisObject(),
                                    (Intent) chain.getArgs().get(0));
                        } catch (Throwable t) {
                            log(Log.WARN, TAG, "intent scan onNewIntent: " + t.getClass().getSimpleName());
                        }
                        return chain.proceed();
                    });
            log(Log.INFO, TAG, "hook ok: Activity#onNewIntent");
            n++;
        } catch (Throwable t) {
            log(Log.WARN, TAG, "hook fail Activity#onNewIntent: " + t.getClass().getSimpleName());
        }
        try {
            Method onResume = Activity.class.getDeclaredMethod("onResume");
            hook(onResume).setId("usagi-act-onresume")
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        try {
                            probeViews((Activity) chain.getThisObject());
                        } catch (Throwable ignored) {
                        }
                        return chain.proceed();
                    });
            log(Log.INFO, TAG, "hook ok: Activity#onResume(probe)");
            n++;
        } catch (Throwable t) {
            log(Log.WARN, TAG, "hook fail Activity#onResume: " + t.getClass().getSimpleName());
        }
        return n;
    }

    /** 检查 Intent data 和 extras，沿用现有写回范围 */
    private void scanIntent(Activity act, Intent given) {
        if (appCtx == null) {
            appCtx = act.getApplicationContext();
            record(DiagnosticEvent.READY);
        }
        Intent it = given;
        if (it == null) {
            try {
                it = act.getIntent();
            } catch (Throwable t) {
                return;
            }
        }
        if (it == null) return;

        try {
            String data = it.getDataString();
            if (data != null) {
                String nu = handle(data);
                if (nu != null) it.setData(Uri.parse(nu));
            }
        } catch (Throwable ignored) {
        }

        Bundle b;
        try {
            b = it.getExtras();
        } catch (Throwable t) {
            return;
        }
        if (b == null) return;
        noteAuthorizeIntent(b);
        scanBundle(b, 0);
    }


    /** 记录 OAuth 授权页是**谁**打开的：公众号菜单（custom_menu）发起的回调不能改写 */
    private void noteAuthorizeIntent(Bundle b) {
        try {
            String url = b.getString("rawUrl");
            if (url == null || !url.contains("/wc_auth/oauth/authorize/maimai-dx")) return;
            String pub = b.getString("KPublisherId");
            if (pub == null) pub = b.getString("prePublishId");
            if ("custom_menu".equals(pub)) {
                lastOfficialAuthAt = System.currentTimeMillis();
            }
        } catch (Throwable ignored) {
        }
    }

    /** 递归扫 Bundle（最多 2 层），把里面所有 http(s) 字符串按规则改写 */
    private void scanBundle(Bundle b, int depth) {
        if (b == null || depth > 2) return;
        for (String key : new ArrayList<>(b.keySet())) {
            Object v;
            try {
                v = b.get(key);
            } catch (Throwable t) {
                continue;
            }
            if (v instanceof Bundle) {
                scanBundle((Bundle) v, depth + 1);
                continue;
            }
            if (!(v instanceof String)) continue;
            String s = (String) v;
            if (s.length() < 8 || !(s.startsWith("http://") || s.startsWith("https://"))) continue;
            String nu = handle(s);
            if (nu != null) {
                try {
                    b.putString(key, nu); // 保持旧版语义，顶层 b 是 getExtras() 返回的副本。
                } catch (Throwable t) {
                    log(Log.WARN, TAG, "putString failed: " + t.getClass().getSimpleName());
                }
            }
        }
    }


    /** 统一：替换第 0 个 String 参数 */
    private int hookArg0(Method m, final String from) {
        try {
            hook(m).setId("usagi-" + from.hashCode())
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        List<Object> args = chain.getArgs();
                        if (args.isEmpty() || !(args.get(0) instanceof String)) return chain.proceed();
                        String raw = (String) args.get(0);
                        String nu = handle(raw);
                        Object result;
                        if (nu == null) {
                            result = chain.proceed();
                        } else {
                            Object[] arr = args.toArray();
                            arr[0] = nu;
                            result = chain.proceed(arr);
                        }
                        // 后置操作失败时绝不再次调用原方法。
                        QrCopy.schedule(nu == null ? raw : nu, chain.getThisObject());
                        return result;
                    });
            log(Log.INFO, TAG, "hook ok: " + from);
            return 1;
        } catch (Throwable t) {
            log(Log.WARN, TAG, "hook fail " + from + ": " + t.getClass().getSimpleName());
            return 0;
        }
    }

    // ------------------------------------------------------------------ 核心判定

    private String handle(String url) {
        if (url == null || url.isEmpty()) return null;
        String hit;
        try {
            hit = UsagiRewriter.rewrite(url);
        } catch (Throwable t) {
            record(DiagnosticEvent.FAILED);
            return null;
        }
        if (hit != null) {
            boolean callback = url.contains("/wc_auth/oauth/callback/maimai-dx");
            boolean qrPage = url.contains("/qrcode/req/");
            if (callback && lastOfficialAuthAt > lastUsagiAt) {
                // 公众号菜单（如「我的记录」）走的也是同一套 OAuth，回调不能抢
                record(DiagnosticEvent.SKIP);
                return null;
            }
            if (qrPage) lastUsagiAt = System.currentTimeMillis();
            record(DiagnosticEvent.REWRITE);
            return hit;
        }
        if (diagnosticsEnabled() && UsagiRewriter.isTargetHost(url)) record(DiagnosticEvent.SKIP);
        return null;
    }

    private boolean diagnosticsEnabled() {
        try {
            if (prefs == null) prefs = getRemotePreferences(DiagnosticEvent.GROUP);
            return prefs.getBoolean(DiagnosticEvent.ENABLED, false);
        } catch (RuntimeException | LinkageError ignored) {
            return false;
        }
    }

    // ------------------------------------------------------------------ 工具

    private static Class<?> loadClass(String name, ClassLoader cl) {
        try {
            return Class.forName(name, false, cl);
        } catch (Throwable t) {
            return null;
        }
    }

    private void record(DiagnosticEvent event) {
        if (!diagnosticsEnabled()) return;
        try {
            LogSink.record(appCtx, event);
        } catch (RuntimeException | LinkageError ignored) {
            // 诊断异常不参与宿主控制流。
        }
    }
}
