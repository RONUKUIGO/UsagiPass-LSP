package me.yun.usagipass;

import android.app.Application;
import android.os.Handler;
import android.os.Looper;

import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

import io.github.libxposed.service.XposedService;
import io.github.libxposed.service.XposedServiceHelper;

/** 每个应用进程注册一次，不让服务回调长期持有设置页。 */
public final class SettingsApp extends Application implements XposedServiceHelper.OnServiceListener {
    // 配置变更后新 Activity 的读请求必须排在前一页的写请求之后。
    static final Executor PREFERENCES = Executors.newSingleThreadExecutor(
            task -> new Thread(task, "UsagiSettings"));
    private final Handler main = new Handler(Looper.getMainLooper());
    private XposedService service;
    private Runnable observer;

    @Override public void onCreate() {
        super.onCreate();
        XposedServiceHelper.registerListener(this);
    }

    @Override public void onServiceBind(XposedService connected) {
        main.post(() -> {
            service = connected;
            if (observer != null) observer.run();
        });
    }

    @Override public void onServiceDied(XposedService lost) {
        main.post(() -> {
            if (service != lost) return;
            service = null;
            if (observer != null) observer.run();
        });
    }

    XposedService service() {
        return service;
    }

    void observe(Runnable callback) {
        observer = callback;
        callback.run();
    }

    void unobserve(Runnable callback) {
        if (observer == callback) observer = null;
    }
}
