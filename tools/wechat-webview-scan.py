#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""微信 / XWeb WebView 结构扫描器（适配 UsagiPass (LSP) 用）

它回答四个问题：
  1) 这一版微信里，谁继承了 WebView 基类（xweb / pinus / framework）？
  2) 哪些子类**自己覆写**了 loadUrl(String)（覆写 = 静态 hook 基类抓不到，必须挂子类）
  3) 哪些类有 onPageStarted / shouldOverrideUrlLoading / shouldInterceptRequest（302/页面内跳转的落点）
  4) 进程里常见的关键字符串还在不在（rawUrl / shortUrl / qrcode/req / wahlap …）

用法:
  python3 wechat-webview-scan.py <base.apk | 含 dex 的目录> [--work /tmp/dexdir] [--strings]

依赖: androguard>=4。全量解析 18 个 dex 约 3~6 分钟。
"""
import argparse, glob, os, pickle, subprocess, sys, tempfile, zipfile

APK = None
WORK = None


def unpack(apk, work):
    os.makedirs(work, exist_ok=True)
    if os.path.isdir(apk):
        return sorted(glob.glob(os.path.join(apk, '*.dex')))
    with zipfile.ZipFile(apk) as z:
        names = [n for n in z.namelist() if n.startswith('classes') and n.endswith('.dex')]
        for n in names:
            z.extract(n, work)
    return sorted(glob.glob(os.path.join(work, 'classes*.dex')))


def build_parent_map(dexes, cache):
    if cache and os.path.exists(cache):
        return pickle.load(open(cache, 'rb'))
    import logging
    logging.disable(logging.CRITICAL)
    from androguard.core.dex import DEX
    parent = {}
    for i, f in enumerate(dexes, 1):
        try:
            d = DEX(open(f, 'rb').read())
        except Exception as e:
            print(f"  ! {os.path.basename(f)} 解析失败: {e}", file=sys.stderr)
            continue
        for c in d.get_classes():
            try:
                parent[c.get_name()] = c.get_superclassname()
            except Exception:
                pass
        print(f"  解析 {i}/{len(dexes)} {os.path.basename(f)} 累计类 {len(parent)}", file=sys.stderr)
        del d
    if cache:
        pickle.dump(parent, open(cache, 'wb'))
    return parent


def descendants(parent, root):
    out = []
    for k, v in parent.items():
        cur, depth = v, 0
        while cur and depth < 15:
            if cur == root:
                out.append(k); break
            cur = parent.get(cur); depth += 1
    return sorted(out)


def methods_of(dex_paths, wanted_pred):
    """在 dex 里找满足条件的 (类, 方法描述)"""
    import logging
    logging.disable(logging.CRITICAL)
    from androguard.core.dex import DEX
    hits = []
    for f in dex_paths:
        try:
            d = DEX(open(f, 'rb').read())
        except Exception:
            continue
        for c in d.get_classes():
            for m in c.get_methods():
                n = m.get_name()
                desc = m.get_descriptor()
                if wanted_pred(n, desc):
                    hits.append((c.get_name(), n, desc))
        del d
    return hits


def strings_of(dex_paths, needles):
    out = {n: [] for n in needles}
    for f in dex_paths:
        data = open(f, 'rb').read()
        for n in needles:
            if n.encode() in data and not any(True for _ in out[n] if _[0] == os.path.basename(f)):
                out[n].append((os.path.basename(f), data.count(n.encode())))
    return out


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('target', help='base.apk 或已解包的 dex 目录')
    ap.add_argument('--work', help='解包目录（默认临时目录）')
    ap.add_argument('--strings', action='store_true', help='顺带统计关键字符串是否还在')
    a = ap.parse_args()

    work = a.work or tempfile.mkdtemp(prefix='wxdexc-')
    dexes = unpack(a.target, work)
    print(f"# dex 数量: {len(dexes)}  工作目录: {work}\n")

    parent = build_parent_map(dexes, os.path.join(work, 'parent.pkl'))

    roots = ['Lcom/tencent/xweb/WebView;', 'Lcom/tencent/xweb/pinus/sdk/WebView;',
             'Lcom/tencent/smtt/sdk/WebView;', 'Landroid/webkit/WebView;']
    print("## 1. WebView 继承树")
    for r in roots:
        ds = descendants(parent, r)
        print(f"\n{r}  → {len(ds)} 个子类")
        for x in ds[:40]:
            print("   ", x)

    print("\n## 2. 自己覆写 loadUrl 的子类（静态 hook 基类抓不到的那种）")
    sub = set()
    for r in roots:
        sub |= set(descendants(parent, r))
    hits = methods_of(dexes, lambda n, d: n in ('loadUrl',) and d.startswith('(') )
    seen = set()
    for cls, n, d in hits:
        if cls in sub and (cls, d) not in seen:
            seen.add((cls, d))
            print(f"    {cls}  loadUrl{d}")

    print("\n## 3. 页面导航回调（302 / 页面内跳转的落点）")
    for cls, n, d in methods_of(dexes, lambda n, d: n in (
            'onPageStarted', 'shouldOverrideUrlLoading', 'shouldInterceptRequest')):
        if 'WebViewClient' in cls or cls in sub:
            print(f"    {cls}  {n}{d}")

    print("\n## 4. 承载 H5 的 Activity / Wrapper（Intent 层拦截的观察点）")
    for k in sorted(parent):
        if 'WebViewUI' in k or 'MMWebView' in k:
            print("   ", k)

    if a.strings:
        print("\n## 5. 关键字符串是否还在")
        needles = ['rawUrl', 'shortUrl', 'qrcode/req', 'wahlap', 'sys-all',
                   'wc_auth/oauth/callback', 'maimai-dx', 'xweb_']
        for n, where in strings_of(dexes, needles).items():
            print(f"    {n:28s} {'命中 ' + str(where) if where else '未找到'}")


if __name__ == '__main__':
    main()
