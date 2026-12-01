# 微信升级后的排查与适配

本模块依赖「能在微信进程里看到 H5 的加载地址」，所以微信或 XWeb 内核升级后可能失效。
本文只讲怎么判断、改哪里、怎么验，不依赖特定机型或环境。

## 1. 三层拦截与各自的失效条件

| 层 | 挂点 | 抓什么 | 主要失效条件 |
|---|---|---|---|
| **L1 Intent** | `android.app.Activity#onCreate` / `#onNewIntent` | `intent.data` 与所有 String extra（含嵌套 Bundle，深度 ≤2）里的 http(s) 地址 | 几乎不会失效；页面若不经 Activity 打开则无效 |
| **L2 动态 View** | Activity 生命周期后分轮遍历真实 View 树，命中类名含 `webview` 的实例 → 反查 `Class` + `ClassLoader` → 就地 hook | `loadUrl` / `onPageStarted` / `shouldOverrideUrlLoading`，并从字段里挖出 `WebViewClient` 实例一起 hook | 页面不在当前进程；View 树里没有 WebView |
| **L3 静态类表** | `onPackageReady` 时 `Class.forName` 后 hook | `android.webkit.WebView`、`com.tencent.xweb.WebView`、`com.tencent.xweb.pinus.sdk.WebView` 及微信的若干 WebView 子类 | 类由 Tinker / XWeb 的独立 ClassLoader 加载（`Class.forName` 拿到的是另一份 Class，hook 不触发） |

因此：**L1 负责二维码页（URL 装在 Intent 里），L2 负责页面内跳转与 302（如微信登录回调）**，
L3 只是兜底。排查时先确认这三层谁在工作。

## 2. 微信升级的影响矩阵

| 变化 | L1 | L2 | 需要改动 |
|---|---|---|---|
| XWeb 内核升级 / WebView 实现换类名 | ✅ | ✅（按实例反查） | 一般不需要 |
| 微信主版本升级 | ✅ | ✅ | 先看日志，通常不需要 |
| Intent extra 的 key 改名 | ✅（扫所有 String extra，不看 key） | — | 不需要 |
| 二维码页 URL 结构变化 | ❌ | ❌ | 改 `UsagiRewriter` 的路径与参数 |
| 相关域名变化 | ❌ | ❌ | 改 `UsagiRewriter` 的 host 集合 |
| 上游改为「原地替换页面内容」而非 302 | — | — | 本方案不再适用，需要真正的中间人代理 |

## 3. 排查步骤

### 3.1 看日志

```sh
adb logcat -d -s LSPosedFramework | grep UsagiPass
```

| 日志 | 含义 |
|---|---|
| `loaded v…` | 模块已注入该进程 |
| `package ready: com.tencent.mm` | 作用域正确 |
| `hooks armed: N` | 静态 hook 安装数量；变小说明某些类没了（不影响 L1/L2） |
| `REWRITE [ … ] -> …` | 命中并改写成功 |
| `view:` / `client:` | L2 发现了真实 WebView / WebViewClient 实例 |
| `dyn hooks on … -> N` | L2 在某个类上装了几个 hook |
| `hook fail …` / `qr js inject failed …` | 某个动作失败（通常不影响其余层） |

### 3.2 按症状定位

| 症状 | 最可能原因 | 处理 |
|---|---|---|
| 二维码页正常，更新查分器不变 | L2 没抓到 302 | 看 `view:` / `client:` 是否出现 |
| 两个都不生效，但有 `view:` | 匹配规则不对（域名/路径变了） | 改 `UsagiRewriter` |
| 两个都不生效，且没有 `view:` | L2 的探针没跑到（容器结构变了） | 调整 `walk()` 的过滤条件或探针触发点 |
| 没有任何 `loaded` / `hooks armed` | 模块未启用或作用域未勾选 | LSPosed 里重新勾选微信（多开/多用户逐个勾） |
| 双击复制无反应 | 页面 JS 桥未注入成功 | 看 `qr-copy bridge on …`；失败则改用 `console.log` 通道 |

### 3.3 静态扫描（拿事实，不猜类名）

```sh
python3 tools/wechat-webview-scan.py /path/to/wechat/base.apk --strings
```

输出五段：WebView 继承树、覆写 `loadUrl` 的子类、页面导航回调、H5 容器 Activity、关键字符串是否还在。

> 注意：`qrcode/req`、`wahlap` 这些 URL 片段在 dex 里本来就搜不到（由服务端下发），
> 显示"未找到"是正常的；真正要看的是 `rawUrl`、`shortUrl`、`xweb_` 这类字符串还在不在。

## 4. 通常只需要改这几处

| 文件 | 常量/位置 | 什么时候改 |
|---|---|---|
| `UsagiRewriter.java` | `SYSALL_HOSTS`、`WAHLAP_HOSTS`、`QR_PATH`、`OAUTH_PATH`、输出参数名 | 域名或 URL 结构变化 |
| `ModuleMain.java` | `WEBVIEW_CLASSES` | 想让 L3 也覆盖新类（L1/L2 通常够用） |
| `ModuleMain.java` | `walk()` 里的类名过滤 | L2 连 `view:` 都不打时 |
| `ModuleMain.java` | `QR_JS` 里的 `maid` 读取方式 | 页面参数结构变化 |

改之前先对照上游 UsagiPass 的实现（`server/plugins/mitmproxy.ts`），参数名与时间格式以它为准。

## 5. 验证清单

1. 公众号 → 玩家二维码：正常打开且是自定义 DXPASS，日志有 `REWRITE`
2. 卡片左下角「更新查分器」：能完成更新，日志有 `REWRITE`（来源应为 `onPageStarted` 或 `loadUrl`）
3. 双击二维码：Toast「已复制登录ID」，粘贴得到 `SGWC…`
4. 随便打开一个普通网页：内容正常，日志无 `REWRITE`
5. 以上四项中任一项失败，按 §3.2 定位

## 6. 回滚

卸载模块即可，不留任何系统级改动（未改网络配置、未安装证书、未申请权限）。
