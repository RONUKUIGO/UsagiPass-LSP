# HANDOFF · UsagiPass (LSP) v0.1.0（2026-11-20）

## 状态

| 项 | 状态 |
|---|---|
| 源码 | `projects/usagipass/lsp/`（正本） |
| 构建 | `sh build.sh` ✅ BUILD SUCCESSFUL，52s |
| 产物 | `outputs/apk/usagipass-v1.apk` 885 014 B sha256 `84636e15…6e700` |
| 规则单元测试 | 沙箱 `javac` 纯 Java 跑 **13/13 PASS**（含官方示例 URL、IP host、userinfo、缺参、大小写、尾点） |
| 安装 | ✅ `me.yun.usagipass` v0.1.0 已装 |
| LSPosed 注册 | ✅ `modules` 表已有；`modules_state.enabled=1` |
| **scope** | ❌ **还没勾 `com.tencent.mm`**（需在 LSPosed 管理器里点，DB 直改不会被 lspd 认） |

## 下一步（用户操作）

1. LSPosed → 模块 → **UsagiPass (LSP)** → 启用 + 勾选「微信」（有分身的话再勾 999 用户那个）
2. 强制停止微信 → 重新打开
3. 公众号 → 舞萌|中二 → 点「玩家二维码」
4. AI 侧查：`logcat -d -s UsagiPass | grep -E "hooks armed|REWRITE|URL"`

## 首测要回答的 3 个问题（探针已内置，verbose 默认开）

1. `hooks armed: N` 里哪些成功？（xweb / smtt / android 三套，理论上 xweb 必中）
2. 二维码页的 URL **在哪个方法里出现**？（`loadUrl(String)` 还是 `loadUrl(String,Map)` 还是只出现在
   `shouldOverrideUrlLoading`）—— 决定是否要补别的 hook 点
3. 真实 URL 长什么样？（http 还是 https、`l` 参数是否存在、MAID 大小写）

## 已知风险

- 若 URL 根本不在 Java 层出现（XWeb 直接 native 加载）→ 退路见 `README.md`「已知限制」，
  下一步只能是「仅微信 uid 的本地代理」或「NetProxy 分应用规则」
- hook `android.webkit.WebView#loadUrl` 属于框架层 hook，微信理论上可检测（当前未发现该行为）

---

## v0.2.0 实测：成功（2026-11-20 01:50）

### 证据（logcat tag=UsagiPass，微信主进程）

```
hooks armed: 10                     ← 6 个进程全部 10 条（v0.1 是 6）
REWRITE [onCreate:com.tencent.mm.plugin.webview.ui.tools.MMWebViewUI [rawUrl]]
     -> https://up.turou.fun/?maid=MAID261120015026F2…&time=02%3A00%3A26&date=2026%2F11%2F20%28%E4%BA%94%29
     (from https://wq.wahlap.net/qrcode/req/MAID2611200150….html?l=1795111226&t=E8889E…)
REWRITE [onCreate:…MMWebViewUI [shortUrl]]                    ← 同一个 URL 的三个 extra 都改了
REWRITE [onCreate:…MMWebViewUI [share_report_pre_msg_url]]
```

时序核对：`l=1795111226` → UTC+8 = 2026-11-20 02:00:26 → 页面显示 `02:00:26` / `2026/11/20(五)`，与设备时间一致 ✅

### 真正的拦截点 = **Intent 层**，不是 loadUrl

`URL [...]` 日志的来源分布只有一种：`onCreate:…MMWebViewUI`。**`loadUrl` / `shouldOverrideUrlLoading` 一次都没触发**
（尽管 hook 全部挂上了，armed=10）。说明微信加载 H5 不走这几个 Java 方法（走 XWeb 内部通路）。
→ 以后排查同类需求，**直接找 Activity 的 intent extra**，不要在 WebView 方法上打转。

URL 实际落在 `MMWebViewUI` 的 3 个 String extra 上：`rawUrl` / `shortUrl` / `share_report_pre_msg_url`。

### 未覆盖

「更新查分器」的微信 OAuth 回调（`tgk-wcaime.wahlap.com/wc_auth/oauth/callback/maimai-dx`）是**页面内 302**，
既不经过 Intent 也不经过已挂的 WebView 方法 → v0.2.0 抓不到。要用这条得再补 `WebViewClient#onPageStarted`
（或找出微信实际使用的 WebViewClient 子类）。判据：点更新时日志无 `REWRITE` 即为此情况。

## 2026-11-20 01:53 更新查分器实测：未拦到（v0.3.0 修复中）

