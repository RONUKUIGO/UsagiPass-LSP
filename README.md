# UsagiPass (LSP)

一个在微信内把「舞萌 DX 玩家二维码」页与微信登录回调重定向到 [UsagiPass](https://up.turou.fun) 的 LSPosed 模块。
作用域仅 `com.tencent.mm`。

## 功能

1. **二维码页重定向** —— 微信里打开公众号的「玩家二维码」时，把 `wq.wahlap.net` / `wq.sys-all.cn` / `wq.sys-allnet.cn`
   的 `/qrcode/req/<MAID>.html` 页面换成 UsagiPass 前端地址（携带 `maid` / `time` / `date`）。
2. **微信登录回调重定向** —— 把 `tgk-wcaime.wahlap.com` 的 OAuth 回调
   `/wc_auth/oauth/callback/maimai-dx` 换成 UsagiPass 的 `/wechat/callback`，供「更新查分器」使用。
3. **双击复制登录 ID** —— 双击页面上的二维码，把 `SGWC` + `maid`（即 `SGWCMAID…`）写入剪贴板。

规则与 UsagiPass 服务端的 `server/plugins/mitmproxy.ts` 保持一致。

## 原理

UsagiPass 的通用接入方式，是让设备把几个 wahlap 域名交给它的服务器代理，由服务端做 MITM 并返回 302。
这套行为在客户端等价于「把要加载的 URL 换掉」，所以本模块直接在微信进程内完成改写：

```
https://wq.wahlap.net/qrcode/req/MAIDxxxx.html?l=1730217600
  → https://up.turou.fun/?maid=MAIDxxxx&time=02%3A00%3A26&date=2026%2F11%2F20(%E4%BA%94)
```

实现上分三层，互相兜底：

| 层 | 挂点 | 抓什么 |
|---|---|---|
| L1 Intent | `Activity#onCreate` / `#onNewIntent` | intent.data 与所有 String extra（含嵌套 Bundle）里的 http(s) 地址 |
| L2 动态 View | 遍历真实 View 树 → 反查 Class/ClassLoader → 就地 hook | `loadUrl` / `onPageStarted` / `shouldOverrideUrlLoading` |
| L3 静态类表 | `onPackageReady` 时 `Class.forName` | 三套 WebView 基类与微信的 WebView 子类（兜底） |

之所以需要 L2：微信主程序可能被 Tinker 热补丁替换、WebView 可能由 XWeb 的独立 `DexClassLoader` 加载，
此时用应用类加载器 `Class.forName` 拿到的是另一份 Class 对象，挂上去的 hook 不会触发。
L2 改为从真实 View 实例反查 Class 与 ClassLoader，再就地 hook，因此与实现细节解耦。

二维码里放的是 `SGWC` + `maid`（见前端 `app/components/widget/qr-code.vue` 的
`QRCode.toDataURL('SGWC' + content)`），所以「双击复制」直接拼接即可，不需要图像解码。

## 风险

- 本模块修改微信内 H5 的加载地址，属于修改客户端行为；是否使用、是否用于主要账号请自行判断。
- 使用「更新查分器」时，微信登录的 `code` 会交给 UsagiPass 服务端处理——这是对该第三方服务的选择。
- 模块只做字符串改写：不解密流量、不安装证书、不申请任何权限、不读写其他应用数据。
- 不保证长期有效：微信或 XWeb 内核升级可能导致失效，排查与适配方法见 [docs/ADAPT-GUIDE.md](docs/ADAPT-GUIDE.md)。

## 构建

需要 JDK 17+ 与 Android SDK（`compileSdk 37`、`build-tools 37.0.0`）。

```sh
./build.sh                  # 调试版（debug 签名）
./build.sh assembleRelease  # 发行版（签名见下）
```

也可以用 Android Studio 打开 `lsp/` 目录。

**不显示桌面图标**：设置页只在 LSPosed 管理器的模块入口里打开（清单里用
`android.intent.action.MAIN` + `de.robv.android.xposed.category.MODULE_SETTINGS`，没有 `LAUNCHER` 分类）。仓库不含任何密钥；发行版请自行配置签名
（`app/build.gradle.kts` 支持从 `USAGI_KEYSTORE` / `USAGI_STORE_PASS` / `USAGI_KEY_ALIAS` / `USAGI_KEY_PASS`
环境变量读取，未设置则输出未签名包）。

## 安装

```sh
adb install -r app-release.apk
```

在 LSPosed 中启用本模块并勾选「微信」（有多开或多用户时逐个勾选），然后**强制停止微信并重新打开**。

## 设置页

设置页按 Material 3 规范实现（颜色角色 / 排版层级 / 形状 / 4dp 栅格），
数值取自 `md.sys.color.*`、`md.sys.typescale.*`、`md.sys.shape.corner.*`、`md.sys.measurement.space*`：

- 页面背景 `surface`、卡片 `surface-container`（圆角 12dp）、页面边距 16dp
- 标题 `title-large`(22sp/500)，分区标题 `title-small`(14sp/700)，正文 `body-large`/`body-medium`
- 开关与按钮为自绘 MD3 控件（轨道 52×32dp、填充按钮 40dp 高、全圆角），支持浅色/深色

![设置页](docs/settings-page.png)

## 日志

```sh
adb logcat -d -s LSPosedFramework | grep UsagiPass
```

关键行：`loaded v…`（注入）、`hooks armed: N`（hook 数量）、`REWRITE [...]`（命中改写）、
`view:` / `client:`（L2 发现的真实类）。

设置页里可以打开「详细日志」（默认关）。日志固定写到微信自身的外部缓存目录
`Android/data/com.tencent.mm/cache/usagipass.log`；设置页里还有一个
**「导出日志到 下载/UsagiPassLSP/」** 按钮（走 root 复制，兼容有存储隔离的机型）。

部分设备（无存储隔离的）模块还会自动把日志镜像到 `下载/UsagiPassLSP/usagipass-<进程>.log`；
MIUI/HyperOS 等做了存储隔离的设备上这一步会被系统拦住，用上面的导出按钮即可。

## 目录

```
lsp/                     Gradle 工程
docs/ADAPT-GUIDE.md      微信升级后的排查与适配
tools/                   辅助脚本（WebView 结构扫描）
```

## 许可

MIT
