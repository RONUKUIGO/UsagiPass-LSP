# 微信升级后的排查与适配

本模块依赖「能在微信进程里看到 H5 的加载地址」，所以微信或 XWeb 内核升级后可能失效。
本文只讲怎么判断、改哪里、怎么验，不依赖特定机型或环境。

## 1. 三层拦截与各自的失效条件

| 层 | 挂点 | 抓什么 | 主要失效条件 |
|---|---|---|---|
| **L1 Intent** | `android.app.Activity#onCreate` / `#onNewIntent` | `intent.data` 与所有 String extra（含嵌套 Bundle，深度 ≤2）里的 http(s) 地址 | 顶层 extras 是副本，命中规则不保证写回；页面若不经 Activity 打开则无效 |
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
| `dyn hooks on … -> N` | 动态注册数量 |
| `hook fail …` | 某个注册动作失败 |

设置页的诊断文件仅包含时间和固定事件类型，详见 [诊断与隐私](../README.md#诊断与隐私)。不要提交原始 Intent、回调地址、二维码内容或旧版日志。

### 3.2 按症状定位

| 症状 | 检查项 |
|---|---|
| 设置页开关不可用 | 检查框架连接和 API 102 支持情况 |
| 导出失败 | 核对诊断开关、事件是否已产生、主用户路径和 root 读取授权 |
| 复制无反应 | 检查页面是否仍在目标来源、浏览器是否允许剪贴板写入。不要恢复原生桥或打印剪贴板内容 |
| 页面与预期不一致 | 分别记录版本、操作顺序与实际页面。事件命中不等同于加载成功 |

### 3.3 静态扫描（拿事实，不猜类名）

```sh
python3 tools/wechat-webview-scan.py /path/to/wechat/base.apk --strings
```

输出五段：WebView 继承树、覆写 `loadUrl` 的子类、页面导航回调、H5 容器 Activity、关键字符串是否还在。

> 注意：`qrcode/req`、`wahlap` 这些 URL 片段在 dex 里本来就搜不到（由服务端下发），
> 显示"未找到"是正常的；真正要看的是 `rawUrl`、`shortUrl`、`xweb_` 这类字符串还在不在。

## 4. 回归验证

1. 运行 `sh build.sh :app:test :app:lintDebug :app:lintRelease` 和 `node tools/test-gestures.mjs`，分别检查测试 XML、Lint 报告与退出码。
2. 在授权的测试环境核对设置页连接状态、浅色与深色显示，以及开关重开后的状态。
3. 核对关闭诊断时不再收集新事件。使用合成数据验证文件格式、导出取消和写入失败提示。不得使用真实凭据作为测试样本。
4. 同一元素上两次轻触应尝试复制一次。相邻两张图片各点一次、取消触摸、非目标页面、子框架和非用户手势均不应触发复制。浏览器拒绝时不应出现成功提示。
5. 需要记录业务回归时，分别标明「玩家二维码」「更新查分器」「我的记录」的验证状态，未执行的项目留作待验证。

## 5. 回滚

在管理器中停用模块。卸载模块不会自动清除微信缓存及以前导出的日志。