**现象**：点卡片左下角小火箭 → 跳转网页但显示「无法打开」。

**证据**：`tgk-wcaime.wahlap.com` 在 01:53:43 有真实 DNS 解析（`…eo.dnse2.com → 114.117.135.47`），
而模块日志里**没有任何**对应 `REWRITE`/`URL` 记录 → 这次导航既没走 Intent，也没走 v0.2.0 挂的 10 个方法。
所以它真的连到了 wahlap 的回调接口（不经官方 MITM 本来就打不开）。

**原因**：OAuth 回调是**页面内 302**，由 XWeb 内核（pinus）发起，URL 不出现在
`com.tencent.xweb.WebView`/`MMWebView` 这些 Java 壳里。

**v0.3.0 增加**（静态分析 `classes14.dex`/`classes18.dex` 得到）：
- `com.tencent.xweb.pinus.sdk.WebView#loadUrl(String)` / `(String,Map)` —— 内核壳层的真实入口
- `com.tencent.xweb.pinus.sdk.WebViewClient#shouldOverrideUrlLoading(WebView,String|WebResourceRequest)`
- `com.tencent.xweb.pinus.sdk.WebViewClient#onPageStarted(WebView,String,Bitmap)` —— 302 只能靠这层，
  命中则 `stopLoading()` + `loadUrl(new)` 并吞掉原导航
- 探针：hook `setWebViewClient`，打印微信实际传入的 client 具体类名（若它自己覆写了这些回调，
  下一版直接挂那个子类）

**判据（下次实测）**：点小火箭后应出现 `REWRITE [pinus.WebViewClient#onPageStarted/3]` 或
`REWRITE [...#loadUrl/1]`；若仍只有 wahlap 解析、无 REWRITE，则看日志里的 `WebViewClient instance: <类名>`，
换挂那个类。

## v0.4.0 成功 + 性能实测（2026-11-20 02:05–02:12）

### 为什么 v0.1–v0.3 全线失效（最终定论）

`view:` 探针打出了真相：

```
view: com.tencent.mm.ui.widget.MMWebView    loader=dalvik.system.DelegateLastClassLoader[
        zip file "/data/user/0/com.tencent.mm/tinker/patch-1e553dcc/dex/tinker_classN.apk" …]
view: com.tencent.xweb.pinus.PSWebview     loader=dalvik.system.DexClassLoader[
        zip file "/data/user/0/com.tencent.mm/app_xweb_data/xweb_1500213/apk/base.apk" …]
```

- 微信本体被 **Tinker 热补丁**替换 → 类由 `DelegateLastClassLoader` 从 `tinker_classN.apk` 加载
- 真正的 WebView 渲染层是 **`com.tencent.xweb.pinus.PSWebview`**，由 **`DexClassLoader`** 从
  `app_xweb_data/xweb_1500213/apk/base.apk`（XWeb 内核 dex，版本 1500213）加载

→ `Class.forName(name, appClassLoader)` 拿到的是 base.apk 里的**另一份 Class 对象**，hook 挂在没人用的副本上。
这就是"17 个 hook 全装上、一个都不触发"的原因。v0.4 改成从真实 View 实例反查 Class + 就地 hook，一次命中。

### 性能：模块开销（沙箱 JVM 实测，每用例 200 万次）

| 场景 | 平均耗时 | 吞吐 |
|---|---:|---:|
| 未命中（普通网页） | **675 ns** | 1.48 M 次/秒 |
| 命中（二维码页） | 23.0 µs | 43 K 次/秒 |
| 命中（OAuth 回调） | 16.2 µs | 62 K 次/秒 |

- 命中路径慢在 `Calendar` + `String.format` + query 解码；但**只在二维码/OAuth 那一下发生 1 次**，不进热路径。
- 一次页面打开：3 个 Intent extra 命中 + 若干 onPageStarted/loadUrl 的未命中判定 → **总 CPU 增量 < 0.1 ms/页**。
- 常驻：无常驻线程、无 native so、无定时器；hook 目标类本来就会被微信加载，模块自身只多 18 个类（dex 37 KB）。
- 空闲 CPU 采样：`com.tencent.mm` 0.0%（第二次采样 2.0% 是微信自身活动）。
- 微信主进程 RSS 725–996 MB、`:xweb_privileged_process_0` 404 MB —— 均为微信自身量级，模块无可归属占用。

### 性能：连接速率 / 加载速度（设备上 curl 实测，各 5 次）

