package me.yun.usagipass;

import android.view.View;
import android.webkit.ValueCallback;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

/** 网页在真实手势内使用浏览器剪贴板权限，不暴露任何原生接口。 */
final class QrCopy {
    private static final Set<View> PENDING = Collections.newSetFromMap(new WeakHashMap<>());

    private QrCopy() {}

    static void schedule(String url, Object view) {
        if (!(view instanceof View) || !PagePolicy.allowsCopy(url)) return;
        View target = (View) view;
        synchronized (PENDING) {
            if (!PENDING.add(target)) return;
        }
        for (long delay : new long[]{900, 1800, 3200, 5200, 8000}) {
            target.postDelayed(() -> {
                if (delay == 8000) {
                    synchronized (PENDING) {
                        PENDING.remove(target);
                    }
                }
                if (!target.isAttachedToWindow()) return;
                try {
                    Object current = target.getClass().getMethod("getUrl").invoke(target);
                    if (!(current instanceof String) || !PagePolicy.allowsCopy((String) current)) return;
                    target.getClass().getMethod("evaluateJavascript", String.class, ValueCallback.class)
                            .invoke(target, QR_JS, null);
                } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
                    // 内核不支持安全检查或脚本接口时放弃复制。
                }
            }, delay);
        }
    }

    private static final String QR_JS = """
            (function(){
              function allowed() {
                return window === window.top && location.origin === 'https://up.turou.fun'
                  && location.pathname === '/' && !location.hash && !location.username && !location.password;
              }
              if (!allowed()) return false;
              if (window.__usagiQrCopy) return true;
              window.__usagiQrCopy = 1;
              function payload(){
                try {
                  var m = new URLSearchParams(location.search).get('maid') || '';
                  return /^MAID[A-Za-z0-9]{1,152}$/.test(m) ? ('SGWC' + m) : '';
                } catch (e) { return ''; }
              }
              var copiedAt = -Infinity;
              function notice(message) {
                var node = document.createElement('div');
                node.setAttribute('role', 'status');
                node.textContent = message;
                node.style.cssText = 'position:fixed;bottom:12%;left:50%;transform:translateX(-50%);'
                  + 'background:#222;color:white;z-index:2147483647;padding:8px 14px;border-radius:12px';
                document.body.appendChild(node);
                setTimeout(function(){node.remove();}, 2000);
              }
              function fire(e) {
                if (!e.isTrusted || !allowed() || performance.now() - copiedAt < 500) return;
                var p = payload();
                if (!p) return;
                copiedAt = performance.now();
                function denied(){ notice('当前浏览器未允许复制'); }
                try {
                  navigator.clipboard.writeText(p).then(function(){ notice('已复制登录 ID'); }, denied);
                } catch (error) { denied(); }
              }
              function tgt(t){
                if (!t) return false;
                var n = (t.tagName || '').toUpperCase();
                return n === 'IMG' || n === 'CANVAS';
              }
              // 两次必须落在同一元素上。触摸后的合成 dblclick 不得绕过这个条件。
              var pending = null, lastTouch = -Infinity;
              function reset(){ pending = null; }
              window.addEventListener('pagehide', reset);
              window.addEventListener('popstate', reset);
              window.addEventListener('hashchange', reset);
              document.addEventListener('touchcancel', reset, true);
              document.addEventListener('dblclick', function(e){
                if (!e.isTrusted || !allowed() || !tgt(e.target)) return;
                if (performance.now() - lastTouch < 500) return;
                e.preventDefault();
                e.stopPropagation();
                fire(e);
              }, true);
              document.addEventListener('touchend', function(e){
                var previous = pending;
                reset();
                if (!e.isTrusted) return;
                var now = lastTouch = performance.now();
                if (!allowed() || !tgt(e.target) || !e.changedTouches
                    || e.changedTouches.length !== 1 || (e.touches && e.touches.length)) return;
                var t = e.changedTouches[0];
                if (previous && previous.target === e.target && now - previous.time <= 380
                    && Math.abs(t.clientX - previous.x) < 60 && Math.abs(t.clientY - previous.y) < 60) {
                  if (e.cancelable) e.preventDefault();
                  fire(e);
                } else {
                  pending = {target:e.target, time:now, x:t.clientX, y:t.clientY};
                  var first = pending;
                  setTimeout(function(){ if (pending === first) reset(); }, 400);
                }
              }, {capture:true, passive:false});
              return true;
            })();
            """;
}
