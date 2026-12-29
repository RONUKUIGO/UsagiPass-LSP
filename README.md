<p align="center">
  <img src="lsp/app/src/main/res/mipmap-nodpi/ic_launcher.webp" width="96" height="96" alt="UsagiPass 图标">
</p>

# UsagiPass (LSP)

UsagiPass (LSP) 是面向舞萌 DX 玩家的 Android 模块。它在微信中显示 UsagiPass 玩家二维码页面，支持双击二维码复制登录 ID。设置页位于 LSPosed 管理器的模块入口，桌面上没有独立图标。

[更新记录](CHANGELOG.md) · [签名与迁移](docs/RELEASE.md) · [查分器与隐私](docs/SCORE-SYNC.md)

> [!WARNING]
> 「更新查分器」可能将微信登录授权码交给第三方服务 UsagiPass（`up.turou.fun`）。「我的记录」等功能可能共用登录流程，多页面交错时存在误判风险。关闭诊断日志不会阻止这类转交。若不接受，请停用模块。

## 兼容性

| 项目 | 当前要求 |
| --- | --- |
| 最低 Android 版本 | 8.0（API 26） |
| 最低框架要求 | libxposed API 102 |
| 正式包名 | `me.yun.usagipass` |
| 正式签名 | 项目专属证书（SHA-256 `36b0ff683226a49f7bc8b2a0193c2812d1c35e246521a6abaaefc94ba6c54d05`） |

Debug 构建使用独立包名 `me.yun.usagipass.debug`，设置和诊断文件与正式版分开。两者可以共存，同一用户请只启用一个版本。

版本变化与升级注意事项见[更新记录](CHANGELOG.md)与[发布与签名迁移](docs/RELEASE.md)。

## 数据去向

| 操作 | 哪些信息会离开当前页面 |
| --- | --- |
| 打开玩家二维码 | 玩家二维码标识和时间信息会发给 UsagiPass。有效期内的二维码应视为敏感信息。 |
| 双击复制 | 复制成功后，登录 ID 会写入系统剪贴板。 |
| 更新查分器 | 可能将微信授权码交给 UsagiPass。详见[当前行为与限制](docs/SCORE-SYNC.md)。 |
| 导出诊断日志 | 事件文件由系统文件选择器保存到你指定的位置。请留意所选位置是否会自动同步到云端。 |

## 诊断与隐私

在模块设置页打开「诊断日志」后，模块会在微信外部缓存中异步记录事件。正式版使用 `usagipass-events-v2.log`，Debug 使用 `usagipass-debug-events-v2.log`。每个文件最多 256 KiB。关闭开关会停止收集新事件，已有文件仍会保留。

| 事件 | 含义 |
| --- | --- |
| `READY` | 首次取得应用上下文 |
| `REWRITE` | 规则命中，页面是否成功打开仍需另行确认 |
| `SKIP` | 跳过目标地址 |
| `FAILED` | 规则处理发生异常 |

选择「导出诊断日志」时，模块会请求 root 读取固定缓存文件。导出仅支持 Android 主用户。文件为空、格式异常、超出大小限制或读取失败时，导出会停止。系统文件选择器可能自动附加 `.txt` 扩展名。

旧版本留下的日志与导出副本不会自动清理，可能含有敏感信息；处理方式见[更新记录](CHANGELOG.md)的「升级前请注意」。

## 反馈问题

请提供 Android、微信、模块和框架版本，以及操作步骤、预期结果和实际表现。截图请遮挡账号、二维码、登录 ID 和通知。不要提交授权码、Cookie、令牌、完整回调地址或旧日志。

## 许可

[MIT](LICENSE)