| 指标 | 现方案 直达 up.turou.fun | 旧方案 入口 up.turou.fun:15678 | 旧页面 wq.wahlap.net |
|---|---|---|---|
| TCP 握手（中位） | **69.1 ms** | 82.4 ms（SS 入口） | 66.6 ms |
| DNS | 4–9 ms | — | 4–16 ms，**冷启动偶发 2.85 s** |
| TLS 完成 | 0.17–0.24 s | — | — |
| TTFB / 总耗时（中位） | **~0.30 s** | — | 0.23–3.14 s |
| HTML | 97 B（302 → SPA） | — | — |
| 首屏 JS | 210 KB / 0.50 s | — | — |

旧方案端到端多出的环节（结构推断，未同时段对比实测）：微信→SS 入口（82 ms TCP + SS 协议开销）→ 国际链路到日本节点 →
服务端 MITM TLS 终结并生成 302 → 浏览器再向 up.turou.fun 发起**第二次 HTTPS**。即**两次 TLS + 一次国际 RTT**，
估计比现方案多 **100–300 ms**；而 `wq.wahlap.net` 的 DNS 冷启动抖动（2.85 s）在现方案里被完全消除（压根不请求它）。

### 可优化项（未做，按需）

1. **关 verbose**（模块设置页）：开着时每个进程最多记 800 条不同 URL 到 logcat。
2. **裁掉 kotlin-stdlib**：APK 891 KB 里 `classes.dex` 2.4 MB/1084 类全是 kotlin（`io.github.libxposed:api` 的传递依赖被误打包），
   本模块只占 `classes3.dex` 37 KB。加 `configurations.all { exclude(group = "org.jetbrains.kotlin") }` 可把 APK 压到 ~60 KB。
   **不影响运行**（kotlin 类从未被加载），只是安装包体积。

## v0.5.0（2026-11-20 02:20）· 两项优化 + 抗更新加固

| 项 | 结果 |
|---|---|
| APK 体积 | **891 414 B → 55 815 B（-93.7%）** |
| 原因 | `io.github.libxposed:api` 的 Gradle 元数据带进 `kotlin-stdlib:2.2.10`（1084 类 / 2.4 MB dex），被 AGP 打进 `classes.dex` |
| 修法 | `compileOnly(...) { isTransitive = false }` + `configurations.configureEach { exclude(group = "org.jetbrains.kotlin") }` |
| 现状 dex | `classes.dex` 1 类(R)、`classes2.dex` 18 类(本模块 37 KB)、`classes3.dex` 761 类（D8 生成的 `android.*` API stub，运行时被 BootClassLoader 遮蔽，永不加载） |
| verbose | 默认**关**（开时每进程最多 800 条 URL 进 logcat）；设置页仍可开 |

抗更新加固：
- 探针从单次 700 ms 改成 **5 轮**（400/900/1800/3500/6000 ms），覆盖冷启动与慢加载
- Intent 扫描支持**嵌套 Bundle（深度 ≤2）**，且写回用 `b.putString`（原来误用了 `it.putExtra`）
- `package ready` 日志带 `enable/verbose` 实际值，排障一眼看清
- 新增 `ADAPT-GUIDE.md`：三层拦截架构、微信升级影响矩阵、五步适配流程、症状对照表、回滚
- 新增 `scripts/wechat-webview-scan.py`：一条命令扫出"这版微信谁继承了 WebView / 谁覆写 loadUrl / 谁的导航回调可用 / 关键字符串还在不在"；8.0.80 基线存 `refs/wechat-8.0.80-webview-scan.txt`

**待验证**：v0.5.0 只改了 verbose 默认值、探针轮次、Bundle 递归与打包配置，逻辑未变；仍建议重启微信各点一次二维码与更新查分器确认。

## v0.6.0（2026-11-20 09:10）· 图标 / 变体拆分 / 公开发布

| 项 | 结果 |
|---|---|
| 图标 | 取自 `https://up.turou.fun/favicon.ico`（站点只有 32×32，Lanczos 放大到 48/72/96/144/192 五档 mipmap） |
| 发行版 | **无 Activity、无桌面图标、无设置页、无开关**；`apk_info` 实测 activities=0；label `UsagiPass (LSP)` |
| 开发版 | 才有 `MainActivity`（仅日志开关）+ 桌面图标；label `UsagiPass (LSP) DEV` |
| 变体实现 | `src/main` 只留 application；`src/debug` 叠加 Activity 清单 + MainActivity 源码（release dex 里根本不编译） |
| 行为收敛 | `ModuleMain.DEV = BuildConfig.DEBUG`；`prefBool()` 在 release 直接返回默认值（改写常开、verbose 常关），**不读偏好、零开销** |
| 体积 | dev 159 749 B；**release 118 125 B**（单 dex 29.9 KB / 19 类：无 MainActivity、无 kotlin） |
| 构建 | `sh build.sh`（dev）/ `sh build.sh --release`（发行版）；签名走 `wskeys run -- sh build.sh --release` |
| 修复 | `configurations.configureEach` 全局排除 kotlin 会连 **AGP lint worker** 的依赖一起排掉（`kotlin/enums/EnumEntriesKt`）→ 改为只对 `*RuntimeClasspath` / `*CompileClasspath` 排除，并关掉 release 的 lintVital |
| 公开库 | **https://github.com/RONUKUIGO/UsagiPass-LSP**（public，23 文件，README/LICENSE(MIT)/docs/ADAPT-GUIDE.md/基线扫描） |

**待办**：发行版还未签名 —— 需要 `KeySigned_By_Rinkyu` 的口令（按 `docs/KEYSTORE.md` 铁律 #3，口令只在维护者处）。
拿到后一条命令：`printf '<口令>\n' | wskeys sign-apk outputs/apk/usagipass-v6-release.apk`。

### v0.6.0 签名 + 发布（2026-11-20 09:23）

- `wskeys sign-apk` 用 `KeySigned_By_Rinkyu` 签名成功：**v2 + v3**，
  DN `CN=Rinkyu, OU=RINIO, O=ROKUNUIGO`，证书 SHA-256 `42604ed2…65f9`（与 `docs/KEYSTORE.md` 一致）
- 产物 `outputs/apk/usagipass-v6-release-signed.apk` 128 068 B
  sha256 `00c8b1fd35c95668af442460e3a9beb6285dcdd19af2e4e5b7969ebb81b5c451`
- 设备已覆盖安装成功（**签名从 debug 换成本证书**，`firstInstallTime` 保持 2026-11-20 01:44:17，数据未丢）
- GitHub Release：**https://github.com/RONUKUIGO/UsagiPass-LSP/releases/tag/v0.6.0**
- 待验证：微信重启后 `loaded v0.6.0 dev=false`，二维码与更新查分器各点一次

## v0.7.0 → v0.7.1（2026-11-20 09:40）· 双击复制 SGWCMAID

- 二维码内容**不需要解码**：UsagiPass `app/components/widget/qr-code.vue` 里就是
  `QRCode.toDataURL('SGWC' + maimaiMaid)`，而 maid 本来就在我们改写的 `?maid=` 里 → 直接拼 `SGWC`+maid。
- 实现：`addJavascriptInterface(new QrCopyBridge(), "UsagiPassBridge")` + 分 5 轮 `evaluateJavascript`
  注入脚本（幂等 `window.__usagiQrCopy`）；只对 `https://up.turou.fun` 注入。
  反射调用走 `invokeDeep`（沿继承链 `getDeclaredMethod`，因为 xweb/pinus 的方法是继承来的）。
- **v0.7.0 用长按**：实测能复制，但微信自己的长按图片菜单同时弹出（抢手势）→ 用户要求改双击。
- **v0.7.1 改双击**：移除 `contextmenu` 与长按计时；改为 `dblclick` + `touchend` 双击判定
  （间隔 ≤380 ms、位移 <60 px），只对 `IMG`/`CANVAS` 生效；顺带给 `img/canvas` 设
  `touch-action: manipulation` 减少双击缩放干扰。
- 版本：0.7.1 / versionCode 8，KeySigned_By_Rinkyu 已签、已装（数据保留）。

### v0.7.2（2026-11-20 09:50）
- Toast 文案 `已复制 <SGWCMAID…>` → **「已复制登录ID」**（不再把长串 ID 显示在提示里）。
- 0.7.2 / versionCode 9，已签（KeySigned_By_Rinkyu v2+v3）并覆盖安装。

### v0.7.2 发布（2026-11-24）
- 用户实测通过（双击复制 + Toast「已复制登录ID」）。
- GitHub Release：**https://github.com/RONUKUIGO/UsagiPass-LSP/releases/tag/v0.7.2**
  APK `UsagiPass-LSP-v0.7.2.apk` 128 068 B / sha256 `99a1e9c351d5b1ddccf7edf991007a9c1bb79445d58840e7bd82e99d09cfbb6f`
- 仓库 HEAD：`7342043 polish: 复制提示改为「已复制登录ID」`
- 备注：v6/v7/v8/v9 的签名产物体积都是 128 068 B，是 zipalign 页对齐后的巧合；
  已核对 dex 内容不同（v9 才含「已复制登录ID」，v6 没有），版本信息 aapt 校验 versionCode=9/0.7.2。
